package com.cinebook.movie;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seeds sample movies exclusively under the {@code dev} profile so the customer catalog
 * and ADMIN management screens have realistic data immediately.
 */
@Component
@Profile("dev")
@ConditionalOnProperty(prefix = "app.security.dev-seed", name = "enabled", havingValue = "true")
public class DevMovieSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevMovieSeeder.class);

    private final MovieRepository movieRepository;
    private final GenreRepository genreRepository;
    private final Clock clock;

    public DevMovieSeeder(MovieRepository movieRepository, GenreRepository genreRepository, Clock clock) {
        this.movieRepository = movieRepository;
        this.genreRepository = genreRepository;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<SeedMovie> seeds = List.of(
                new SeedMovie(
                        "Orbital Drift",
                        "orbital-drift",
                        "When a deep-space relay station falls silent, two engineers must navigate a decaying orbit to restore Earth's final communication link.",
                        "https://picsum.photos/seed/orbitaldrift/500/750",
                        "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                        (short) 138,
                        LocalDate.of(2026, 11, 14),
                        "UA-13+",
                        "English",
                        MovieStatus.PUBLISHED,
                        List.of("sci-fi", "thriller")
                ),
                new SeedMovie(
                        "Monsoon Letters",
                        "monsoon-letters",
                        "Across three rainy seasons in Kochi, an archivist uncovers unsent letters that reunite two estranged families.",
                        "https://picsum.photos/seed/monsoonletters/500/750",
                        null,
                        (short) 124,
                        LocalDate.of(2026, 10, 22),
                        "U",
                        "Hindi",
                        MovieStatus.PUBLISHED,
                        List.of("drama", "romance")
                ),
                new SeedMovie(
                        "Midnight Junction",
                        "midnight-junction",
                        "A retired detective boards the last express train across Rajasthan and finds every passenger carrying a secret tied to a decade-old heist.",
                        "https://picsum.photos/seed/midnightjunction/500/750",
                        null,
                        (short) 142,
                        LocalDate.of(2026, 12, 4),
                        "UA-16+",
                        "Hindi",
                        MovieStatus.PUBLISHED,
                        List.of("action", "thriller")
                ),
                new SeedMovie(
                        "Skyline Sprint",
                        "skyline-sprint",
                        "An animated adventure following a courier pigeon and a clever fox racing across rooftop gardens to deliver a lost lantern festival map.",
                        "https://picsum.photos/seed/skylinesprint/500/750",
                        null,
                        (short) 96,
                        LocalDate.of(2026, 9, 18),
                        "U",
                        "English",
                        MovieStatus.PUBLISHED,
                        List.of("animation", "adventure", "comedy")
                ),
                new SeedMovie(
                        "Kaveri Echoes",
                        "kaveri-echoes",
                        "A poignant portrait of traditional brass musicians striving to preserve a century-old riverbank festival for the next generation.",
                        "https://picsum.photos/seed/kaveriechoes/500/750",
                        null,
                        (short) 118,
                        LocalDate.of(2026, 12, 11),
                        "U",
                        "Tamil",
                        MovieStatus.PUBLISHED,
                        List.of("drama", "documentary")
                ),
                new SeedMovie(
                        "Neon Harbor (Draft Preview)",
                        "neon-harbor-draft",
                        "Upcoming noir thriller still under editorial review before public release in CineBook theaters.",
                        "https://picsum.photos/seed/neonharbor/500/750",
                        null,
                        (short) 130,
                        LocalDate.of(2027, 1, 22),
                        "A",
                        "English",
                        MovieStatus.DRAFT,
                        List.of("action", "thriller")
                )
        );

        int created = 0;
        Instant now = Instant.now(clock);
        for (SeedMovie seed : seeds) {
            if (movieRepository.existsBySlugIgnoreCase(seed.slug())) {
                continue;
            }
            Set<Genre> genres = seed.genreSlugs().stream()
                    .map(genreRepository::findByNormalizedName)
                    .flatMap(java.util.Optional::stream)
                    .collect(Collectors.toSet());
            Movie movie = new Movie(
                    UUID.randomUUID(),
                    seed.title(),
                    seed.slug(),
                    seed.description(),
                    seed.posterUrl(),
                    seed.trailerUrl(),
                    seed.durationMinutes(),
                    seed.releaseDate(),
                    seed.ageRating(),
                    seed.language(),
                    seed.status(),
                    genres,
                    now
            );
            movieRepository.save(movie);
            created++;
        }

        if (created > 0) {
            log.info("Seeded {} dev-only sample movies.", created);
        }
    }

    private record SeedMovie(
            String title,
            String slug,
            String description,
            String posterUrl,
            String trailerUrl,
            short durationMinutes,
            LocalDate releaseDate,
            String ageRating,
            String language,
            MovieStatus status,
            List<String> genreSlugs
    ) {
    }
}
