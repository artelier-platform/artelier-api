package com.artelier.api.user.mapper;

import com.artelier.api.auth.dto.request.RegisterRequest;
import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * MapStruct mapper interface responsible for converting user domain entities
 * and their associated details into corresponding response data transfer objects.
 *
 * <p>Configured with Spring component model integration for automatic dependency injection.</p>
 */
@Mapper(componentModel = "spring")
public interface UserMapper {

    /**
     * Converts a {@link User} entity into a {@link UserProfileResponse} DTO.
     *
     * @param user the persistent user entity to be mapped
     * @return the corresponding {@link UserProfileResponse} data transfer object
     */
    UserProfileResponse toProfileResponse(User user);

    /**
     * Converts a {@link UserEmail} entity into a {@link UserEmailResponse} DTO.
     *
     * <p>The entity properties {@code primary} and {@code verified} are mapped
     * explicitly to the response components {@code isPrimary} and
     * {@code isVerified}.</p>
     *
     * @param email the persistent user email entity to be mapped
     * @return the corresponding {@link UserEmailResponse} data transfer object
     */
    @Mapping(target = "isPrimary", source = "primary")
    @Mapping(target = "isVerified", source = "verified")
    UserEmailResponse toEmailResponse(UserEmail email);

    /**
     * Builds a new {@link User} entity from a registration request and the already
     * encoded password, applying the registration defaults defined for newly
     * created accounts.
     *
     * <p>The password is expected to be hashed by the caller (typically the service
     * layer); this mapper never performs password encoding. The {@code id},
     * {@code emails}, profile image fields, relations ({@code sessions},
     * {@code orders}, {@code reviews}), and audit timestamps are intentionally
     * ignored and left to the persistence provider and to the corresponding
     * services.</p>
     *
     * @param request         the registration payload containing username, name,
     *                        phone, and raw email details
     * @param encodedPassword the already hashed password to persist
     * @param role            the role to assign to the new user
     * @param status          the initial lifecycle status to assign to the new user
     * @return a new, not-yet-persisted {@link User} entity
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "passwordHash", source = "encodedPassword")
    @Mapping(target = "role", source = "role")
    @Mapping(target = "status", source = "status")
    @Mapping(target = "emails", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "profileImageUrl", ignore = true)
    @Mapping(target = "profileImagePublicId", ignore = true)
    @Mapping(target = "sessions", ignore = true)
    @Mapping(target = "orders", ignore = true)
    @Mapping(target = "reviews", ignore = true)
    User toEntity(RegisterRequest request, String encodedPassword, Role role, UserStatus status);
}