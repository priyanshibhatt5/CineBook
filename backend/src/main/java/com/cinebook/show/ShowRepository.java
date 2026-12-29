package com.cinebook.show;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShowRepository extends JpaRepository<Show, UUID>, JpaSpecificationExecutor<Show> {

    @Query("""
            SELECT s FROM Show s
            JOIN FETCH s.movie m
            JOIN FETCH s.screen sc
            JOIN FETCH sc.theatre t
            JOIN FETCH t.owner
            WHERE s.id = :id
            """)
    Optional<Show> findWithDetailsById(@Param("id") UUID id);

    @Query("""
            SELECT DISTINCT s FROM Show s
            JOIN FETCH s.movie m
            JOIN FETCH s.screen sc
            JOIN FETCH sc.theatre t
            WHERE s.id IN :ids
            """)
    List<Show> findAllWithDetailsByIdIn(@Param("ids") Collection<UUID> ids);

    /**
     * Half-open range overlap check matching PostgreSQL excl_shows_no_overlap:
     * two non-CANCELLED shows overlap iff existing.start_time < newEnd AND existing.end_time > newStart.
     */
    @Query("""
            SELECT COUNT(s) > 0 FROM Show s
            WHERE s.screen.id = :screenId
              AND s.status <> com.cinebook.show.ShowStatus.CANCELLED
              AND (:excludeShowId IS NULL OR s.id <> :excludeShowId)
              AND s.startTime < :endTime
              AND s.endTime > :startTime
            """)
    boolean existsOverlappingShow(
            @Param("screenId") UUID screenId,
            @Param("startTime") Instant startTime,
            @Param("endTime") Instant endTime,
            @Param("excludeShowId") UUID excludeShowId
    );
}
