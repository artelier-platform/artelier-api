package com.artelier.api.auth.entity;

import com.artelier.api.user.entity.User;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Persistent entity representing an external authentication identity linked to a user account.
 *
 * <p>Stores the provider identifier (for example {@code google}) and the provider's
 * stable subject claim ({@code sub}) so repeated sign-ins resolve to the same {@link User}.</p>
 */
@Entity
@Table(
        name = "user_identities",
        indexes = {
                @Index(name = "idx_user_identities_user_id", columnList = "user_id")
        },
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uq_user_identities_provider_subject",
                        columnNames = {"provider", "provider_subject"}
                )
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserIdentity {

    /**
     * Unique identifier for the identity link.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /**
     * The user account that owns this external identity.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @ToString.Exclude
    private User user;

    /**
     * External identity provider name (e.g., {@code "google"}).
     */
    @NotBlank
    @Size(max = 32)
    @Column(nullable = false, length = 32)
    private String provider;

    /**
     * Stable subject identifier issued by the provider (e.g., Google's {@code sub} claim).
     */
    @NotBlank
    @Size(max = 255)
    @Column(name = "provider_subject", nullable = false, length = 255)
    private String providerSubject;

    /**
     * Timestamp indicating when the identity was linked to the user.
     */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Lifecycle callback executed before persisting a new entity,
     * automatically populating the creation timestamp.
     */
    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}