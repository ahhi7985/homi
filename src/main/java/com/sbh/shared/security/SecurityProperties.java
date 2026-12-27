package com.sbh.shared.security;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sbh.security")
public record SecurityProperties(List<String> corsAllowedOrigins) {
    public SecurityProperties {
        if (corsAllowedOrigins == null || corsAllowedOrigins.isEmpty()) {
            corsAllowedOrigins = List.of("http://localhost:5173");
        }
    }
}
