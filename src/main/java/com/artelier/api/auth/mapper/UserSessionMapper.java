package com.artelier.api.auth.mapper;

import com.artelier.api.auth.entity.UserSession;
import com.artelier.api.user.entity.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.time.Instant;

/**
 * MapStruct mapper responsible for building {@link UserSession} entities from
 * the values already computed by the session service.
 *
 * <p>The refresh token hash and the session expiration are calculated in the
 * service layer (hashing and clock handling are not mapping concerns); this
 * mapper only assembles them into the entity. The {@code id},
 * {@code createdAt}, {@code lastUsedAt}, {@code previousRefreshTokenHash},
 * and revocation fields are intentionally ignored: the first three are
 * populated by the entity's {@code @PrePersist} lifecycle callback, and the
 * remaining ones are managed by the corresponding session operations.</p>
 */
@Mapper(componentModel = "spring")
public interface UserSessionMapper {

    /**
     * Builds a new, not-yet-persisted {@link UserSession} for the given user
     * and refresh token hash.
     *
     * @param user             the user who owns the new session; must not be {@code null}
     * @param refreshTokenHash the cryptographic hash of the raw refresh token
     * @param expiresAt        the absolute expiration timestamp of the session
     * @return a new {@link UserSession} entity ready to be persisted
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "lastUsedAt", ignore = true)
    @Mapping(target = "previousRefreshTokenHash", ignore = true)
    @Mapping(target = "revokedAt", ignore = true)
    @Mapping(target = "revocationReason", ignore = true)
    UserSession toEntity(User user, String refreshTokenHash, Instant expiresAt);
}