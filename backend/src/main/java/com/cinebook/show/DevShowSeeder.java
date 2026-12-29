package com.cinebook.show;

import com.cinebook.movie.Movie;
import com.cinebook.movie.MovieRepository;
import com.cinebook.movie.MovieStatus;
import com.cinebook.theatre.PhysicalSeat;
import com.cinebook.theatre.PhysicalSeatRepository;
import com.cinebook.theatre.PhysicalSeatStatus;
import com.cinebook.theatre.Screen;
import com.cinebook.theatre.ScreenRepository;
import com.cinebook.theatre.ScreenStatus;
import com.cinebook.theatre.SeatCategory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seeds sample upcoming shows with generated seat inventory exclusively under the {@code dev} profile.
 */
@Component
@Order(30)
@Profile("dev")
@ConditionalOnProperty(prefix = "app.security.dev-seed", name = "enabled", havingValue = "true")
public class DevShowSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevShowSeeder.class);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;
    private final MovieRepository movieRepository;
    private final ScreenRepository screenRepository;
    private final PhysicalSeatRepository physicalSeatRepository;
    private final ShowProperties showProperties;
    private final Clock clock;

    public DevShowSeeder(
            ShowRepository showRepository,
            ShowSeatRepository showSeatRepository,
            MovieRepository movieRepository,
            ScreenRepository screenRepository,
            PhysicalSeatRepository physicalSeatRepository,
            ShowProperties showProperties,
            Clock clock
    ) {
        this.showRepository = showRepository;
        this.showSeatRepository = showSeatRepository;
        this.movieRepository = movieRepository;
        this.screenRepository = screenRepository;
        this.physicalSeatRepository = physicalSeatRepository;
        this.showProperties = showProperties;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (showRepository.count() > 0) {
            return;
        }
        List<Movie> publishedMovies = movieRepository.findAll().stream()
                .filter(m -> m.getStatus() == MovieStatus.PUBLISHED)
                .toList();
        List<Screen> activeScreens = screenRepository.findAll().stream()
                .filter(s -> s.getStatus() == ScreenStatus.ACTIVE)
                .toList();
        if (publishedMovies.isEmpty() || activeScreens.isEmpty()) {
            return;
        }

        Instant now = Instant.now(clock);
        LocalDate tomorrow = LocalDate.now(clock.withZone(IST)).plusDays(1);
        int buffer = showProperties.turnaroundBufferMinutes();

        Movie firstMovie = publishedMovies.get(0);
        Movie secondMovie = publishedMovies.size() > 1 ? publishedMovies.get(1) : firstMovie;
        Screen audi1 = activeScreens.get(0);
        Screen audi2 = activeScreens.size() > 1 ? activeScreens.get(1) : audi1;

        Map<SeatCategory, BigDecimal> imaxPrices = Map.of(
                SeatCategory.REGULAR, new BigDecimal("250.00"),
                SeatCategory.PREMIUM, new BigDecimal("380.00"),
                SeatCategory.RECLINER, new BigDecimal("600.00")
        );
        Map<SeatCategory, BigDecimal> stdPrices = Map.of(
                SeatCategory.REGULAR, new BigDecimal("180.00"),
                SeatCategory.PREMIUM, new BigDecimal("280.00"),
                SeatCategory.RECLINER, new BigDecimal("450.00")
        );

        // Morning & adjacent afternoon show on Audi 1 (tomorrow)
        Instant s1Start = tomorrow.atTime(10, 0).atZone(IST).toInstant();
        Instant s1End = s1Start.plus(Duration.ofMinutes(firstMovie.getDurationMinutes() + buffer));
        createShowWithSeats(firstMovie, audi1, s1Start, s1End, imaxPrices, ShowStatus.PUBLISHED, now);

        Instant s2Start = s1End; // Exact back-to-back adjacent show allowed by half-open range
        Instant s2End = s2Start.plus(Duration.ofMinutes(firstMovie.getDurationMinutes() + buffer));
        createShowWithSeats(firstMovie, audi1, s2Start, s2End, imaxPrices, ShowStatus.PUBLISHED, now);

        // Evening show on day + 2 (Audi 1)
        Instant s3Start = tomorrow.plusDays(1).atTime(18, 30).atZone(IST).toInstant();
        Instant s3End = s3Start.plus(Duration.ofMinutes(secondMovie.getDurationMinutes() + buffer));
        createShowWithSeats(secondMovie, audi1, s3Start, s3End, imaxPrices, ShowStatus.PUBLISHED, now);

        // Tomorrow evening show on Audi 2 (or non-overlapping slot if single screen)
        Instant s4Start = audi2.getId().equals(audi1.getId())
                ? s2End.plus(Duration.ofMinutes(30))
                : tomorrow.atTime(17, 0).atZone(IST).toInstant();
        Instant s4End = s4Start.plus(Duration.ofMinutes(secondMovie.getDurationMinutes() + buffer));
        createShowWithSeats(secondMovie, audi2, s4Start, s4End, stdPrices, ShowStatus.PUBLISHED, now);

        log.info("Seeded 4 dev-only published shows with materialized show_seats inventory.");
    }

    private void createShowWithSeats(
            Movie movie,
            Screen screen,
            Instant startTime,
            Instant endTime,
            Map<SeatCategory, BigDecimal> prices,
            ShowStatus status,
            Instant now
    ) {
        Instant closeAt = startTime.minus(Duration.ofMinutes(showProperties.defaultBookingCloseMinutesBefore()));
        Instant openAt = now;
        if (!openAt.isBefore(closeAt)) {
            openAt = closeAt.minus(Duration.ofMinutes(1));
        }
        Show show = showRepository.saveAndFlush(new Show(
                UUID.randomUUID(),
                movie,
                screen,
                startTime,
                endTime,
                openAt,
                closeAt,
                showProperties.defaultCurrency(),
                status,
                now
        ));

        List<PhysicalSeat> seats = physicalSeatRepository.findByScreenIdOrderByGridRowAscGridColAsc(screen.getId());
        List<ShowSeat> inventory = new ArrayList<>(seats.size());
        for (PhysicalSeat ps : seats) {
            ShowSeatStatus seatStatus = switch (ps.getStatus()) {
                case ACTIVE -> ShowSeatStatus.AVAILABLE;
                case BLOCKED -> ShowSeatStatus.BLOCKED;
                case MAINTENANCE -> ShowSeatStatus.MAINTENANCE;
            };
            inventory.add(new ShowSeat(
                    UUID.randomUUID(),
                    show,
                    ps,
                    ps.getCategory(),
                    prices.getOrDefault(ps.getCategory(), showProperties.defaultPriceFor(ps.getCategory())),
                    showProperties.defaultCurrency(),
                    seatStatus,
                    now
            ));
        }
        showSeatRepository.saveAllAndFlush(inventory);
    }
}
