package com.cinebook.shared.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * OpenAPI / Swagger configuration active exclusively in the {@code dev} profile.
 * Attaches bearer authentication only to protected operations so Swagger UI does not
 * send stale Authorization headers to public authentication endpoints.
 */
@Configuration
@Profile("dev")
public class OpenApiConfig {

    private static final String BEARER_SCHEME = "bearerAuth";

    private static final Set<String> PUBLIC_PATHS = Set.of(
            "/api/v1/auth/register",
            "/api/v1/auth/login",
            "/api/v1/auth/refresh",
            "/api/v1/auth/logout",
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/reset-password",
            "/api/v1/auth/csrf",
            "/api/v1/movies",
            "/api/v1/movies/{id}",
            "/api/v1/genres",
            "/api/v1/system/status"
    );

    @Bean
    public OpenAPI cineBookOpenApi(@Value("${app.version}") String appVersion) {
        return new OpenAPI()
                .info(new Info()
                        .title("CineBook API")
                        .version(appVersion)
                        .description("Real-time movie ticket booking platform (Phase 2: Authentication & RBAC).")
                        .contact(new Contact().name("CineBook Engineering")))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                                .name(BEARER_SCHEME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }

    @Bean
    public OpenApiCustomizer bearerAuthForProtectedOperations() {
        return openApi -> {
            if (openApi.getPaths() == null) {
                return;
            }
            openApi.getPaths().forEach((path, pathItem) -> {
                if (PUBLIC_PATHS.contains(path)) {
                    return;
                }
                pathItem.readOperations().forEach(operation ->
                        operation.addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME)));
            });
        };
    }
}
