package com.cinebook.show;

import com.cinebook.theatre.SeatCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ShowDtos {

    private ShowDtos() {
    }

    public record CreateShowRequest(
            @NotNull(message = "Movie ID is required")
            UUID movieId,

            @NotNull(message = "Screen ID is required")
            UUID screenId,

            @NotNull(message = "Start time is required")
            Instant startTime,

            @NotNull(message = "End time is required")
            Instant endTime,

            Instant bookingOpenAt,
            Instant bookingCloseAt,

            @Pattern(regexp = "^[A-Z]{3}$", message = "Currency must be a 3-letter ISO code (e.g., INR)")
            String currency,

            // Optional per-category prices in BigDecimal; falls back to configured defaults if omitted.
            Map<SeatCategory, @NotNull @DecimalMin(value = "0.00", message = "Price must be non-negative")
                    @Digits(integer = 8, fraction = 2, message = "Price must have at most 2 decimal places") BigDecimal>
                    categoryPrices
    ) {
    }

    public record UpdateShowRequest(
            @NotNull(message = "Start time is required")
            Instant startTime,

            @NotNull(message = "End time is required")
            Instant endTime,

            @NotNull(message = "Booking open time is required")
            Instant bookingOpenAt,

            @NotNull(message = "Booking close time is required")
            Instant bookingCloseAt
    ) {
    }

    public record UpdateShowStatusRequest(
            @NotNull(message = "Status is required")
            ShowStatus status
    ) {
    }

    public record UpdateShowPricingRequest(
            @NotEmpty(message = "At least one category price is required")
            Map<SeatCategory, @NotNull @DecimalMin(value = "0.00", message = "Price must be non-negative")
                    @Digits(integer = 8, fraction = 2, message = "Price must have at most 2 decimal places") BigDecimal>
                    categoryPrices
    ) {
    }

    public record ShowMetrics(long totalSeats, long availableSeats, BigDecimal startingPrice) {
        public static final ShowMetrics EMPTY = new ShowMetrics(0L, 0L, null);
    }

    public record ShowDto(
            UUID id,
            UUID movieId,
            String movieTitle,
            short movieDurationMinutes,
            String movieLanguage,
            String movieAgeRating,
            UUID theatreId,
            String theatreName,
            String theatreCity,
            UUID screenId,
            String screenName,
            String screenType,
            Instant startTime,
            Instant endTime,
            Instant bookingOpenAt,
            Instant bookingCloseAt,
            String currency,
            ShowStatus status,
            long totalSeats,
            long availableSeats,
            BigDecimal startingPrice,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static ShowDto from(Show show, ShowMetrics metrics) {
            ShowMetrics safe = metrics == null ? ShowMetrics.EMPTY : metrics;
            return new ShowDto(
                    show.getId(),
                    show.getMovie().getId(),
                    show.getMovie().getTitle(),
                    show.getMovie().getDurationMinutes(),
                    show.getMovie().getLanguage(),
                    show.getMovie().getAgeRating(),
                    show.getScreen().getTheatre().getId(),
                    show.getScreen().getTheatre().getName(),
                    show.getScreen().getTheatre().getCity(),
                    show.getScreen().getId(),
                    show.getScreen().getName(),
                    show.getScreen().getScreenType(),
                    show.getStartTime(),
                    show.getEndTime(),
                    show.getBookingOpenAt(),
                    show.getBookingCloseAt(),
                    show.getCurrency(),
                    show.getStatus(),
                    safe.totalSeats(),
                    safe.availableSeats(),
                    safe.startingPrice(),
                    show.getCreatedAt(),
                    show.getUpdatedAt()
            );
        }
    }

    public record ShowSeatDto(
            UUID id,
            UUID showId,
            UUID seatId,
            String rowLabel,
            short seatNumber,
            String displayLabel,
            short gridRow,
            short gridCol,
            SeatCategory category,
            BigDecimal price,
            String currency,
            ShowSeatStatus status
    ) {
        public static ShowSeatDto from(ShowSeat ss) {
            return new ShowSeatDto(
                    ss.getId(),
                    ss.getShow().getId(),
                    ss.getSeat().getId(),
                    ss.getSeat().getRowLabel(),
                    ss.getSeat().getSeatNumber(),
                    ss.getSeat().getDisplayLabel(),
                    ss.getSeat().getGridRow(),
                    ss.getSeat().getGridCol(),
                    ss.getCategorySnapshot(),
                    ss.getPrice(),
                    ss.getCurrency(),
                    ss.getStatus()
            );
        }
    }

    public record ShowSeatMapDto(
            UUID showId,
            UUID screenId,
            String screenName,
            String screenType,
            short totalRows,
            short totalCols,
            String currency,
            ShowStatus showStatus,
            int totalSeats,
            long availableSeats,
            BigDecimal startingPrice,
            Map<String, Long> statusCounts,
            Map<String, Long> categoryCounts,
            List<ShowSeatDto> seats,
            boolean bookingEnabled
    ) {
    }

    public record CategorySeatSummaryDto(
            SeatCategory category,
            long total,
            long available,
            long blocked,
            long maintenance,
            BigDecimal minPrice,
            BigDecimal maxPrice
    ) {
    }

    public record ShowSeatSummaryDto(
            UUID showId,
            ShowStatus showStatus,
            String currency,
            long totalSeats,
            long availableSeats,
            long blockedSeats,
            long maintenanceSeats,
            BigDecimal startingPrice,
            List<CategorySeatSummaryDto> categories
    ) {
    }

    public record UpdateShowPricingResponse(
            UUID showId,
            String currency,
            int updatedSeatCount,
            ShowSeatSummaryDto summary
    ) {
    }
}
