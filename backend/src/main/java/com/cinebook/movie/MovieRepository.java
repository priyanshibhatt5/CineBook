package com.cinebook.movie;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MovieRepository extends JpaRepository<Movie, UUID>, JpaSpecificationExecutor<Movie> {

    @Query("SELECT COUNT(m) > 0 FROM Movie m WHERE LOWER(m.slug) = LOWER(:slug)")
    boolean existsBySlugIgnoreCase(@Param("slug") String slug);

    @Query("SELECT COUNT(m) > 0 FROM Movie m WHERE LOWER(m.slug) = LOWER(:slug) AND m.id <> :excludeId")
    boolean existsBySlugIgnoreCaseAndIdNot(@Param("slug") String slug, @Param("excludeId") UUID excludeId);

    @Query("SELECT m FROM Movie m LEFT JOIN FETCH m.genres WHERE m.id = :id")
    Optional<Movie> findWithGenresById(@Param("id") UUID id);

    @Query("SELECT m FROM Movie m LEFT JOIN FETCH m.genres WHERE m.id = :id AND m.status = :status")
    Optional<Movie> findWithGenresByIdAndStatus(@Param("id") UUID id, @Param("status") MovieStatus status);

    @Query("SELECT DISTINCT m FROM Movie m LEFT JOIN FETCH m.genres WHERE m.id IN :ids")
    List<Movie> findAllWithGenresByIdIn(@Param("ids") Collection<UUID> ids);

    @Query("SELECT DISTINCT m.language FROM Movie m WHERE m.status = 'PUBLISHED' ORDER BY m.language ASC")
    List<String> findDistinctPublishedLanguages();
}
