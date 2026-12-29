package com.cinebook.movie;

import com.cinebook.movie.MovieDtos.CreateGenreRequest;
import com.cinebook.movie.MovieDtos.GenreDto;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GenreService {

    private final GenreRepository genreRepository;
    private final Clock clock;

    public GenreService(GenreRepository genreRepository, Clock clock) {
        this.genreRepository = genreRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<GenreDto> listAllGenres() {
        return genreRepository.findAllByOrderByNameAsc().stream()
                .map(GenreDto::from)
                .toList();
    }

    @Transactional
    public GenreDto createGenre(CreateGenreRequest request) {
        String cleanName = request.name().trim();
        String normalized = normalizeName(cleanName);
        if (genreRepository.existsByNormalizedOrNameIgnoreCase(normalized, cleanName)) {
            throw new ApiException(ApiErrorCode.DUPLICATE_GENRE, "Genre '" + cleanName + "' already exists.");
        }
        Genre saved = genreRepository.save(new Genre(UUID.randomUUID(), cleanName, normalized, Instant.now(clock)));
        return GenreDto.from(saved);
    }

    @Transactional(readOnly = true)
    public Set<Genre> resolveGenresByIds(Collection<UUID> genreIds) {
        List<Genre> found = genreRepository.findByIdIn(genreIds);
        if (found.size() != new HashSet<>(genreIds).size()) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "One or more selected genres were not found.");
        }
        return new HashSet<>(found);
    }

    public static String normalizeName(String name) {
        return name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "-");
    }
}
