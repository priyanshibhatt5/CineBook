package com.cinebook.show;

import com.cinebook.theatre.PhysicalSeat;
import com.cinebook.theatre.SeatCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "show_seats")
public class ShowSeat {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "show_id", nullable = false)
    private Show show;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seat_id", nullable = false)
    private PhysicalSeat seat;

    @Enumerated(EnumType.STRING)
    @Column(name = "category_snapshot", nullable = false, length = 20)
    private SeatCategory categorySnapshot;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3, columnDefinition = "CHAR(3)")
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ShowSeatStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ShowSeat() {
    }

    public ShowSeat(
            UUID id,
            Show show,
            PhysicalSeat seat,
            SeatCategory categorySnapshot,
            BigDecimal price,
            String currency,
            ShowSeatStatus status,
            Instant now
    ) {
        this.id = id;
        this.show = show;
        this.seat = seat;
        this.categorySnapshot = categorySnapshot;
        this.price = price;
        this.currency = currency;
        this.status = status;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updatePrice(BigDecimal newPrice, Instant now) {
        this.price = newPrice;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public Show getShow() {
        return show;
    }

    public PhysicalSeat getSeat() {
        return seat;
    }

    public SeatCategory getCategorySnapshot() {
        return categorySnapshot;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public String getCurrency() {
        return currency;
    }

    public ShowSeatStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
