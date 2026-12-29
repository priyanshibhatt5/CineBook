package com.cinebook.movie;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class MovieDtos {

    public static final String SAFE_URL_REGEX = "^$|^https?://[^\\s]+$";
    public static final String SAFE_URL_MESSAGE = "URL must start with http:// or https://";
    public static final String SLUG_REGEX = "^[a-z0-9]+(?:-[a-z0-9]+)*$";

    private MovieDtos() {
    }

    public record GenreDto(UUID id, String name, String normalizedName) {
        public static GenreDto from(Genre genre) {
            return new GenreDto(genre.getId(), genre.getName(), genre.getNormalizedName());
        }
    }

    public record CreateGenreRequest(
            @NotBlank(message = "Genre name is required")
            @Size(min = 2, max = 80, message = "Genre name must be between 2 and 80 characters")
            String name
    ) {
    }

    public record CreateMovieRequest(
            @NotBlank(message = "Title is required")
            @Size(min = 1, max = 250, message = "Title must be at most 250 characters")
            String title,

            @Size(max = 260, message = "Slug must be at most 260 characters")
            @Pattern(regexp = "^$|" + SLUG_REGEX, message = "Slug must be lowercase alphanumeric words separated by hyphens")
            String slug,

            @NotBlank(message = "Description is required")
            @Size(min = 10, max = 4000, message = "Description must be between 10 and 4000 characters")
            String description,

            @Size(max = 500, message = "Poster URL must be at most 500 characters")
            @Pattern(regexp = SAFE_URL_REGEX, message = SAFE_URL_MESSAGE)
            String posterUrl,

            @Size(max = 500, message = "Trailer URL must be at most 500 characters")
            @Pattern(regexp = SAFE_URL_REGEX, message = SAFE_URL_MESSAGE)
            String trailerUrl,

            @NotNull(message = "Duration is required")
            @Min(value = 15, message = "Duration must be at least 15 minutes")
            @Max(value = 480, message = "Duration must be at most 480 minutes")
            Short durationMinutes,

            @NotNull(message = "Release date is required")
            LocalDate releaseDate,

            @NotBlank(message = "Age rating is required")
            @Size(max = 16, message = "Age rating must be at most 16 characters")
            String ageRating,

            @NotBlank(message = "Language is required")
            @Size(max = 60, message = "Language must be at most 60 characters")
            String language,

            @NotEmpty(message = "At least one genre is required")
            Set<UUID> genreIds,

            MovieStatus status
    ) {
    }

    public record UpdateMovieRequest(
            @NotBlank(message = "Title is required")
            @Size(min = 1, max = 250, message = "Title must be at most 250 characters")
            String title,

            @NotBlank(message = "Slug is required")
            @Size(max = 260, message = "Slug must be at most 260 characters")
            @Pattern(regexp = SLUG_REGEX, message = "Slug must be lowercase alphanumeric words separated by hyphens")
            String slug,

            @NotBlank(message = "Description is required")
            @Size(min = 10, max = 4000, message = "Description must be between 10 and 4000 characters")
            String description,

            @Size(max = 500, message = "Poster URL must be at most 500 characters")
            @Pattern(regexp = SAFE_URL_REGEX, message = SAFE_URL_MESSAGE)
            String posterUrl,

            @Size(max = 500, message = "Trailer URL must be at most 500 characters")
            @Pattern(regexp = SAFE_URL_REGEX, message = SAFE_URL_MESSAGE)
            String trailerUrl,

            @NotNull(message = "Duration is required")
            @Min(value = 15, message = "Duration must be at least 15 minutes")
            @Max(value = 480, message = "Duration must be at most 480 minutes")
            Short durationMinutes,

            @NotNull(message = "Release date is required")
            LocalDate releaseDate,

            @NotBlank(message = "Age rating is required")
            @Size(max = 16, message = "Age rating must be at most 16 characters")
            String ageRating,

            @NotBlank(message = "Language is required")
            @Size(max = 60, message = "Language must be at most 60 characters")
            String language,

            @NotEmpty(message = "At least one genre is required")
            Set<UUID> genreIds
    ) {
    }

    public record UpdateMovieStatusRequest(
            @NotNull(message = "Status is required")
            MovieStatus status
    ) {
    }

    public record MovieSummaryDto(
            UUID id,
            String title,
            String slug,
            String posterUrl,
            short durationMinutes,
            LocalDate releaseDate,
            String ageRating,
            String language,
            MovieStatus status,
            List<GenreDto> genres
    ) {
        public static MovieSummaryDto from(Movie movie) {
            return new MovieSummaryDto(
                    movie.getId(),
                    movie.getTitle(),
                    movie.getSlug(),
                    movie.getPosterUrl(),
                    movie.getDurationMinutes(),
                    movie.getReleaseDate(),
                    movie.getAgeRating(),
                    movie.getLanguage(),
                    movie.getStatus(),
                    sortedGenres(movie)
            );
        }
    }

    public record MovieDetailDto(
            UUID id,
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
            List<GenreDto> genres,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static MovieDetailDto from(Movie movie) {
            return new MovieDetailDto(
                    movie.getId(),
                    movie.getTitle(),
                    movie.getSlug(),
                    movie.getDescription(),
                    movie.getPosterUrl(),
                    movie.getTrailerUrl(),
                    movie.getDurationMinutes(),
                    movie.getReleaseDate(),
                    movie.getAgeRating(),
                    movie.getLanguage(),
                    movie.getStatus(),
                    sortedGenres(movie),
                    movie.getCreatedAt(),
                    movie.getUpdatedAt()
            );
        }
    }

    private static List<GenreDto> sortedGenres(Movie movie) {
        return movie.getGenres().stream()
                .map(GenreDto::from)
                .sorted(Comparator.comparing(GenreDto::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}
