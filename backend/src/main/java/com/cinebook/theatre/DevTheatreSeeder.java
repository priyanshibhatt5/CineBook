package com.cinebook.theatre;

import com.cinebook.user.User;
import com.cinebook.user.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
 * Seeds sample theatres, screens, and physical seat layouts with aisle gaps
 * exclusively under the {@code dev} profile.
 */
@Component
@Order(20)
@Profile("dev")
@ConditionalOnProperty(prefix = "app.security.dev-seed", name = "enabled", havingValue = "true")
public class DevTheatreSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevTheatreSeeder.class);

    private final TheatreRepository theatreRepository;
    private final ScreenRepository screenRepository;
    private final PhysicalSeatRepository physicalSeatRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public DevTheatreSeeder(
            TheatreRepository theatreRepository,
            ScreenRepository screenRepository,
            PhysicalSeatRepository physicalSeatRepository,
            UserRepository userRepository,
            Clock clock
    ) {
        this.theatreRepository = theatreRepository;
        this.screenRepository = screenRepository;
        this.physicalSeatRepository = physicalSeatRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (theatreRepository.count() > 0) {
            return;
        }
        Optional<User> maybeOwner = userRepository.findByEmailIgnoreCase("owner@cinebook.local");
        if (maybeOwner.isEmpty()) {
            return;
        }
        User owner = maybeOwner.get();
        Instant now = Instant.now(clock);

        Theatre grand = theatreRepository.save(new Theatre(
                UUID.randomUUID(),
                "CineBook Grand Plaza",
                "Flagship multiplex featuring laser projection, Dolby Atmos sound, and luxury recliner lounges.",
                "42 MG Road, Indiranagar",
                "Bengaluru",
                "Karnataka",
                "India",
                "560038",
                new BigDecimal("12.971599"),
                new BigDecimal("77.594566"),
                "grandplaza@cinebook.local",
                "+91 80 4123 4567",
                TheatreStatus.ACTIVE,
                owner,
                now
        ));

        Screen audi1 = screenRepository.save(new Screen(
                UUID.randomUUID(), grand, "Audi 1", "IMAX", (short) 6, (short) 10, ScreenStatus.ACTIVE, now
        ));
        seedAudi1Seats(audi1, now);

        Screen audi2 = screenRepository.save(new Screen(
                UUID.randomUUID(), grand, "Audi 2", "DOLBY 2D", (short) 4, (short) 8, ScreenStatus.ACTIVE, now
        ));
        seedAudi2Seats(audi2, now);

        log.info("Seeded dev-only theatre 'CineBook Grand Plaza' with 2 screens and physical seat layouts.");
    }

    private void seedAudi1Seats(Screen screen, Instant now) {
        // 6 rows x 10 cols with center aisle gap at col 4-5 on rows A-E
        String[] labels = {"A", "B", "C", "D", "E", "F"};
        List<PhysicalSeat> seats = new ArrayList<>();
        for (short r = 0; r < labels.length; r++) {
            SeatCategory category = (r <= 1) ? SeatCategory.REGULAR : (r <= 4 ? SeatCategory.PREMIUM : SeatCategory.RECLINER);
            short seatNum = 1;
            for (short c = 0; c < 10; c++) {
                // Center aisle on rows A-E
                if (r < 5 && (c == 4 || c == 5)) {
                    continue;
                }
                // Wider spacing for recliners on row F
                if (r == 5 && c % 2 == 1) {
                    continue;
                }
                PhysicalSeatStatus status = PhysicalSeatStatus.ACTIVE;
                if (r == 2 && c == 1) status = PhysicalSeatStatus.BLOCKED;
                if (r == 3 && c == 8) status = PhysicalSeatStatus.MAINTENANCE;
                seats.add(new PhysicalSeat(
                        UUID.randomUUID(),
                        screen,
                        labels[r],
                        seatNum,
                        labels[r] + seatNum,
                        category,
                        status,
                        r,
                        c,
                        now
                ));
                seatNum++;
            }
        }
        physicalSeatRepository.saveAll(seats);
    }

    private void seedAudi2Seats(Screen screen, Instant now) {
        String[] labels = {"A", "B", "C", "D"};
        List<PhysicalSeat> seats = new ArrayList<>();
        for (short r = 0; r < labels.length; r++) {
            SeatCategory category = r < 2 ? SeatCategory.REGULAR : SeatCategory.PREMIUM;
            short seatNum = 1;
            for (short c = 0; c < 8; c++) {
                if (c == 3) continue; // Single aisle gap
                seats.add(new PhysicalSeat(
                        UUID.randomUUID(), screen, labels[r], seatNum, labels[r] + seatNum,
                        category, PhysicalSeatStatus.ACTIVE, r, c, now
                ));
                seatNum++;
            }
        }
        physicalSeatRepository.saveAll(seats);
    }
}
