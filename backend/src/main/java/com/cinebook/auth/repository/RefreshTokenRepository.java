package com.cinebook.auth.repository;

import com.cinebook.auth.entity.RefreshRevokeReason;
import com.cinebook.auth.entity.RefreshToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    /**
     * Pessimistic row lock serializes concurrent refresh attempts for the same token.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT rt FROM RefreshToken rt JOIN FETCH rt.user WHERE rt.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE RefreshToken rt
               SET rt.revokedAt = :now, rt.revokeReason = :reason
             WHERE rt.familyId = :familyId
               AND rt.revokedAt IS NULL
            """)
    int revokeActiveByFamilyId(
            @Param("familyId") UUID familyId,
            @Param("reason") RefreshRevokeReason reason,
            @Param("now") Instant now
    );

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE RefreshToken rt
               SET rt.revokedAt = :now, rt.revokeReason = :reason
             WHERE rt.user.id = :userId
               AND rt.revokedAt IS NULL
            """)
    int revokeActiveByUserId(
            @Param("userId") UUID userId,
            @Param("reason") RefreshRevokeReason reason,
            @Param("now") Instant now
    );
}
