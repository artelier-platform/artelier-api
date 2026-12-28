package com.artelier.api.auth.repository;

import com.artelier.api.auth.entity.UserIdentity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link UserIdentity} persistence operations and external identity lookups.
 */
public interface UserIdentityRepository extends JpaRepository<UserIdentity, UUID> {

    /**
     * Finds an external identity link by provider and subject identifier.
     *
     * @param provider        the provider name (e.g., {@code "google"})
     * @param providerSubject the provider's stable subject identifier ({@code sub})
     * @return the matching {@link UserIdentity}, if present
     */
    Optional<UserIdentity> findByProviderAndProviderSubject(String provider, String providerSubject);
}