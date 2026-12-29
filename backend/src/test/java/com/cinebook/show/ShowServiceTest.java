package com.cinebook.show;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cinebook.auth.security.TheatreAccessPolicy;
import com.cinebook.movie.Movie;
import com.cinebook.movie.MovieRepository;
import com.cinebook.movie.MovieStatus;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.show.ShowDtos.CreateShowRequest;
import com.cinebook.show.ShowDtos.ShowDto;
import com.cinebook.show.ShowDtos.UpdateShowPricingRequest;
import com.cinebook.show.ShowDtos.UpdateShowPricingResponse;
import com.cinebook.theatre.PhysicalSeat;
import com.cinebook.theatre.PhysicalSeatRepository;
import com.cinebook.theatre.PhysicalSeatStatus;
import com.cinebook.theatre.Screen;
import com.cinebook.theatre.ScreenRepository;
import com.cinebook.theatre.ScreenStatus;
import com.cinebook.theatre.SeatCategory;
import com.cinebook.theatre.Theatre;
import com.cinebook.theatre.TheatreRepository;
import com.cinebook.theatre.TheatreStatus;
import com.cinebook.user.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ShowServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");

    @Mock private ShowRepository showRepository;
    @Mock private ShowSeatRepository showSeatRepository;
    @Mock private MovieRepository movieRepository;
    @Mock private TheatreRepository theatreRepository;
    @Mock private ScreenRepository screenRepository;
    @Mock private PhysicalSeatRepository physicalSeatRepository;
    @Mock private TheatreAccessPolicy theatreAccessPolicy;
    @Mock private User owner;

    private ShowService showService;
    private ShowProperties showProperties;

    private UUID ownerId;
    private UUID theatreId;
    private UUID screenId;
    private UUID movieId;
    private Theatre activeTheatre;
    private Screen activeScreen;
    private Movie publishedMovie;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        showProperties = new ShowProperties(
                15, 7, 15, "INR",
                new BigDecimal("200.00"),
                new BigDecimal("320.00"),
                new BigDecimal("500.00")
        );
        showService = new ShowService(
                showRepository, showSeatRepository, movieRepository,
                theatreRepository, screenRepository, physicalSeatRepository,
                theatreAccessPolicy, showProperties, clock
        );

        ownerId = UUID.randomUUID();
        theatreId = UUID.randomUUID();
        screenId = UUID.randomUUID();
        movieId = UUID.randomUUID();

        activeTheatre = new Theatre(
                theatreId, "Grand Cinema", null, "10 Main St", "Bengaluru", "KA",
                "India", "560001", null, null, null, null, TheatreStatus.ACTIVE, owner, NOW
        );
        activeScreen = new Screen(
                screenId, activeTheatre, "Audi 1", "IMAX", (short) 5, (short) 8, ScreenStatus.ACTIVE, NOW
        );
        publishedMovie = new Movie(
                movieId, "Test Movie", "test-movie", "Desc", null, null,
                (short) 120, LocalDate.of(2026, 12, 1), "UA", "English",
                MovieStatus.PUBLISHED, Set.of(), NOW
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void createShowGeneratesInventoryWithSnapshotsAndPrices() {
        when(theatreRepository.findWithOwnerById(theatreId)).thenReturn(Optional.of(activeTheatre));
        when(theatreAccessPolicy.canManageTheatre(ownerId, theatreId)).thenReturn(true);
        when(screenRepository.findWithTheatreById(screenId)).thenReturn(Optional.of(activeScreen));
        when(movieRepository.findById(movieId)).thenReturn(Optional.of(publishedMovie));
        when(showRepository.existsOverlappingShow(eq(screenId), any(), any(), eq(null))).thenReturn(false);
        when(showRepository.saveAndFlush(any(Show.class))).thenAnswer(inv -> inv.getArgument(0));

        PhysicalSeat s1 = new PhysicalSeat(UUID.randomUUID(), activeScreen, "A", (short) 1, "A1",
                SeatCategory.REGULAR, PhysicalSeatStatus.ACTIVE, (short) 0, (short) 0, NOW);
        PhysicalSeat s2 = new PhysicalSeat(UUID.randomUUID(), activeScreen, "B", (short) 1, "B1",
                SeatCategory.PREMIUM, PhysicalSeatStatus.BLOCKED, (short) 1, (short) 0, NOW);
        PhysicalSeat s3 = new PhysicalSeat(UUID.randomUUID(), activeScreen, "C", (short) 1, "C1",
                SeatCategory.RECLINER, PhysicalSeatStatus.MAINTENANCE, (short) 2, (short) 0, NOW);
        when(physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screenId))
                .thenReturn(List.of(s1, s2, s3));

        Instant start = NOW.plus(Duration.ofDays(1));
        Instant end = start.plus(Duration.ofMinutes(135)); // 120 movie + 15 buffer
        CreateShowRequest request = new CreateShowRequest(
                movieId, screenId, start, end, null, null, "INR",
                Map.of(
                        SeatCategory.REGULAR, new BigDecimal("250.5"),
                        SeatCategory.PREMIUM, new BigDecimal("350"),
                        SeatCategory.RECLINER, new BigDecimal("550.00")
                )
        );

        ShowDto dto = showService.createShow(ownerId, theatreId, request);
        assertThat(dto.status()).isEqualTo(ShowStatus.SCHEDULED);
        assertThat(dto.totalSeats()).isEqualTo(3);
        assertThat(dto.availableSeats()).isEqualTo(1);
        assertThat(dto.startingPrice()).isEqualByComparingTo("250.50");

        ArgumentCaptor<List<ShowSeat>> captor = ArgumentCaptor.forClass(List.class);
        verify(showSeatRepository).saveAllAndFlush(captor.capture());
        List<ShowSeat> saved = captor.getValue();
        assertThat(saved).hasSize(3);
        assertThat(saved.get(0).getStatus()).isEqualTo(ShowSeatStatus.AVAILABLE);
        assertThat(saved.get(0).getCategorySnapshot()).isEqualTo(SeatCategory.REGULAR);
        assertThat(saved.get(0).getPrice()).isEqualByComparingTo("250.50");
        assertThat(saved.get(1).getStatus()).isEqualTo(ShowSeatStatus.BLOCKED);
        assertThat(saved.get(2).getStatus()).isEqualTo(ShowSeatStatus.MAINTENANCE);
    }

    @Test
    void createShowRejectsUnpublishedMovie() {
        Movie draft = new Movie(
                movieId, "Draft", "draft", "Desc", null, null,
                (short) 100, LocalDate.of(2026, 12, 1), "U", "Hindi",
                MovieStatus.DRAFT, Set.of(), NOW
        );
        stubAuthorizedActiveTheatreAndScreen();
        when(movieRepository.findById(movieId)).thenReturn(Optional.of(draft));

        assertThatThrownBy(() -> showService.createShow(ownerId, theatreId, validCreateRequest()))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.INVALID_STATE_TRANSITION);
    }

    @Test
    void createShowRejectsInactiveTheatreOrScreen() {
        Theatre inactiveTheatre = new Theatre(
                theatreId, "Closed", null, "10 St", "City", "ST", "India", "560001",
                null, null, null, null, TheatreStatus.INACTIVE, owner, NOW
        );
        when(theatreRepository.findWithOwnerById(theatreId)).thenReturn(Optional.of(inactiveTheatre));
        when(theatreAccessPolicy.canManageTheatre(ownerId, theatreId)).thenReturn(true);

        assertThatThrownBy(() -> showService.createShow(ownerId, theatreId, validCreateRequest()))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.INVALID_STATE_TRANSITION);

        Screen maintenanceScreen = new Screen(
                screenId, activeTheatre, "Audi 1", "2D", (short) 4, (short) 4, ScreenStatus.MAINTENANCE, NOW
        );
        when(theatreRepository.findWithOwnerById(theatreId)).thenReturn(Optional.of(activeTheatre));
        when(screenRepository.findWithTheatreById(screenId)).thenReturn(Optional.of(maintenanceScreen));

        assertThatThrownBy(() -> showService.createShow(ownerId, theatreId, validCreateRequest()))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.INVALID_STATE_TRANSITION);
    }

    @Test
    void createShowRejectsInsufficientDurationIncludingBuffer() {
        stubAuthorizedActiveTheatreAndScreen();
        when(movieRepository.findById(movieId)).thenReturn(Optional.of(publishedMovie));

        Instant start = NOW.plus(Duration.ofDays(1));
        Instant end = start.plus(Duration.ofMinutes(130)); // needs 120 + 15 = 135
        CreateShowRequest request = new CreateShowRequest(movieId, screenId, start, end, null, null, null, null);

        assertThatThrownBy(() -> showService.createShow(ownerId, theatreId, request))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.VALIDATION_FAILED)
                .hasMessageContaining("135 minutes");
    }

    @Test
    void createShowRejectsPastStartTimeAndInvalidBookingWindow() {
        stubAuthorizedActiveTheatreAndScreen();
        when(movieRepository.findById(movieId)).thenReturn(Optional.of(publishedMovie));

        CreateShowRequest past = new CreateShowRequest(
                movieId, screenId, NOW.minus(Duration.ofHours(1)), NOW.plus(Duration.ofHours(2)),
                null, null, null, null
        );
        assertThatThrownBy(() -> showService.createShow(ownerId, theatreId, past))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.VALIDATION_FAILED);

        Instant start = NOW.plus(Duration.ofDays(2));
        Instant end = start.plus(Duration.ofMinutes(140));
        CreateShowRequest badWindow = new CreateShowRequest(
                movieId, screenId, start, end,
                start.minus(Duration.ofHours(1)), start.plus(Duration.ofMinutes(5)), null, null
        );
        assertThatThrownBy(() -> showService.createShow(ownerId, theatreId, badWindow))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.VALIDATION_FAILED);
    }

    @Test
    void createShowRejectsOverlappingShow() {
        stubAuthorizedActiveTheatreAndScreen();
        when(movieRepository.findById(movieId)).thenReturn(Optional.of(publishedMovie));
        when(showRepository.existsOverlappingShow(eq(screenId), any(), any(), eq(null))).thenReturn(true);

        assertThatThrownBy(() -> showService.createShow(ownerId, theatreId, validCreateRequest()))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.SHOW_OVERLAP);
        verify(showRepository, never()).saveAndFlush(any());
    }

    @Test
    void createShowRejectsUnauthorizedOwner() {
        UUID strangerId = UUID.randomUUID();
        when(theatreRepository.findWithOwnerById(theatreId)).thenReturn(Optional.of(activeTheatre));
        when(theatreAccessPolicy.canManageTheatre(strangerId, theatreId)).thenReturn(false);

        assertThatThrownBy(() -> showService.createShow(strangerId, theatreId, validCreateRequest()))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void lifecycleTransitionsEnforcedAndEmptyInventoryCannotPublish() {
        Instant start = NOW.plus(Duration.ofDays(1));
        Instant end = start.plus(Duration.ofMinutes(140));
        Show scheduled = new Show(
                UUID.randomUUID(), publishedMovie, activeScreen, start, end,
                NOW, start.minus(Duration.ofMinutes(15)), "INR", ShowStatus.SCHEDULED, NOW
        );
        when(showRepository.findWithDetailsById(scheduled.getId())).thenReturn(Optional.of(scheduled));
        when(theatreAccessPolicy.canManageTheatre(ownerId, theatreId)).thenReturn(true);
        when(showSeatRepository.countByShowId(scheduled.getId())).thenReturn(0L);

        assertThatThrownBy(() -> showService.updateShowStatus(ownerId, scheduled.getId(), ShowStatus.PUBLISHED))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.INVALID_STATE_TRANSITION);

        assertThatThrownBy(() -> showService.updateShowStatus(ownerId, scheduled.getId(), ShowStatus.COMPLETED))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.INVALID_STATE_TRANSITION);

        when(showSeatRepository.countByShowId(scheduled.getId())).thenReturn(5L);
        when(showSeatRepository.countByShowIdAndStatus(scheduled.getId(), ShowSeatStatus.AVAILABLE)).thenReturn(4L);
        when(showRepository.saveAndFlush(any(Show.class))).thenAnswer(inv -> inv.getArgument(0));
        when(showSeatRepository.summarizeMetricsByShowIds(any())).thenReturn(List.of());

        ShowDto published = showService.updateShowStatus(ownerId, scheduled.getId(), ShowStatus.PUBLISHED);
        assertThat(published.status()).isEqualTo(ShowStatus.PUBLISHED);

        ShowDto completed = showService.updateShowStatus(ownerId, scheduled.getId(), ShowStatus.COMPLETED);
        assertThat(completed.status()).isEqualTo(ShowStatus.COMPLETED);

        assertThatThrownBy(() -> showService.updateShowStatus(ownerId, scheduled.getId(), ShowStatus.CANCELLED))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.INVALID_STATE_TRANSITION);
    }

    @Test
    void updatePricingUpdatesOnlyAvailableSeatsAndRejectsNegativePrices() {
        Instant start = NOW.plus(Duration.ofDays(1));
        Show show = new Show(
                UUID.randomUUID(), publishedMovie, activeScreen, start, start.plus(Duration.ofMinutes(140)),
                NOW, start.minus(Duration.ofMinutes(15)), "INR", ShowStatus.PUBLISHED, NOW
        );
        when(showRepository.findWithDetailsById(show.getId())).thenReturn(Optional.of(show));
        when(theatreAccessPolicy.canManageTheatre(ownerId, theatreId)).thenReturn(true);
        when(showSeatRepository.updatePriceForAvailableSeats(
                eq(show.getId()), eq(SeatCategory.PREMIUM), eq(new BigDecimal("420.00")), eq(NOW)))
                .thenReturn(12);
        when(showSeatRepository.summarizeByShowId(show.getId())).thenReturn(List.of());

        UpdateShowPricingResponse response = showService.updateShowPricing(
                ownerId, show.getId(),
                new UpdateShowPricingRequest(Map.of(SeatCategory.PREMIUM, new BigDecimal("420")))
        );
        assertThat(response.updatedSeatCount()).isEqualTo(12);

        assertThatThrownBy(() -> showService.updateShowPricing(
                ownerId, show.getId(),
                new UpdateShowPricingRequest(Map.of(SeatCategory.REGULAR, new BigDecimal("-10.00")))
        ))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("errorCode", ApiErrorCode.VALIDATION_FAILED);
    }

    private void stubAuthorizedActiveTheatreAndScreen() {
        when(theatreRepository.findWithOwnerById(theatreId)).thenReturn(Optional.of(activeTheatre));
        when(theatreAccessPolicy.canManageTheatre(ownerId, theatreId)).thenReturn(true);
        when(screenRepository.findWithTheatreById(screenId)).thenReturn(Optional.of(activeScreen));
    }

    private CreateShowRequest validCreateRequest() {
        Instant start = NOW.plus(Duration.ofDays(1));
        Instant end = start.plus(Duration.ofMinutes(135));
        return new CreateShowRequest(movieId, screenId, start, end, null, null, "INR", null);
    }
}
