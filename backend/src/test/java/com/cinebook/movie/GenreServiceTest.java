package com.cinebook.movie;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cinebook.movie.MovieDtos.CreateGenreRequest;
import com.cinebook.movie.MovieDtos.GenreDto;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GenreServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T18:30:00Z");

    @Mock
    private GenreRepository genreRepository;

    private GenreService genreService;

    @BeforeEach
    void setUp() {
        genreService = new GenreService(genreRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createsNormalizedGenre() {
        when(genreRepository.existsByNormalizedOrNameIgnoreCase("neo-noir", "Neo Noir")).thenReturn(false);
        when(genreRepository.save(any(Genre.class))).thenAnswer(inv -> inv.getArgument(0));

        GenreDto dto = genreService.createGenre(new CreateGenreRequest("  Neo Noir  "));

        assertThat(dto.name()).isEqualTo("Neo Noir");
        assertThat(dto.normalizedName()).isEqualTo("neo-noir");
        verify(genreRepository).save(any(Genre.class));
    }

    @Test
    void rejectsDuplicateGenre() {
        when(genreRepository.existsByNormalizedOrNameIgnoreCase("sci-fi", "Sci-Fi")).thenReturn(true);

        assertThatThrownBy(() -> genreService.createGenre(new CreateGenreRequest("Sci-Fi")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.DUPLICATE_GENRE);
    }

    @Test
    void resolveGenresThrowsNotFoundWhenAnyIdMissing() {
        UUID existingId = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        when(genreRepository.findByIdIn(Set.of(existingId, missingId)))
                .thenReturn(List.of(new Genre(existingId, "Action", "action", NOW)));

        assertThatThrownBy(() -> genreService.resolveGenresByIds(Set.of(existingId, missingId)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND);
    }
}
