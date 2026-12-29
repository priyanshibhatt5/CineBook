package com.cinebook.theatre;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.cinebook.auth.security.TheatreAccessPolicy;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.theatre.TheatreDtos.CreateTheatreRequest;
import com.cinebook.theatre.TheatreDtos.TheatreDetailDto;
import com.cinebook.user.Role;
import com.cinebook.user.RoleName;
import com.cinebook.user.User;
import com.cinebook.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TheatreServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T19:00:00Z");

    @Mock
    private TheatreRepository theatreRepository;
    @Mock
    private ScreenRepository screenRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private TheatreAccessPolicy theatreAccessPolicy;

    private TheatreService service;
    private User admin;
    private User owner1;
    private User owner2;
    private User staff;

    @BeforeEach
    void setUp() {
        service = new TheatreService(theatreRepository, screenRepository, userRepository, theatreAccessPolicy, Clock.fixed(NOW, ZoneOffset.UTC));
        admin = userWithRole("admin@cinebook.test", RoleName.ADMIN);
        owner1 = userWithRole("owner1@cinebook.test", RoleName.THEATRE_OWNER);
        owner2 = userWithRole("owner2@cinebook.test", RoleName.THEATRE_OWNER);
        staff = userWithRole("staff@cinebook.test", RoleName.STAFF);
    }

    @Test
    void theatreOwnerCreateIgnoresFrontendOwnerUserId() {
        when(userRepository.findById(owner1.getId())).thenReturn(Optional.of(owner1));
        when(theatreRepository.save(any(Theatre.class))).thenAnswer(inv -> inv.getArgument(0));

        TheatreDetailDto created = service.createTheatre(owner1.getId(), new CreateTheatreRequest(
                "My Cinema", "Desc", "123 St", "Mumbai", "MH", "India", "400001",
                null, null, "m@cine.test", null, owner2.getId()
        ));

        assertThat(created.ownerUserId()).isEqualTo(owner1.getId());
        assertThat(created.status()).isEqualTo(TheatreStatus.ACTIVE);
    }

    @Test
    void adminCanAssignAnotherOwnerOnCreate() {
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        when(userRepository.findById(owner2.getId())).thenReturn(Optional.of(owner2));
        when(theatreRepository.save(any(Theatre.class))).thenAnswer(inv -> inv.getArgument(0));

        TheatreDetailDto created = service.createTheatre(admin.getId(), new CreateTheatreRequest(
                "Assigned Cinema", null, "45 Rd", "Pune", "MH", null, "411001",
                null, null, null, null, owner2.getId()
        ));

        assertThat(created.ownerUserId()).isEqualTo(owner2.getId());
        assertThat(created.country()).isEqualTo("India");
    }

    @Test
    void staffCannotCreateTheatre() {
        when(userRepository.findById(staff.getId())).thenReturn(Optional.of(staff));

        assertThatThrownBy(() -> service.createTheatre(staff.getId(), new CreateTheatreRequest(
                "Nope", null, "Addr", "City", "State", "India", "100001",
                null, null, null, null, null
        )))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void ownerCannotSuspendOrUnsuspendTheatre() {
        Theatre theatre = new Theatre(
                UUID.randomUUID(), "Cinema", null, "Addr", "City", "State", "India", "100001",
                null, null, null, null, TheatreStatus.ACTIVE, owner1, NOW
        );
        when(userRepository.findById(owner1.getId())).thenReturn(Optional.of(owner1));
        when(theatreRepository.findWithOwnerById(theatre.getId())).thenReturn(Optional.of(theatre));
        when(theatreAccessPolicy.canManageTheatre(owner1.getId(), theatre.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.updateTheatreStatus(owner1.getId(), theatre.getId(), TheatreStatus.SUSPENDED))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.ACCESS_DENIED);

        theatre.updateStatus(TheatreStatus.SUSPENDED, NOW);
        assertThatThrownBy(() -> service.updateTheatreStatus(owner1.getId(), theatre.getId(), TheatreStatus.ACTIVE))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.INVALID_STATE_TRANSITION);
    }

    @Test
    void ownerCannotManageAnotherOwnersTheatre() {
        Theatre other = new Theatre(
                UUID.randomUUID(), "Other", null, "Addr", "City", "State", "India", "100001",
                null, null, null, null, TheatreStatus.ACTIVE, owner2, NOW
        );
        when(userRepository.findById(owner1.getId())).thenReturn(Optional.of(owner1));
        when(theatreRepository.findWithOwnerById(other.getId())).thenReturn(Optional.of(other));
        when(theatreAccessPolicy.canManageTheatre(owner1.getId(), other.getId())).thenReturn(false);

        assertThatThrownBy(() -> service.updateTheatreStatus(owner1.getId(), other.getId(), TheatreStatus.INACTIVE))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void adminCanSuspendAndReactivateTheatre() {
        Theatre theatre = new Theatre(
                UUID.randomUUID(), "Cinema", null, "Addr", "City", "State", "India", "100001",
                null, null, null, null, TheatreStatus.ACTIVE, owner1, NOW
        );
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        when(theatreRepository.findWithOwnerById(theatre.getId())).thenReturn(Optional.of(theatre));
        when(theatreAccessPolicy.canManageTheatre(admin.getId(), theatre.getId())).thenReturn(true);
        when(screenRepository.countScreensByTheatreIds(List.of(theatre.getId()))).thenReturn(List.of());

        assertThat(service.updateTheatreStatus(admin.getId(), theatre.getId(), TheatreStatus.SUSPENDED).status())
                .isEqualTo(TheatreStatus.SUSPENDED);
        assertThat(service.updateTheatreStatus(admin.getId(), theatre.getId(), TheatreStatus.ACTIVE).status())
                .isEqualTo(TheatreStatus.ACTIVE);
    }

    private User userWithRole(String email, RoleName roleName) {
        User u = new User(UUID.randomUUID(), roleName.name(), email, "hash", NOW);
        u.addRole(new Role(UUID.randomUUID(), roleName, roleName.name()));
        return u;
    }
}
