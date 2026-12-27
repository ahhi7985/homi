package com.sbh.shared.security;

import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

public record CurrentUser(UUID userId, String loginIdentifier, String role, boolean isDemo) {

    public static CurrentUser from(Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        String login = jwt.getClaimAsString("login");
        String role = jwt.getClaimAsString("role");
        Boolean demo = jwt.getClaimAsBoolean("isDemo");
        return new CurrentUser(userId, login, role, Boolean.TRUE.equals(demo));
    }
}
