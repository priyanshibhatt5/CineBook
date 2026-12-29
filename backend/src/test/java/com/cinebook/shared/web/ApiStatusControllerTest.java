package com.cinebook.shared.web;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;

class ApiStatusControllerTest {

    @Test
    void returnsSystemStatusWithUtcServerTime() {
        Instant now = Instant.parse("2026-12-28T16:30:00Z");
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);
        Environment env = mock(Environment.class);
        when(env.getActiveProfiles()).thenReturn(new String[]{"dev"});

        ApiStatusController controller = new ApiStatusController(fixedClock, "cinebook-backend", "0.1.0-SNAPSHOT", env);
        ApiStatusController.SystemStatusResponse response = controller.status();

        assertThat(response.service()).isEqualTo("cinebook-backend");
        assertThat(response.status()).isEqualTo("UP");
        assertThat(response.activeProfiles()).containsExactly("dev");
        assertThat(response.serverTime()).isEqualTo(now);
    }
}
