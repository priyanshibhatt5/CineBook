package com.cinebook.theatre;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TheatreRepository extends JpaRepository<Theatre, UUID>, JpaSpecificationExecutor<Theatre> {

    @Query("SELECT t FROM Theatre t JOIN FETCH t.owner WHERE t.id = :id")
    Optional<Theatre> findWithOwnerById(@Param("id") UUID id);

    @Query("SELECT t FROM Theatre t JOIN FETCH t.owner WHERE t.id = :id AND t.status = :status")
    Optional<Theatre> findWithOwnerByIdAndStatus(@Param("id") UUID id, @Param("status") TheatreStatus status);

    @Query("SELECT COUNT(t) > 0 FROM Theatre t WHERE t.id = :theatreId AND t.owner.id = :ownerId")
    boolean isOwnedBy(@Param("theatreId") UUID theatreId, @Param("ownerId") UUID ownerId);
}
