package org.shiftify.auth;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
class KeycloakProvisioner {
    private static final String ORG_ID = "org_id";
    private static final String EMPLOYEE_ID = "employee_id";
    private static final String INVITE_SENT = "shiftify_invite_event_id";
    private static final ParameterizedTypeReference<List<Identity>> IDENTITIES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Map<String, Object>> ROLE = new ParameterizedTypeReference<>() {};
    private static final Set<Integer> REJECTED = Set.of(400, 409);
    // Keycloak 26.8.2+: admin API calls need this scope's audience in the token.
    private static final String ADMIN_API_SCOPE = "kc-admin-api";
    private final RestClient rest;
    private final KeycloakConfiguration config;

    KeycloakProvisioner(KeycloakConfiguration config) {
        this.config = config;
        var client = HttpClient.newBuilder().connectTimeout(config.connectTimeout()).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(config.requestTimeout());
        rest = RestClient.builder().baseUrl(config.baseUrl().toString()).requestFactory(factory).build();
    }

    /**
     * @throws ProvisioningRejected when a retry can't help: Keycloak answered 400 or 409, or the user belongs to
     *                              another employee. Other failures (Keycloak down, 5xx, missing rights) are retried.
     */
    void provision(EmployeeCreated event) {
        try {
            provision(event, token());
        } catch (RestClientResponseException failure) {
            // Keycloak response bodies can contain identity data. Report only the status.
            var status = failure.getStatusCode().value();
            var message = "Keycloak provisioning returned HTTP " + status;
            if (REJECTED.contains(status)) {
                throw new ProvisioningRejected(message);
            }
            throw new IllegalStateException(message);
        }
    }

    private void provision(EmployeeCreated event, String token) {
        String username = "staff-" + event.employeeId();
        Identity identity = findUser(token, username);
        if (identity == null) {
            try {
                createUser(token, username, event);
            } catch (RestClientResponseException failure) {
                if (failure.getStatusCode() != HttpStatus.CONFLICT) {
                    throw failure;
                }
                // A concurrent retry can win creation. Verify ownership before modifying the user.
            }
            identity = findUser(token, username);
            if (identity == null) {
                throw new ProvisioningRejected("The employee's email belongs to another Keycloak user");
            }
        }
        Map<String, List<String>> attributes = identity.attributes() == null ? Map.of() : identity.attributes();
        if (!List.of(event.orgId()).equals(attributes.get(ORG_ID))
                || !List.of(event.employeeId().toString()).equals(attributes.get(EMPLOYEE_ID))) {
            throw new ProvisioningRejected("Existing Keycloak identity does not match the employee");
        }
        if (identity.email() != null && !event.email().equals(identity.email())) {
            throw new ProvisioningRejected("Existing Keycloak identity does not match the employee email");
        }
        if (attributes.containsKey(INVITE_SENT)) {
            if (identity.email() == null) {
                updateUser(token, identity, event, attributes);
            }
            return;
        }
        assignRole(token, identity.id(), event.role());
        sendInvite(token, identity.id());
        var updated = new LinkedHashMap<>(attributes);
        updated.put(INVITE_SENT, List.of(event.eventId().toString()));
        updateUser(token, identity, event, updated);
    }

    private void updateUser(String token, Identity identity, EmployeeCreated event,
                            Map<String, List<String>> attributes) {
        var representation = new LinkedHashMap<String, Object>();
        representation.put("username", identity.username());
        representation.put("email", event.email());
        representation.put("firstName", identity.firstName() == null ? event.name() : identity.firstName());
        if (identity.lastName() != null) {
            representation.put("lastName", identity.lastName());
        }
        representation.put("enabled", identity.enabled() == null || identity.enabled());
        if (identity.emailVerified() != null) {
            representation.put("emailVerified", identity.emailVerified());
        }
        representation.put("attributes", attributes);
        rest.put()
                .uri("/admin/realms/{realm}/users/{id}", config.realm(), identity.id())
                .headers(headers -> headers.setBearerAuth(token))
                .body(representation)
                .retrieve().toBodilessEntity();
    }

    private String token() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", config.clientId());
        form.add("client_secret", config.clientSecret());
        form.add("scope", ADMIN_API_SCOPE);
        var response = rest.post()
                .uri("/realms/{realm}/protocol/openid-connect/token", config.realm())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve().body(AccessToken.class);
        if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
            throw new IllegalStateException("Keycloak returned an empty client token");
        }
        return response.accessToken();
    }

    private Identity findUser(String token, String username) {
        var users = rest.get()
                .uri(builder -> builder.path("/admin/realms/{realm}/users")
                        .queryParam("username", username).queryParam("exact", true).build(config.realm()))
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve().body(IDENTITIES);
        if (users == null || users.isEmpty()) {
            return null;
        }
        if (users.size() != 1 || !username.equals(users.getFirst().username())
                || users.getFirst().id() == null) {
            throw new ProvisioningRejected("Keycloak returned an ambiguous employee identity");
        }
        return users.getFirst();
    }

    private void createUser(String token, String username, EmployeeCreated event) {
        var attributes = Map.of(
                ORG_ID, List.of(event.orgId()),
                EMPLOYEE_ID, List.of(event.employeeId().toString()),
                "department_ids", event.departmentIds().stream().map(UUID::toString).toList(),
                "role", List.of(event.role()));
        rest.post()
                .uri("/admin/realms/{realm}/users", config.realm())
                .headers(headers -> headers.setBearerAuth(token))
                .body(Map.of("username", username, "email", event.email(), "firstName", event.name(),
                        "enabled", true, "attributes", attributes))
                .retrieve().toBodilessEntity();
    }

    private void assignRole(String token, String userId, String name) {
        var role = rest.get()
                .uri("/admin/realms/{realm}/roles/{name}", config.realm(), name)
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve().body(ROLE);
        if (role == null || role.get("id") == null || !name.equals(role.get("name"))) {
            throw new IllegalStateException("Keycloak did not return the configured employee role");
        }
        rest.post()
                .uri("/admin/realms/{realm}/users/{id}/role-mappings/realm", config.realm(), userId)
                .headers(headers -> headers.setBearerAuth(token))
                .body(List.of(role))
                .retrieve().toBodilessEntity();
    }

    private void sendInvite(String token, String userId) {
        rest.put()
                .uri(builder -> builder.path("/admin/realms/{realm}/users/{id}/execute-actions-email")
                        .queryParam("client_id", config.invitationClientId())
                        .queryParam("redirect_uri", config.invitationRedirectUri())
                        .build(config.realm(), userId))
                .headers(headers -> headers.setBearerAuth(token))
                .body(List.of("UPDATE_PASSWORD"))
                .retrieve().toBodilessEntity();
    }

    private record AccessToken(@JsonProperty("access_token") String accessToken) {}

    private record Identity(String id, String username, String email, String firstName, String lastName,
                            Boolean enabled, Boolean emailVerified, Map<String, List<String>> attributes) {}
}
