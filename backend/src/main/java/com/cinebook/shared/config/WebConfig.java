package com.cinebook.shared.config;

import org.springframework.context.annotation.Configuration;

/**
 * Shared MVC configuration hook. CORS is configured inside {@code SecurityConfig}
 * so Spring Security processes preflight requests consistently.
 */
@Configuration
public class WebConfig {
}
