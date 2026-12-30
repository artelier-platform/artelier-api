
package com.artelier.api.auth.repository;

import com.artelier.api.auth.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for managing password-reset tokens.
 *
 * <p>Provides token lookup, invalidation, and atomic consumption
 * operations.</p>
 */
public interface PasswordResetTokenRepository
        extends JpaRepository<PasswordResetToken, UUID> {

    /**
     * Invalidates all pending password-reset tokens belonging to a user.
     *
     * @param userId     the user's identifier
     * @param consumedAt the timestamp used to invalidate the tokens
     */
    @Modifying
    @Query("""
            UPDATE PasswordResetToken t
            SET t.consumedAt = :consumedAt
            WHERE t.user.id = :userId
              AND t.consumedAt IS NULL
            """)
    void invalidatePendingTokens(
            @Param("userId") UUID userId,
            @Param("consumedAt") Instant consumedAt
    );

    /**
     * Atomically consumes a password-reset token if it has not expired
     * or been consumed previously.
     *
     * @param tokenId the JWT identifier (jti)
     * @param consumedAt the consumption timestamp
     * @return the number of updated records (1 if consumed, 0 otherwise)
     */
    @Modifying
    @Query("""
        UPDATE PasswordResetToken t
        SET t.consumedAt = :consumedAt
        WHERE t.user.id = :userId
          AND t.tokenId = :tokenId
          AND t.consumedAt IS NULL
          AND t.expiresAt > :consumedAt
        """)
    int consumeIfValid(
            @Param("userId") UUID userId,
            @Param("tokenId") UUID tokenId,
            @Param("consumedAt") Instant consumedAt
    );
}
