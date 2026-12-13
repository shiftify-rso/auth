package org.shiftify.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties("shiftify.keycloak")
record KeycloakConfiguration(
        URI baseUrl,
        String realm,
        String clientId,
        String clientSecret,
        String invitationClientId,
        URI invitationRedirectUri,
        Duration connectTimeout,
        Duration requestTimeout) {
}
