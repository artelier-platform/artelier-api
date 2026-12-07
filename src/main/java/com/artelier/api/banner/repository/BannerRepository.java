package com.artelier.api.banner.repository;

import com.artelier.api.banner.entity.Banner;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Banner} entities.
 *
 * <p>The {@link EntityGraph} annotations eagerly fetch the {@code items}
 * collection in the same query, which avoids the {@code LazyInitializationException}
 * that would otherwise be thrown when the service maps a banner to its DTO
 * outside an active session.</p>
 *
 * @see Banner
 */
@SuppressWarnings("unused")
@Repository
public interface BannerRepository extends JpaRepository<Banner, UUID> {

    /**
     * Returns the active banners ordered by creation date ascending (oldest
     * first), with their items eagerly fetched.
     *
     * <p>Used by the public storefront: only active banners are returned, and
     * the item-level activation filter is applied by the service layer.</p>
     *
     * @return the active banners, oldest first
     */
    @EntityGraph(attributePaths = "items")
    List<Banner> findByIsActiveTrueOrderByCreatedAtAsc();

    /**
     * Returns every banner ordered by creation date descending (most recent
     * first), with their items eagerly fetched.
     *
     * <p>Used by the admin back-office.</p>
     *
     * @return every banner, most recent first
     */
    @EntityGraph(attributePaths = "items")
    List<Banner> findAllByOrderByCreatedAtDesc();

    /**
     * Loads a banner by id under a pessimistic write lock.
     *
     * <p>Used by every operation that mutates the item ordering
     * (insert, move, delete) so two concurrent admins cannot trample each
     * other's {@code sortOrder} values. The lock is released when the
     * surrounding transaction commits or rolls back.</p>
     *
     * @param id the banner identifier; must not be {@code null}
     * @return the banner, or {@link Optional#empty()}
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Banner b WHERE b.id = :id")
    Optional<Banner> findByIdForUpdate(@Param("id") UUID id);
}