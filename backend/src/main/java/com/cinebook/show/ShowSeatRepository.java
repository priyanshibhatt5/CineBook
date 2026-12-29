package com.cinebook.show;

import com.cinebook.theatre.SeatCategory;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShowSeatRepository extends JpaRepository<ShowSeat, UUID> {

    @Query("""
            SELECT ss FROM ShowSeat ss
            JOIN FETCH ss.seat ps
            WHERE ss.show.id = :showId
            ORDER BY ps.gridRow ASC, ps.gridCol ASC
            """)
    List<ShowSeat> findByShowIdWithPhysicalSeat(@Param("showId") UUID showId);

    long countByShowId(UUID showId);

    long countByShowIdAndStatus(UUID showId, ShowSeatStatus status);

    @Query("""
            SELECT ss.categorySnapshot, ss.status, COUNT(ss), MIN(ss.price), MAX(ss.price)
            FROM ShowSeat ss
            WHERE ss.show.id = :showId
            GROUP BY ss.categorySnapshot, ss.status
            """)
    List<Object[]> summarizeByShowId(@Param("showId") UUID showId);

    @Query("""
            SELECT ss.show.id,
                   COUNT(ss),
                   SUM(CASE WHEN ss.status = com.cinebook.show.ShowSeatStatus.AVAILABLE THEN 1 ELSE 0 END),
                   MIN(CASE WHEN ss.status = com.cinebook.show.ShowSeatStatus.AVAILABLE THEN ss.price ELSE NULL END)
            FROM ShowSeat ss
            WHERE ss.show.id IN :showIds
            GROUP BY ss.show.id
            """)
    List<Object[]> summarizeMetricsByShowIds(@Param("showIds") Collection<UUID> showIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ShowSeat ss
            SET ss.price = :price, ss.updatedAt = :now
            WHERE ss.show.id = :showId
              AND ss.categorySnapshot = :category
              AND ss.status = com.cinebook.show.ShowSeatStatus.AVAILABLE
            """)
    int updatePriceForAvailableSeats(
            @Param("showId") UUID showId,
            @Param("category") SeatCategory category,
            @Param("price") BigDecimal price,
            @Param("now") Instant now
    );
}
