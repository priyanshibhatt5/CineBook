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
@Table(name = "screens")
public class Screen {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "theatre_id", nullable = false)
    private Theatre theatre;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "screen_type", nullable = false, length = 40)
    private String screenType;

    @Column(name = "total_rows", nullable = false)
    private Short totalRows;

    @Column(name = "total_cols", nullable = false)
    private Short totalCols;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ScreenStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Screen() {
    }

    public Screen(
            UUID id,
            Theatre theatre,
            String name,
            String screenType,
            Short totalRows,
            Short totalCols,
            ScreenStatus status,
            Instant now
    ) {
        this.id = id;
        this.theatre = theatre;
        this.name = name;
        this.screenType = screenType;
        this.totalRows = totalRows;
        this.totalCols = totalCols;
        this.status = status;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateDetails(String name, String screenType, Short totalRows, Short totalCols, Instant now) {
        this.name = name;
        this.screenType = screenType;
        this.totalRows = totalRows;
        this.totalCols = totalCols;
        this.updatedAt = now;
    }

    public void updateStatus(ScreenStatus status, Instant now) {
        this.status = status;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public Theatre getTheatre() {
        return theatre;
    }

    public String getName() {
        return name;
    }

    public String getScreenType() {
        return screenType;
    }

    public Short getTotalRows() {
        return totalRows;
    }

    public Short getTotalCols() {
        return totalCols;
    }

    public ScreenStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
