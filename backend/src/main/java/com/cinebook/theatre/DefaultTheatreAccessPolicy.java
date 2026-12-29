package com.cinebook.theatre;

import com.cinebook.auth.security.TheatreAccessPolicy;
import com.cinebook.user.RoleName;
import com.cinebook.user.User;
import com.cinebook.user.UserRepository;
import com.cinebook.user.UserStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Concrete Phase 3B implementation of {@link TheatreAccessPolicy}.
 * Enforces resource-level ownership: a {@code THEATRE_OWNER} role alone never grants
 * access to another owner's theatre, and {@code STAFF} receives no management privileges.
 */
@Component("theatreAccessPolicy")
public class DefaultTheatreAccessPolicy implements TheatreAccessPolicy {

    private final TheatreRepository theatreRepository;
    private final UserRepository userRepository;

    public DefaultTheatreAccessPolicy(TheatreRepository theatreRepository, UserRepository userRepository) {
        this.theatreRepository = theatreRepository;
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canManageTheatre(UUID userId, UUID theatreId) {
        if (userId == null || theatreId == null) {
            return false;
        }
        Optional<User> maybeUser = userRepository.findById(userId);
        if (maybeUser.isEmpty() || maybeUser.get().getStatus() != UserStatus.ACTIVE) {
            return false;
        }
        User user = maybeUser.get();
        if (hasRole(user, RoleName.ADMIN)) {
            return true;
        }
        return hasRole(user, RoleName.THEATRE_OWNER) && theatreRepository.isOwnedBy(theatreId, userId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canOperateTheatre(UUID userId, UUID theatreId) {
        // STAFF assignments are deferred to a later phase; keep strictly scoped to managers for now.
        return canManageTheatre(userId, theatreId);
    }

    public static boolean hasRole(User user, RoleName roleName) {
        return user.getRoles().stream().anyMatch(r -> r.getName() == roleName);
    }
}
