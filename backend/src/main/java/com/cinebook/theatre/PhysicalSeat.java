package com.cinebook.theatre;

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

@Entity
@Table(name = "seats")
public class PhysicalSeat {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "screen_id", nullable = false)
    private Screen screen;

    @Column(name = "row_label", nullable = false, length = 8)
    private String rowLabel;

    @Column(name = "seat_number", nullable = false)
    private Short seatNumber;

    @Column(name = "display_label", nullable = false, length = 16)
    private String displayLabel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SeatCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PhysicalSeatStatus status;

    @Column(name = "grid_row", nullable = false)
    private Short gridRow;

    @Column(name = "grid_col", nullable = false)
    private Short gridCol;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PhysicalSeat() {
    }

    public PhysicalSeat(
            UUID id,
            Screen screen,
            String rowLabel,
            Short seatNumber,
            String displayLabel,
            SeatCategory category,
            PhysicalSeatStatus status,
            Short gridRow,
            Short gridCol,
            Instant now
    ) {
        this.id = id;
        this.screen = screen;
        this.rowLabel = rowLabel;
        this.seatNumber = seatNumber;
        this.displayLabel = displayLabel;
        this.category = category;
        this.status = status;
        this.gridRow = gridRow;
        this.gridCol = gridCol;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateLayout(
            String rowLabel,
            Short seatNumber,
            String displayLabel,
            SeatCategory category,
            PhysicalSeatStatus status,
            Short gridRow,
            Short gridCol,
            Instant now
    ) {
        this.rowLabel = rowLabel;
        this.seatNumber = seatNumber;
        this.displayLabel = displayLabel;
        this.category = category;
        this.status = status;
        this.gridRow = gridRow;
        this.gridCol = gridCol;
        this.updatedAt = now;
    }

    public void updateStatus(PhysicalSeatStatus status, Instant now) {
        this.status = status;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public Screen getScreen() {
        return screen;
    }

    public String getRowLabel() {
        return rowLabel;
    }

    public Short getSeatNumber() {
        return seatNumber;
    }

    public String getDisplayLabel() {
        return displayLabel;
    }

    public SeatCategory getCategory() {
        return category;
    }

    public PhysicalSeatStatus getStatus() {
        return status;
    }

    public Short getGridRow() {
        return gridRow;
    }

    public Short getGridCol() {
        return gridCol;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
