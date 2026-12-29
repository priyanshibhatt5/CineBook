package com.cinebook.show;

import com.cinebook.movie.Movie;
import com.cinebook.theatre.Screen;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "shows")
public class Show {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "movie_id", nullable = false)
    private Movie movie;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "screen_id", nullable = false)
    private Screen screen;

    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @Column(name = "end_time", nullable = false)
    private Instant endTime;

    @Column(name = "booking_open_at", nullable = false)
    private Instant bookingOpenAt;

    @Column(name = "booking_close_at", nullable = false)
    private Instant bookingCloseAt;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3, columnDefinition = "CHAR(3)")
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ShowStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Show() {
    }

    public Show(
            UUID id,
            Movie movie,
            Screen screen,
            Instant startTime,
            Instant endTime,
            Instant bookingOpenAt,
            Instant bookingCloseAt,
            String currency,
            ShowStatus status,
            Instant now
    ) {
        this.id = id;
        this.movie = movie;
        this.screen = screen;
        this.startTime = startTime;
        this.endTime = endTime;
        this.bookingOpenAt = bookingOpenAt;
        this.bookingCloseAt = bookingCloseAt;
        this.currency = currency;
        this.status = status;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateSchedule(
            Instant startTime,
            Instant endTime,
            Instant bookingOpenAt,
            Instant bookingCloseAt,
            Instant now
    ) {
        this.startTime = startTime;
        this.endTime = endTime;
        this.bookingOpenAt = bookingOpenAt;
        this.bookingCloseAt = bookingCloseAt;
        this.updatedAt = now;
    }

    public void updateStatus(ShowStatus status, Instant now) {
        this.status = status;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public Movie getMovie() {
        return movie;
    }

    public Screen getScreen() {
        return screen;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public Instant getEndTime() {
        return endTime;
    }

    public Instant getBookingOpenAt() {
        return bookingOpenAt;
    }

    public Instant getBookingCloseAt() {
        return bookingCloseAt;
    }

    public String getCurrency() {
        return currency;
    }

    public ShowStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
