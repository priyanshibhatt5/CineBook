package com.cinebook.movie;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.cinebook.movie.MovieDtos.CreateMovieRequest;
import com.cinebook.movie.MovieDtos.MovieDetailDto;
import com.cinebook.movie.MovieDtos.MovieSummaryDto;
import com.cinebook.movie.MovieDtos.UpdateMovieRequest;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.shared.web.PageResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
class MovieServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T18:30:00Z");

    @Mock
    private MovieRepository movieRepository;

    @Mock
    private GenreService genreService;

    private MovieService movieService;
    private Genre action;

    @BeforeEach
    void setUp() {
        movieService = new MovieService(movieRepository, genreService, Clock.fixed(NOW, ZoneOffset.UTC));
        action = new Genre(UUID.randomUUID(), "Action", "action", NOW);
    }

    @Test
    void createMovieGeneratesSlugAndAssociatesGenres() {
        when(movieRepository.existsBySlugIgnoreCase("solar-echo")).thenReturn(false);
        when(genreService.resolveGenresByIds(Set.of(action.getId()))).thenReturn(Set.of(action));
        when(movieRepository.save(any(Movie.class))).thenAnswer(inv -> inv.getArgument(0));

        MovieDetailDto created = movieService.createMovie(new CreateMovieRequest(
                "Solar Echo!",
                null,
                "A thrilling sci-fi action movie set on Mars.",
                "https://example.com/poster.jpg",
                null,
                (short) 132,
                LocalDate.of(2026, 12, 20),
                "ua-13+",
                "English",
                Set.of(action.getId()),
                null
        ));

        assertThat(created.slug()).isEqualTo("solar-echo");
        assertThat(created.status()).isEqualTo(MovieStatus.DRAFT);
        assertThat(created.ageRating()).isEqualTo("UA-13+");
        assertThat(created.genres()).hasSize(1);
    }

    @Test
    void createMovieRejectsDuplicateSlug() {
        when(movieRepository.existsBySlugIgnoreCase("dup-slug")).thenReturn(true);

        assertThatThrownBy(() -> movieService.createMovie(new CreateMovieRequest(
                "Duplicate",
                "dup-slug",
                "A long enough description for validation.",
                null,
                null,
                (short) 120,
                LocalDate.of(2026, 12, 20),
                "U",
                "English",
                Set.of(action.getId()),
                MovieStatus.PUBLISHED
        )))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.DUPLICATE_MOVIE_SLUG);
    }

    @Test
    void updateMovieReplacesFieldsAndRejectsMissingMovie() {
        UUID id = UUID.randomUUID();
        Movie existing = new Movie(
                id, "Old", "old-slug", "Old description text here.", null, null,
                (short) 100, LocalDate.of(2026, 1, 1), "U", "Hindi", MovieStatus.DRAFT, Set.of(action), NOW
        );
        when(movieRepository.findWithGenresById(id)).thenReturn(Optional.of(existing));
        when(movieRepository.existsBySlugIgnoreCaseAndIdNot("new-slug", id)).thenReturn(false);
        when(genreService.resolveGenresByIds(Set.of(action.getId()))).thenReturn(Set.of(action));

        MovieDetailDto updated = movieService.updateMovie(id, new UpdateMovieRequest(
                "New Title", "new-slug", "Updated movie description text.",
                "https://example.com/new.jpg", "https://example.com/trailer",
                (short) 145, LocalDate.of(2026, 12, 25), "ua-16+", "English", Set.of(action.getId())
        ));

        assertThat(updated.title()).isEqualTo("New Title");
        assertThat(updated.slug()).isEqualTo("new-slug");
        assertThat(updated.durationMinutes()).isEqualTo((short) 145);

        UUID missingId = UUID.randomUUID();
        when(movieRepository.findWithGenresById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> movieService.getAdminMovie(missingId))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void updateStatusPublishesUnpublishesAndArchives() {
        UUID id = UUID.randomUUID();
        Movie movie = new Movie(
                id, "Draft", "draft-slug", "Description for status test.", null, null,
                (short) 110, LocalDate.of(2026, 12, 1), "U", "English", MovieStatus.DRAFT, Set.of(action), NOW
        );
        when(movieRepository.findWithGenresById(id)).thenReturn(Optional.of(movie));

        assertThat(movieService.updateMovieStatus(id, MovieStatus.PUBLISHED).status()).isEqualTo(MovieStatus.PUBLISHED);
        assertThat(movieService.updateMovieStatus(id, MovieStatus.DRAFT).status()).isEqualTo(MovieStatus.DRAFT);
        assertThat(movieService.updateMovieStatus(id, MovieStatus.ARCHIVED).status()).isEqualTo(MovieStatus.ARCHIVED);
    }

    @Test
    void publicSearchRejectsDraftOrArchivedStatusFilter() {
        assertThatThrownBy(() -> movieService.searchPublicMovies(null, null, null, MovieStatus.DRAFT, "releaseDate", "desc", 0, 12))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.INVALID_REQUEST);

        assertThatThrownBy(() -> movieService.searchPublicMovies(null, null, null, MovieStatus.ARCHIVED, "releaseDate", "desc", 0, 12))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.INVALID_REQUEST);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchPreservesOrderAndUsesTwoStepGenreFetch() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        Movie m1 = new Movie(id1, "First", "first", "First description.", null, null, (short) 120, LocalDate.of(2026, 12, 10), "U", "English", MovieStatus.PUBLISHED, Set.of(action), NOW);
        Movie m2 = new Movie(id2, "Second", "second", "Second description.", null, null, (short) 115, LocalDate.of(2026, 12, 9), "U", "Hindi", MovieStatus.PUBLISHED, Set.of(action), NOW);

        when(movieRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(m1, m2), PageRequest.of(0, 2), 5));
        when(movieRepository.findAllWithGenresByIdIn(List.of(id1, id2)))
                .thenReturn(List.of(m2, m1)); // intentionally reversed to prove order preservation

        PageResponse<MovieSummaryDto> result = movieService.searchPublicMovies(null, null, null, null, "releaseDate", "desc", 0, 2);

        assertThat(result.items()).extracting(MovieSummaryDto::id).containsExactly(id1, id2);
        assertThat(result.totalItems()).isEqualTo(5);
        assertThat(result.totalPages()).isEqualTo(3);
        assertThat(result.hasNext()).isTrue();
    }
}
