package com.cinebook.theatre;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TheatreDtos {

    public static final String ROW_LABEL_REGEX = "^[A-Z0-9]{1,8}$";

    private TheatreDtos() {
    }

    public record CreateTheatreRequest(
            @NotBlank(message = "Theatre name is required")
            @Size(min = 2, max = 200, message = "Theatre name must be between 2 and 200 characters")
            String name,

            @Size(max = 2000, message = "Description must be at most 2000 characters")
            String description,

            @NotBlank(message = "Address is required")
            @Size(max = 300, message = "Address must be at most 300 characters")
            String address,

            @NotBlank(message = "City is required")
            @Size(max = 100, message = "City must be at most 100 characters")
            String city,

            @NotBlank(message = "State is required")
            @Size(max = 100, message = "State must be at most 100 characters")
            String state,

            @Size(max = 100, message = "Country must be at most 100 characters")
            String country,

            @NotBlank(message = "Postal code is required")
            @Size(max = 20, message = "Postal code must be at most 20 characters")
            String postalCode,

            @DecimalMin(value = "-90.0", message = "Latitude must be >= -90")
            @DecimalMax(value = "90.0", message = "Latitude must be <= 90")
            BigDecimal latitude,

            @DecimalMin(value = "-180.0", message = "Longitude must be >= -180")
            @DecimalMax(value = "180.0", message = "Longitude must be <= 180")
            BigDecimal longitude,

            @Email(message = "Contact email format is invalid")
            @Size(max = 255)
            String contactEmail,

            @Size(max = 25)
            @Pattern(regexp = "^$|^[0-9+\\-() ]{7,25}$", message = "Contact phone format is invalid")
            String contactPhone,

            // Ignored for THEATRE_OWNER callers; honored only when caller is ADMIN.
            UUID ownerUserId
    ) {
    }

    public record UpdateTheatreRequest(
            @NotBlank(message = "Theatre name is required")
            @Size(min = 2, max = 200)
            String name,

            @Size(max = 2000)
            String description,

            @NotBlank(message = "Address is required")
            @Size(max = 300)
            String address,

            @NotBlank(message = "City is required")
            @Size(max = 100)
            String city,

            @NotBlank(message = "State is required")
            @Size(max = 100)
            String state,

            @NotBlank(message = "Country is required")
            @Size(max = 100)
            String country,

            @NotBlank(message = "Postal code is required")
            @Size(max = 20)
            String postalCode,

            @DecimalMin("-90.0") @DecimalMax("90.0")
            BigDecimal latitude,

            @DecimalMin("-180.0") @DecimalMax("180.0")
            BigDecimal longitude,

            @Email @Size(max = 255)
            String contactEmail,

            @Size(max = 25)
            @Pattern(regexp = "^$|^[0-9+\\-() ]{7,25}$", message = "Contact phone format is invalid")
            String contactPhone,

            // Optional owner reassignment (ADMIN only).
            UUID ownerUserId
    ) {
    }

    public record UpdateTheatreStatusRequest(
            @NotNull(message = "Status is required")
            TheatreStatus status
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TheatreSummaryDto(
            UUID id,
            String name,
            String address,
            String city,
            String state,
            String country,
            String postalCode,
            TheatreStatus status,
            long screenCount,
            UUID ownerUserId,
            String ownerName
    ) {
        public static TheatreSummaryDto from(Theatre t, long screenCount, boolean includeOwner) {
            return new TheatreSummaryDto(
                    t.getId(),
                    t.getName(),
                    t.getAddress(),
                    t.getCity(),
                    t.getState(),
                    t.getCountry(),
                    t.getPostalCode(),
                    t.getStatus(),
                    screenCount,
                    includeOwner ? t.getOwner().getId() : null,
                    includeOwner ? t.getOwner().getFullName() : null
            );
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TheatreDetailDto(
            UUID id,
            String name,
            String description,
            String address,
            String city,
            String state,
            String country,
            String postalCode,
            BigDecimal latitude,
            BigDecimal longitude,
            String contactEmail,
            String contactPhone,
            TheatreStatus status,
            UUID ownerUserId,
            String ownerName,
            String ownerEmail,
            long screenCount,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static TheatreDetailDto from(Theatre t, long screenCount, boolean includeOwner) {
            return new TheatreDetailDto(
                    t.getId(),
                    t.getName(),
                    t.getDescription(),
                    t.getAddress(),
                    t.getCity(),
                    t.getState(),
                    t.getCountry(),
                    t.getPostalCode(),
                    t.getLatitude(),
                    t.getLongitude(),
                    t.getContactEmail(),
                    t.getContactPhone(),
                    t.getStatus(),
                    includeOwner ? t.getOwner().getId() : null,
                    includeOwner ? t.getOwner().getFullName() : null,
                    includeOwner ? t.getOwner().getEmail() : null,
                    screenCount,
                    t.getCreatedAt(),
                    t.getUpdatedAt()
            );
        }
    }

    public record CreateScreenRequest(
            @NotBlank(message = "Screen name is required")
            @Size(min = 1, max = 100)
            String name,

            @NotBlank(message = "Screen type is required")
            @Size(max = 40)
            String screenType,

            @NotNull(message = "Total rows is required")
            @Min(1) @Max(50)
            Short totalRows,

            @NotNull(message = "Total columns is required")
            @Min(1) @Max(60)
            Short totalCols,

            ScreenStatus status
    ) {
    }

    public record UpdateScreenRequest(
            @NotBlank(message = "Screen name is required")
            @Size(min = 1, max = 100)
            String name,

            @NotBlank(message = "Screen type is required")
            @Size(max = 40)
            String screenType,

            @NotNull(message = "Total rows is required")
            @Min(1) @Max(50)
            Short totalRows,

            @NotNull(message = "Total columns is required")
            @Min(1) @Max(60)
            Short totalCols
    ) {
    }

    public record UpdateScreenStatusRequest(
            @NotNull(message = "Status is required")
            ScreenStatus status
    ) {
    }

    public record ScreenDto(
            UUID id,
            UUID theatreId,
            String theatreName,
            String name,
            String screenType,
            short totalRows,
            short totalCols,
            ScreenStatus status,
            long seatCount,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static ScreenDto from(Screen s, long seatCount) {
            return new ScreenDto(
                    s.getId(),
                    s.getTheatre().getId(),
                    s.getTheatre().getName(),
                    s.getName(),
                    s.getScreenType(),
                    s.getTotalRows(),
                    s.getTotalCols(),
                    s.getStatus(),
                    seatCount,
                    s.getCreatedAt(),
                    s.getUpdatedAt()
            );
        }
    }

    public record SeatInput(
            UUID id, // Optional on PUT to explicitly preserve identity

            @NotBlank(message = "Row label is required")
            @Pattern(regexp = ROW_LABEL_REGEX, message = "Row label must be uppercase alphanumeric (1-8 chars)")
            String rowLabel,

            @NotNull(message = "Seat number is required")
            @Min(value = 1, message = "Seat number must be at least 1")
            @Max(value = 200, message = "Seat number must be at most 200")
            Short seatNumber,

            @Size(max = 16)
            String displayLabel,

            @NotNull(message = "Seat category is required")
            SeatCategory category,

            PhysicalSeatStatus status,

            @NotNull(message = "gridRow is required")
            @Min(0) @Max(49)
            Short gridRow,

            @NotNull(message = "gridCol is required")
            @Min(0) @Max(59)
            Short gridCol
    ) {
    }

    public record BulkSeatsRequest(
            @NotEmpty(message = "At least one seat is required")
            @Valid
            List<SeatInput> seats
    ) {
    }

    public record UpdateSeatStatusRequest(
            @NotNull(message = "Seat status is required")
            PhysicalSeatStatus status
    ) {
    }

    public record PhysicalSeatDto(
            UUID id,
            UUID screenId,
            String rowLabel,
            short seatNumber,
            String displayLabel,
            SeatCategory category,
            PhysicalSeatStatus status,
            short gridRow,
            short gridCol
    ) {
        public static PhysicalSeatDto from(PhysicalSeat ps) {
            return new PhysicalSeatDto(
                    ps.getId(),
                    ps.getScreen().getId(),
                    ps.getRowLabel(),
                    ps.getSeatNumber(),
                    ps.getDisplayLabel(),
                    ps.getCategory(),
                    ps.getStatus(),
                    ps.getGridRow(),
                    ps.getGridCol()
            );
        }
    }

    public record SeatRowDto(
            short gridRow,
            String rowLabel,
            List<PhysicalSeatDto> seats
    ) {
    }

    public record ScreenSeatLayoutDto(
            UUID screenId,
            UUID theatreId,
            String theatreName,
            String screenName,
            String screenType,
            short totalRows,
            short totalCols,
            ScreenStatus screenStatus,
            int totalSeats,
            Map<String, Long> categoryCounts,
            Map<String, Long> statusCounts,
            List<SeatRowDto> rows,
            List<PhysicalSeatDto> seats,
            boolean informationalOnly
    ) {
    }
}
