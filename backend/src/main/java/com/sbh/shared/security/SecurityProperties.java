package com.sbh.shared.security;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sbh.security")
public record SecurityProperties(
        List<String> corsAllowedOrigins,
        Jwt jwt) {

    public SecurityProperties {
        if (corsAllowedOrigins == null || corsAllowedOrigins.isEmpty()) {
            corsAllowedOrigins = List.of("http://localhost:5173");
        }
    }

    public record Jwt(
            String issuer,
            String signingKeyBase64,
            Duration accessTokenTtl,
            Duration refreshTokenTtl,
            boolean cookieSecure) {
    }
}
