package com.cinebook.auth.security;

import java.util.UUID;

/**
 * Extension point for resource-level theatre authorization checks.
 * <p>
 * Roles alone ({@code THEATRE_OWNER} or {@code STAFF}) must never grant access
 * to another owner's theatre. In Phase 3 (when {@code theatre_assignments} is
 * created), the theatre module will provide the concrete implementation and
 * wire it into {@code @PreAuthorize} SpEL expressions.
 */
public interface TheatreAccessPolicy {

    boolean canManageTheatre(UUID userId, UUID theatreId);

    boolean canOperateTheatre(UUID userId, UUID theatreId);
}
