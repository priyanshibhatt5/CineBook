package com.cinebook.auth.config;

import com.cinebook.user.Role;
import com.cinebook.user.RoleName;
import com.cinebook.user.RoleRepository;
import com.cinebook.user.User;
import com.cinebook.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seeds one demo account per canonical role exclusively under the {@code dev} profile.
 * Never executes in production or non-dev environments.
 */
@Component
@Profile("dev")
@ConditionalOnProperty(prefix = "app.security.dev-seed", name = "enabled", havingValue = "true")
public class DevUserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevUserSeeder.class);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String defaultPassword;

    public DevUserSeeder(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder,
            Clock clock,
            @Value("${app.security.dev-seed.default-password}") String defaultPassword
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.defaultPassword = defaultPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<SeedAccount> accounts = List.of(
                new SeedAccount("CineBook Admin", "admin@cinebook.local", RoleName.ADMIN),
                new SeedAccount("CineBook Theatre Owner", "owner@cinebook.local", RoleName.THEATRE_OWNER),
                new SeedAccount("CineBook Staff", "staff@cinebook.local", RoleName.STAFF),
                new SeedAccount("CineBook Customer", "customer@cinebook.local", RoleName.CUSTOMER)
        );

        int created = 0;
        for (SeedAccount account : accounts) {
            if (userRepository.existsByEmailIgnoreCase(account.email())) {
                continue;
            }
            Role role = roleRepository.findByName(account.role())
                    .orElseThrow(() -> new IllegalStateException("Missing seeded role: " + account.role()));
            User user = new User(
                    UUID.randomUUID(),
                    account.fullName(),
                    account.email(),
                    passwordEncoder.encode(defaultPassword),
                    Instant.now(clock)
            );
            user.addRole(role);
            userRepository.save(user);
            created++;
        }

        if (created > 0) {
            log.info("Seeded {} dev-only demo accounts (credentials configured via app.security.dev-seed).", created);
        }
    }

    private record SeedAccount(String fullName, String email, RoleName role) {
    }
}
