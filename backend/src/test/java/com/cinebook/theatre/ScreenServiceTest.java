package com.cinebook.theatre;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import com.cinebook.auth.security.TheatreAccessPolicy;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.theatre.TheatreDtos.CreateScreenRequest;
import com.cinebook.theatre.TheatreDtos.ScreenDto;
import com.cinebook.theatre.TheatreDtos.UpdateScreenRequest;
import com.cinebook.user.User;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ScreenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T19:00:00Z");

    @Mock
    private ScreenRepository screenRepository;
    @Mock
    private PhysicalSeatRepository physicalSeatRepository;
    @Mock
    private TheatreService theatreService;
    @Mock
    private TheatreAccessPolicy theatreAccessPolicy;

    private ScreenService service;
    private Theatre theatre;
    private UUID ownerId;

    @BeforeEach
    void setUp() {
        service = new ScreenService(screenRepository, physicalSeatRepository, theatreService, theatreAccessPolicy, Clock.fixed(NOW, ZoneOffset.UTC));
        ownerId = UUID.randomUUID();
        User owner = new User(ownerId, "Owner", "o@test.com", "hash", NOW);
        theatre = new Theatre(
                UUID.randomUUID(), "Grand", null, "Addr", "City", "State", "India", "560001",
                null, null, null, null, TheatreStatus.ACTIVE, owner, NOW
        );
    }

    @Test
    void createsScreenSuccessfully() {
        when(theatreService.requireExistingTheatre(theatre.getId())).thenReturn(theatre);
        when(screenRepository.existsByTheatreIdAndNameIgnoreCase(theatre.getId(), "Audi 1")).thenReturn(false);
        when(screenRepository.save(any(Screen.class))).thenAnswer(inv -> inv.getArgument(0));

        ScreenDto dto = service.createScreen(ownerId, theatre.getId(), new CreateScreenRequest("Audi 1", "imax", (short) 6, (short) 10, null));

        assertThat(dto.name()).isEqualTo("Audi 1");
        assertThat(dto.screenType()).isEqualTo("IMAX");
        assertThat(dto.status()).isEqualTo(ScreenStatus.ACTIVE);
    }

    @Test
    void rejectsDuplicateScreenNameWithinTheatre() {
        when(theatreService.requireExistingTheatre(theatre.getId())).thenReturn(theatre);
        when(screenRepository.existsByTheatreIdAndNameIgnoreCase(theatre.getId(), "Audi 1")).thenReturn(true);

        assertThatThrownBy(() -> service.createScreen(ownerId, theatre.getId(), new CreateScreenRequest("Audi 1", "2D", (short) 5, (short) 8, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.DUPLICATE_SCREEN_NAME);
    }

    @Test
    void rejectsCrossTheatreAccess() {
        UUID stranger = UUID.randomUUID();
        when(theatreService.requireExistingTheatre(theatre.getId())).thenReturn(theatre);
        doThrow(new ApiException(ApiErrorCode.ACCESS_DENIED, "Forbidden"))
                .when(theatreService).requireManagerAccess(stranger, theatre.getId());

        assertThatThrownBy(() -> service.createScreen(stranger, theatre.getId(), new CreateScreenRequest("Audi 2", "2D", (short) 4, (short) 6, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void preventsShrinkingGridBelowExistingSeatCoordinates() {
        Screen screen = new Screen(UUID.randomUUID(), theatre, "Audi 1", "2D", (short) 6, (short) 10, ScreenStatus.ACTIVE, NOW);
        when(screenRepository.findWithTheatreById(screen.getId())).thenReturn(Optional.of(screen));
        when(screenRepository.existsByTheatreIdAndNameIgnoreCaseAndIdNot(theatre.getId(), "Audi 1", screen.getId())).thenReturn(false);
        when(physicalSeatRepository.findMaxGridRow(screen.getId())).thenReturn(5);
        when(physicalSeatRepository.findMaxGridCol(screen.getId())).thenReturn(9);

        assertThatThrownBy(() -> service.updateScreen(ownerId, screen.getId(), new UpdateScreenRequest("Audi 1", "2D", (short) 4, (short) 10)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.INVALID_STATE_TRANSITION);
    }
}
