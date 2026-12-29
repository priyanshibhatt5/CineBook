package com.cinebook.movie;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GenreRepository extends JpaRepository<Genre, UUID> {

    List<Genre> findAllByOrderByNameAsc();

    Optional<Genre> findByNormalizedName(String normalizedName);

    @Query("SELECT COUNT(g) > 0 FROM Genre g WHERE g.normalizedName = :normalizedName OR LOWER(g.name) = LOWER(:name)")
    boolean existsByNormalizedOrNameIgnoreCase(@Param("normalizedName") String normalizedName, @Param("name") String name);

    List<Genre> findByIdIn(Collection<UUID> ids);
}
