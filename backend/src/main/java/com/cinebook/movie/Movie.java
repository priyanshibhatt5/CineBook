package com.cinebook.movie;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "movies")
public class Movie {

    @Id
    private UUID id;

    @Column(nullable = false, length = 250)
    private String title;

    @Column(nullable = false, length = 260)
    private String slug;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "poster_url", length = 500)
    private String posterUrl;

    @Column(name = "trailer_url", length = 500)
    private String trailerUrl;

    @Column(name = "duration_minutes", nullable = false)
    private Short durationMinutes;

    @Column(name = "release_date", nullable = false)
    private LocalDate releaseDate;

    @Column(name = "age_rating", nullable = false, length = 16)
    private String ageRating;

    @Column(nullable = false, length = 60)
    private String language;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MovieStatus status;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "movie_genres",
            joinColumns = @JoinColumn(name = "movie_id"),
            inverseJoinColumns = @JoinColumn(name = "genre_id")
    )
    private Set<Genre> genres = new HashSet<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Movie() {
    }

    public Movie(
            UUID id,
            String title,
            String slug,
            String description,
            String posterUrl,
            String trailerUrl,
            Short durationMinutes,
            LocalDate releaseDate,
            String ageRating,
            String language,
            MovieStatus status,
            Set<Genre> genres,
            Instant now
    ) {
        this.id = id;
        this.title = title;
        this.slug = slug;
        this.description = description;
        this.posterUrl = posterUrl;
        this.trailerUrl = trailerUrl;
        this.durationMinutes = durationMinutes;
        this.releaseDate = releaseDate;
        this.ageRating = ageRating;
        this.language = language;
        this.status = status;
        this.genres = new HashSet<>(genres);
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateDetails(
            String title,
            String slug,
            String description,
            String posterUrl,
            String trailerUrl,
            Short durationMinutes,
            LocalDate releaseDate,
            String ageRating,
            String language,
            Set<Genre> genres,
            Instant now
    ) {
        this.title = title;
        this.slug = slug;
        this.description = description;
        this.posterUrl = posterUrl;
        this.trailerUrl = trailerUrl;
        this.durationMinutes = durationMinutes;
        this.releaseDate = releaseDate;
        this.ageRating = ageRating;
        this.language = language;
        this.genres.clear();
        this.genres.addAll(genres);
        this.updatedAt = now;
    }

    public void updateStatus(MovieStatus status, Instant now) {
        this.status = status;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getSlug() {
        return slug;
    }

    public String getDescription() {
        return description;
    }

    public String getPosterUrl() {
        return posterUrl;
    }

    public String getTrailerUrl() {
        return trailerUrl;
    }

    public Short getDurationMinutes() {
        return durationMinutes;
    }

    public LocalDate getReleaseDate() {
        return releaseDate;
    }

    public String getAgeRating() {
        return ageRating;
    }

    public String getLanguage() {
        return language;
    }

    public MovieStatus getStatus() {
        return status;
    }

    public Set<Genre> getGenres() {
        return Collections.unmodifiableSet(genres);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
