package com.cinebook.theatre;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PhysicalSeatRepository extends JpaRepository<PhysicalSeat, UUID> {

    List<PhysicalSeat> findByScreenIdOrderByGridRowAscGridColAsc(UUID screenId);

    @Query("SELECT ps FROM PhysicalSeat ps JOIN FETCH ps.screen s JOIN FETCH s.theatre t JOIN FETCH t.owner WHERE ps.id = :id")
    Optional<PhysicalSeat> findWithScreenAndTheatreById(@Param("id") UUID id);

    @Query("SELECT ps.screen.id, COUNT(ps) FROM PhysicalSeat ps WHERE ps.screen.id IN :screenIds GROUP BY ps.screen.id")
    List<Object[]> countSeatsByScreenIds(@Param("screenIds") Collection<UUID> screenIds);

    @Query("SELECT COALESCE(MAX(ps.gridRow), -1) FROM PhysicalSeat ps WHERE ps.screen.id = :screenId")
    int findMaxGridRow(@Param("screenId") UUID screenId);

    @Query("SELECT COALESCE(MAX(ps.gridCol), -1) FROM PhysicalSeat ps WHERE ps.screen.id = :screenId")
    int findMaxGridCol(@Param("screenId") UUID screenId);
}
