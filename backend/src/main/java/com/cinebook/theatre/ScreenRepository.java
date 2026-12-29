package com.cinebook.theatre;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScreenRepository extends JpaRepository<Screen, UUID> {

    List<Screen> findByTheatreIdOrderByNameAsc(UUID theatreId);

    List<Screen> findByTheatreIdAndStatusOrderByNameAsc(UUID theatreId, ScreenStatus status);

    @Query("SELECT s FROM Screen s JOIN FETCH s.theatre t JOIN FETCH t.owner WHERE s.id = :id")
    Optional<Screen> findWithTheatreById(@Param("id") UUID id);

    @Query("SELECT COUNT(s) > 0 FROM Screen s WHERE s.theatre.id = :theatreId AND LOWER(s.name) = LOWER(:name)")
    boolean existsByTheatreIdAndNameIgnoreCase(@Param("theatreId") UUID theatreId, @Param("name") String name);

    @Query("SELECT COUNT(s) > 0 FROM Screen s WHERE s.theatre.id = :theatreId AND LOWER(s.name) = LOWER(:name) AND s.id <> :excludeId")
    boolean existsByTheatreIdAndNameIgnoreCaseAndIdNot(
            @Param("theatreId") UUID theatreId,
            @Param("name") String name,
            @Param("excludeId") UUID excludeId
    );

    @Query("SELECT s.theatre.id, COUNT(s) FROM Screen s WHERE s.theatre.id IN :theatreIds GROUP BY s.theatre.id")
    List<Object[]> countScreensByTheatreIds(@Param("theatreIds") Collection<UUID> theatreIds);
}
