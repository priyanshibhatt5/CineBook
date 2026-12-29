package com.cinebook.movie;

import com.cinebook.movie.MovieDtos.CreateMovieRequest;
import com.cinebook.movie.MovieDtos.MovieDetailDto;
import com.cinebook.movie.MovieDtos.MovieSummaryDto;
import com.cinebook.movie.MovieDtos.UpdateMovieRequest;
import com.cinebook.shared.error.ApiErrorCode;
import com.cinebook.shared.error.ApiException;
import com.cinebook.shared.web.PageResponse;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MovieService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "releaseDate", "title", "durationMinutes", "createdAt"
    );

    private final MovieRepository movieRepository;
    private final GenreService genreService;
    private final Clock clock;

    public MovieService(MovieRepository movieRepository, GenreService genreService, Clock clock) {
        this.movieRepository = movieRepository;
        this.genreService = genreService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<MovieSummaryDto> searchPublicMovies(
            String query,
            String genre,
            String language,
            MovieStatus status,
            String sortBy,
            String direction,
            int page,
            int size
    ) {
        if (status != null && status != MovieStatus.PUBLISHED) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST, "Only PUBLISHED movies are publicly accessible.");
        }
        return searchMovies(query, genre, language, MovieStatus.PUBLISHED, sortBy, direction, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<MovieSummaryDto> searchAdminMovies(
            String query,
            String genre,
            String language,
            MovieStatus status,
            String sortBy,
            String direction,
            int page,
            int size
    ) {
        return searchMovies(query, genre, language, status, sortBy, direction, page, size);
    }

    @Transactional(readOnly = true)
    public MovieDetailDto getPublicMovie(UUID id) {
        Movie movie = movieRepository.findWithGenresByIdAndStatus(id, MovieStatus.PUBLISHED)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Movie not found."));
        return MovieDetailDto.from(movie);
    }

    @Transactional(readOnly = true)
    public MovieDetailDto getAdminMovie(UUID id) {
        Movie movie = movieRepository.findWithGenresById(id)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Movie not found."));
        return MovieDetailDto.from(movie);
    }

    @Transactional
    public MovieDetailDto createMovie(CreateMovieRequest request) {
        String slug = resolveSlug(request.slug(), request.title());
        if (movieRepository.existsBySlugIgnoreCase(slug)) {
            throw new ApiException(ApiErrorCode.DUPLICATE_MOVIE_SLUG, "A movie with slug '" + slug + "' already exists.");
        }

        Set<Genre> genres = genreService.resolveGenresByIds(request.genreIds());
        MovieStatus initialStatus = request.status() == null ? MovieStatus.DRAFT : request.status();
        Instant now = Instant.now(clock);

        Movie movie = new Movie(
                UUID.randomUUID(),
                request.title().trim(),
                slug,
                request.description().trim(),
                blankToNull(request.posterUrl()),
                blankToNull(request.trailerUrl()),
                request.durationMinutes(),
                request.releaseDate(),
                request.ageRating().trim().toUpperCase(Locale.ROOT),
                request.language().trim(),
                initialStatus,
                genres,
                now
        );
        return MovieDetailDto.from(movieRepository.save(movie));
    }

    @Transactional
    public MovieDetailDto updateMovie(UUID id, UpdateMovieRequest request) {
        Movie movie = movieRepository.findWithGenresById(id)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Movie not found."));

        String slug = request.slug().trim().toLowerCase(Locale.ROOT);
        if (movieRepository.existsBySlugIgnoreCaseAndIdNot(slug, id)) {
            throw new ApiException(ApiErrorCode.DUPLICATE_MOVIE_SLUG, "A movie with slug '" + slug + "' already exists.");
        }

        Set<Genre> genres = genreService.resolveGenresByIds(request.genreIds());
        movie.updateDetails(
                request.title().trim(),
                slug,
                request.description().trim(),
                blankToNull(request.posterUrl()),
                blankToNull(request.trailerUrl()),
                request.durationMinutes(),
                request.releaseDate(),
                request.ageRating().trim().toUpperCase(Locale.ROOT),
                request.language().trim(),
                genres,
                Instant.now(clock)
        );
        return MovieDetailDto.from(movie);
    }

    @Transactional
    public MovieDetailDto updateMovieStatus(UUID id, MovieStatus newStatus) {
        Movie movie = movieRepository.findWithGenresById(id)
                .orElseThrow(() -> new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND, "Movie not found."));
        movie.updateStatus(newStatus, Instant.now(clock));
        return MovieDetailDto.from(movie);
    }

    private PageResponse<MovieSummaryDto> searchMovies(
            String query,
            String genre,
            String language,
            MovieStatus status,
            String sortBy,
            String direction,
            int page,
            int size
    ) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize, buildSort(sortBy, direction));

        Specification<Movie> spec = buildSpecification(query, genre, language, status);
        Page<Movie> paged = movieRepository.findAll(spec, pageable);

        if (paged.isEmpty()) {
            return PageResponse.of(paged, List.of());
        }

        // Two-step fetch avoids N+1 queries and prevents Hibernate in-memory pagination warnings.
        List<UUID> orderedIds = paged.getContent().stream().map(Movie::getId).toList();
        Map<UUID, Movie> withGenresById = movieRepository.findAllWithGenresByIdIn(orderedIds).stream()
                .collect(Collectors.toMap(Movie::getId, Function.identity()));

        List<MovieSummaryDto> items = orderedIds.stream()
                .map(withGenresById::get)
                .map(MovieSummaryDto::from)
                .toList();

        return PageResponse.of(paged, items);
    }

    private Specification<Movie> buildSpecification(
            String query,
            String genre,
            String language,
            MovieStatus status
    ) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(cb.lower(root.get("title")), pattern));
            }
            if (language != null && !language.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("language")), language.trim().toLowerCase(Locale.ROOT)));
            }
            if (genre != null && !genre.isBlank()) {
                String normalized = GenreService.normalizeName(genre);
                Join<Movie, Genre> genreJoin = root.join("genres", JoinType.INNER);
                predicates.add(cb.equal(genreJoin.get("normalizedName"), normalized));
                if (cq != null) {
                    cq.distinct(true);
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private Sort buildSort(String sortBy, String direction) {
        String field = (sortBy != null && ALLOWED_SORT_FIELDS.contains(sortBy)) ? sortBy : "releaseDate";
        Sort.Direction dir = "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return Sort.by(dir, field).and(Sort.by(Sort.Direction.ASC, "title"));
    }

    private String resolveSlug(String requestedSlug, String title) {
        String source = (requestedSlug == null || requestedSlug.isBlank()) ? title : requestedSlug;
        String slug = source.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isBlank()) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED, "Could not generate a valid URL slug from title.");
        }
        return slug;
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
