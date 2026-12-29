package com.cinebook.theatre;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

import com.cinebook.auth.security.TheatreAccessPolicy;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.theatre.TheatreDtos.BulkSeatsRequest;
import com.cinebook.theatre.TheatreDtos.PhysicalSeatDto;
import com.cinebook.theatre.TheatreDtos.ScreenSeatLayoutDto;
import com.cinebook.theatre.TheatreDtos.SeatInput;
import com.cinebook.user.User;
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
class PhysicalSeatServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T19:00:00Z");

    @Mock
    private PhysicalSeatRepository physicalSeatRepository;
    @Mock
    private ScreenService screenService;
    @Mock
    private TheatreService theatreService;
    @Mock
    private TheatreAccessPolicy theatreAccessPolicy;

    private PhysicalSeatService service;
    private Screen screen;
    private UUID ownerId;

    @BeforeEach
    void setUp() {
        service = new PhysicalSeatService(physicalSeatRepository, screenService, theatreService, theatreAccessPolicy, Clock.fixed(NOW, ZoneOffset.UTC));
        ownerId = UUID.randomUUID();
        User owner = new User(ownerId, "Owner", "o@test.com", "hash", NOW);
        Theatre theatre = new Theatre(
                UUID.randomUUID(), "Grand", null, "Addr", "City", "State", "India", "560001",
                null, null, null, null, TheatreStatus.ACTIVE, owner, NOW
        );
        screen = new Screen(UUID.randomUUID(), theatre, "Audi 1", "IMAX", (short) 4, (short) 6, ScreenStatus.ACTIVE, NOW);
    }

    @Test
    void rejectsDuplicatePositionsAndRowNumbersInBulkCreate() {
        when(screenService.requireExistingScreen(screen.getId())).thenReturn(screen);
        when(physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screen.getId())).thenReturn(List.of());

        BulkSeatsRequest dupPos = new BulkSeatsRequest(List.of(
                new SeatInput(null, "A", (short) 1, null, SeatCategory.REGULAR, null, (short) 0, (short) 0),
                new SeatInput(null, "A", (short) 2, null, SeatCategory.REGULAR, null, (short) 0, (short) 0)
        ));
        assertThatThrownBy(() -> service.createSeats(ownerId, screen.getId(), dupPos))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.DUPLICATE_SEAT);

        BulkSeatsRequest dupRowNum = new BulkSeatsRequest(List.of(
                new SeatInput(null, "A", (short) 1, null, SeatCategory.REGULAR, null, (short) 0, (short) 0),
                new SeatInput(null, "A", (short) 1, "A1B", SeatCategory.REGULAR, null, (short) 0, (short) 1)
        ));
        assertThatThrownBy(() -> service.createSeats(ownerId, screen.getId(), dupRowNum))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.DUPLICATE_SEAT);
    }

    @Test
    void rejectsSeatOutOfGridBounds() {
        when(screenService.requireExistingScreen(screen.getId())).thenReturn(screen);
        when(physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screen.getId())).thenReturn(List.of());

        BulkSeatsRequest outOfBounds = new BulkSeatsRequest(List.of(
                new SeatInput(null, "Z", (short) 1, null, SeatCategory.RECLINER, null, (short) 4, (short) 0)
        ));
        assertThatThrownBy(() -> service.createSeats(ownerId, screen.getId(), outOfBounds))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.VALIDATION_FAILED);
    }

    @Test
    void updateLayoutPreservesSeatIdentityAndRejectsSilentDeletion() {
        UUID seatId1 = UUID.randomUUID();
        UUID seatId2 = UUID.randomUUID();
        PhysicalSeat s1 = new PhysicalSeat(seatId1, screen, "A", (short) 1, "A1", SeatCategory.REGULAR, PhysicalSeatStatus.ACTIVE, (short) 0, (short) 0, NOW);
        PhysicalSeat s2 = new PhysicalSeat(seatId2, screen, "A", (short) 2, "A2", SeatCategory.REGULAR, PhysicalSeatStatus.ACTIVE, (short) 0, (short) 2, NOW);

        when(screenService.requireExistingScreen(screen.getId())).thenReturn(screen);
        when(physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screen.getId())).thenReturn(List.of(s1, s2));

        // Omitting s2 must fail loudly instead of silently deleting it
        BulkSeatsRequest omittingOne = new BulkSeatsRequest(List.of(
                new SeatInput(seatId1, "A", (short) 1, "A1", SeatCategory.PREMIUM, PhysicalSeatStatus.ACTIVE, (short) 0, (short) 0)
        ));
        assertThatThrownBy(() -> service.updateLayout(ownerId, screen.getId(), omittingOne))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.INVALID_STATE_TRANSITION);

        // Including both preserves UUIDs and upgrades category
        when(physicalSeatRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));
        BulkSeatsRequest validUpdate = new BulkSeatsRequest(List.of(
                new SeatInput(seatId1, "A", (short) 1, "A1", SeatCategory.PREMIUM, PhysicalSeatStatus.ACTIVE, (short) 0, (short) 0),
                new SeatInput(seatId2, "A", (short) 2, "A2", SeatCategory.RECLINER, PhysicalSeatStatus.BLOCKED, (short) 0, (short) 2)
        ));
        ScreenSeatLayoutDto layout = service.updateLayout(ownerId, screen.getId(), validUpdate);
        assertThat(layout.totalSeats()).isEqualTo(2);
        assertThat(layout.seats()).extracting(PhysicalSeatDto::id).containsExactly(seatId1, seatId2);
        assertThat(layout.seats().get(0).category()).isEqualTo(SeatCategory.PREMIUM);
        assertThat(layout.seats().get(1).status()).isEqualTo(PhysicalSeatStatus.BLOCKED);
        assertThat(layout.informationalOnly()).isTrue();
    }

    @Test
    void updatesSeatStatusToBlockedAndMaintenance() {
        PhysicalSeat seat = new PhysicalSeat(UUID.randomUUID(), screen, "B", (short) 1, "B1", SeatCategory.REGULAR, PhysicalSeatStatus.ACTIVE, (short) 1, (short) 0, NOW);
        when(physicalSeatRepository.findWithScreenAndTheatreById(seat.getId())).thenReturn(Optional.of(seat));

        assertThat(service.updateSeatStatus(ownerId, seat.getId(), PhysicalSeatStatus.BLOCKED).status())
                .isEqualTo(PhysicalSeatStatus.BLOCKED);
        assertThat(service.updateSeatStatus(ownerId, seat.getId(), PhysicalSeatStatus.MAINTENANCE).status())
                .isEqualTo(PhysicalSeatStatus.MAINTENANCE);
        assertThat(service.updateSeatStatus(ownerId, seat.getId(), PhysicalSeatStatus.ACTIVE).status())
                .isEqualTo(PhysicalSeatStatus.ACTIVE);
    }
}
