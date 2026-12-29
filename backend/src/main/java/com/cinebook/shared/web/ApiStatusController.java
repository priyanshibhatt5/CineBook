package com.cinebook.shared.web;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lightweight Phase 1 endpoint allowing the frontend to confirm backend connectivity.
 */
@RestController
@RequestMapping("/api/v1/system")
public class ApiStatusController {

    private final Clock clock;
    private final String applicationName;
    private final String version;
    private final Environment environment;

    public ApiStatusController(
            Clock clock,
            @Value("${spring.application.name}") String applicationName,
            @Value("${app.version}") String version,
            Environment environment
    ) {
        this.clock = clock;
        this.applicationName = applicationName;
        this.version = version;
        this.environment = environment;
    }

    @GetMapping("/status")
    public SystemStatusResponse status() {
        List<String> profiles = Arrays.asList(environment.getActiveProfiles());
        return new SystemStatusResponse(
                applicationName,
                version,
                "UP",
                profiles,
                Instant.now(clock)
        );
    }

    public record SystemStatusResponse(
            String service,
            String version,
            String status,
            List<String> activeProfiles,
            Instant serverTime
    ) {
    }
}
