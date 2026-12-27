package com.sbh.shared.web;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
public class SystemStatusController {

    private final Environment environment;

    public SystemStatusController(Environment environment) {
        this.environment = environment;
    }

    @GetMapping("/ping")
    public SystemPingResponse ping() {
        List<String> profiles = Arrays.asList(environment.getActiveProfiles());
        return new SystemPingResponse(
                "smart-boarding-house",
                "0.1.0-m0-walking-skeleton",
                profiles.isEmpty() ? List.of("default") : profiles,
                "UP",
                Instant.now());
    }

    public record SystemPingResponse(
            String service,
            String version,
            List<String> activeProfiles,
            String status,
            Instant timestamp) {
    }
}
