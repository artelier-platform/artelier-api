
package com.artelier.api.auth.entity;

import com.artelier.api.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Persistent entity representing a password-reset token.
 *
 * <p>Tracks the token identifier, its expiration time, and consumption
 * timestamp to enforce single-use password-reset operations.</p>
 */
@Entity
@Table(
        name = "password_reset_tokens",
        indexes = {
                @Index(name = "idx_password_reset_tokens_user_id", columnList = "user_id"),
                @Index(name = "idx_password_reset_tokens_expires_at", columnList = "expires_at")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PasswordResetToken {

    /**
     * Unique identifier for the password-reset token record.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /**
     * The user who requested the password reset.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @ToString.Exclude
    private User user;

    /**
     * Unique JWT identifier (jti) used to associate the JWT with this record.
     */
    @Column(name = "token_id", nullable = false, unique = true, updatable = false)
    private UUID tokenId;

    /**
     * Timestamp indicating when the password-reset token expires.
     */
    @Column(nullable = false, updatable = false)
    private Instant expiresAt;

    /**
     * Timestamp indicating when the token was successfully consumed.
     * Null while the token remains unused.
     */
    private Instant consumedAt;

    /**
     * Timestamp indicating when the token record was created.
     */
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Lifecycle callback executed before persisting a new entity.
     * Automatically populates the creation timestamp.
     */
    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    /**
     * Checks whether the token has passed its expiration time.
     *
     * @return true if the current time is at or after the expiration time
     */
    public boolean isExpired() {
        return !Instant.now().isBefore(expiresAt);
    }

    /**
     * Checks whether the token has already been consumed.
     *
     * @return true if a consumption timestamp is present
     */
    public boolean isConsumed() {
        return consumedAt != null;
    }

    /**
     * Checks whether the token is currently valid.
     *
     * @return true if the token has not expired or been consumed
     */
    public boolean isValid() {
        return !isExpired() && !isConsumed();
    }

    /**
     * Marks the token as consumed if it has not already been consumed.
     */
    public void consume() {
        if (consumedAt == null) {
            consumedAt = Instant.now();
        }
    }
}
