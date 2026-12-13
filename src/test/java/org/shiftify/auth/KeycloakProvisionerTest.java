package org.shiftify.auth;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeycloakProvisionerTest {
    private static final String USERS = "/auth/admin/realms/dev/users";
    private static final String ROLES = "/auth/admin/realms/dev/roles/";
    private final EmployeeCreated event = new EmployeeCreated(
            UUID.randomUUID(), "org-a", UUID.randomUUID(), "Ana Novak", "ana@example.test",
            "employee", List.of());
    private final JsonMapper json = new JsonMapper();
    private HttpServer server;
    private KeycloakProvisioner provisioner;
    private volatile ObjectNode user;
    private volatile int creates;
    private volatile int invites;
    private volatile int roleMappings;
    private boolean rejectFirstInvite;
    private int createStatus = 201;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/auth", this::handle);
        server.start();
        provisioner = new KeycloakProvisioner(new KeycloakConfiguration(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/auth"),
                "dev", "provisioner", "test-secret", "web", URI.create("http://localhost/"),
                Duration.ofSeconds(5), Duration.ofSeconds(15)));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void replayLeavesOneIdentityAndOneInvitation() {
        provisioner.provision(event);
        provisioner.provision(event);

        assertEquals(1, creates);
        assertEquals(1, invites);
        assertEquals(1, roleMappings);
        assertEquals(event.email(), user.get("email").asText());
        assertEquals(event.name(), user.get("firstName").asText());
        assertEquals(event.eventId().toString(), user.at("/attributes/shiftify_invite_event_id/0").asString());
        assertEquals("org-a", user.at("/attributes/org_id/0").asString());
        assertEquals(event.employeeId().toString(), user.at("/attributes/employee_id/0").asString());
    }

    @Test
    void resumesAnInvitationAfterKeycloakFails() {
        rejectFirstInvite = true;
        assertThrows(IllegalStateException.class, () -> provisioner.provision(event));
        provisioner.provision(event);
        provisioner.provision(event);

        assertEquals(1, creates);
        assertEquals(2, invites);
        assertEquals(event.eventId().toString(), user.at("/attributes/shiftify_invite_event_id/0").asString());
    }

    @Test
    void cannotModifyTheSameEmployeeIdInAnotherOrganization() {
        provisioner.provision(event);
        var foreign = new EmployeeCreated(UUID.randomUUID(), "org-b", event.employeeId(), event.name(),
                event.email(), "admin", List.of());

        assertThrows(ProvisioningRejected.class, () -> provisioner.provision(foreign));
        assertEquals(1, creates);
        assertEquals(1, roleMappings);
        assertEquals(1, invites);
    }

    @Test
    void rejectsAnEmailThatBelongsToAnotherKeycloakUser() {
        createStatus = 409;

        assertThrows(ProvisioningRejected.class, () -> provisioner.provision(event));
        assertEquals(0, invites);
    }

    @Test
    void rejectsWhatKeycloakRefusesAsInvalid() {
        createStatus = 400;

        assertThrows(ProvisioningRejected.class, () -> provisioner.provision(event));
    }

    @Test
    void retriesWhenKeycloakFails() {
        createStatus = 503;

        var failure = assertThrows(RuntimeException.class, () -> provisioner.provision(event));
        assertEquals(IllegalStateException.class, failure.getClass());
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            if (path.endsWith("/protocol/openid-connect/token")) {
                var form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(form.contains("scope=kc-admin-api"), form);
                respond(exchange, 200, "{\"access_token\":\"test-token\"}");
            } else if (USERS.equals(path) && "GET".equals(method)) {
                respond(exchange, 200, user == null ? "[]" : "[" + user + "]");
            } else if (USERS.equals(path) && "POST".equals(method)) {
                creates++;
                if (createStatus == 201) {
                    user = ((ObjectNode) read(exchange)).put("id", "user-1");
                }
                respond(exchange, createStatus, null);
            } else if ((ROLES + "employee").equals(path)) {
                respond(exchange, 200, "{\"id\":\"role-1\",\"name\":\"employee\"}");
            } else if ((USERS + "/user-1/role-mappings/realm").equals(path)) {
                roleMappings++;
                respond(exchange, 204, null);
            } else if ((USERS + "/user-1/execute-actions-email").equals(path)) {
                assertEquals("web", query(exchange, "client_id"));
                assertEquals("http://localhost/", query(exchange, "redirect_uri"));
                invites++;
                respond(exchange, rejectFirstInvite && invites == 1 ? 500 : 204, null);
            } else if ((USERS + "/user-1").equals(path) && "PUT".equals(method)) {
                user = (ObjectNode) read(exchange);
                user.put("id", "user-1");
                respond(exchange, 204, null);
            } else {
                respond(exchange, 404, null);
            }
        }
    }

    private JsonNode read(HttpExchange exchange) {
        return json.readTree(exchange.getRequestBody());
    }

    private static String query(HttpExchange exchange, String name) {
        for (String part : exchange.getRequestURI().getRawQuery().split("&")) {
            String[] pair = part.split("=", 2);
            if (name.equals(java.net.URLDecoder.decode(pair[0], StandardCharsets.UTF_8))) {
                return pair.length == 1 ? "" : java.net.URLDecoder.decode(pair[1], StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        if (body == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, response.length);
        exchange.getResponseBody().write(response);
    }
}
