package com.artelier.api.user.repository;

import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for managing {@link User} persistent entities.
 *
 * <p>Provides database query operations for user accounts, supporting lookups and
 * existence checks by username, role, and unique UUID identifier.</p>
 *
 * <p><strong>Case sensitivity.</strong> The {@code IgnoreCase} suffix on the
 * username queries translates to {@code LOWER(username) = LOWER(?)}, which
 * prevents the database from using a plain B-tree index on the column. This is
 * a deliberate trade-off: usernames are not normalized on write (unlike email
 * addresses, which are trimmed and lower-cased by the service layer), so
 * case-insensitive lookups are required to make {@code Geronimo01} and
 * {@code geronimo01} collide on uniqueness and resolve on login. If username
 * normalization is ever introduced, these methods should be replaced with their
 * exact-match counterparts.</p>
 *
 * <p><strong>Email lookups are not defined here.</strong> The primary email is
 * modeled on {@link com.artelier.api.user.entity.UserEmail} (a related entity
 * with {@code isPrimary = true}), not as a column of {@link User}. Owner
 * resolution by email belongs in
 * {@link com.artelier.api.user.repository.UserEmailRepository}, where it can
 * also apply the verified filter.</p>
 *
 * @see User
 * @see com.artelier.api.user.entity.UserEmail
 * @see com.artelier.api.user.repository.UserEmailRepository
 * @see com.artelier.api.user.service.UserService
 */
@Repository
public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    /**
     * Checks whether a user account exists with the specified username, ignoring case differences.
     *
     * <p>Derived from {@code existsByUsernameIgnoreCase}; translates to
     * {@code SELECT COUNT(*) > 0 FROM users WHERE LOWER(username) = LOWER(?)}.
     * Used for uniqueness checks against user-provided input, which may not be
     * normalized at the point of the check.</p>
     *
     * <p>The check is a best-effort pre-filter: a concurrent insert can still
     * win the race. Callers must therefore also handle
     * {@code DataIntegrityViolationException} on save, which is what the
     * registration flow does. The database enforces uniqueness through the named
     * constraint {@code uk_users_username} on {@link User}.</p>
     *
     * @param username the username string to check; must not be {@code null}
     * @return {@code true} if a user with the given username exists
     *         (case-insensitive); {@code false} otherwise
     */
    boolean existsByUsernameIgnoreCase(String username);

    /**
     * Retrieves a user account by its username, ignoring case differences.
     *
     * <p>Derived from {@code findByUsernameIgnoreCase}; translates to
     * {@code SELECT * FROM users WHERE LOWER(username) = LOWER(?)}. Relies on
     * the uniqueness of {@code username} (constraint {@code uk_users_username}),
     * so the result is a single optional match.</p>
     *
     * <p>Used by authentication flows to resolve a login identifier to a user.
     * The caller is responsible for verifying the password hash and the account
     * status ({@link User#isActive()}) afterward; this method performs no
     * authorization check.</p>
     *
     * @param username the username string to search for; must not be {@code null}
     * @return an {@link Optional} containing the found {@link User}, or
     *         {@link Optional#empty()} if not found
     */
    @EntityGraph(attributePaths = {"emails"})
    Optional<User> findByUsernameIgnoreCase(String username);

    /**
     * Retrieves a user account by its unique identifier, eagerly loading the
     * associated email addresses.
     *
     * <p>Derived from {@code findById}; translates to
     * {@code SELECT u.*, e.* FROM users u LEFT JOIN user_emails e ON u.id = e.user_id
     * WHERE u.id = ?}. The {@link EntityGraph} annotation ensures that the
     * {@code emails} collection is fetched in the same query, avoiding lazy
     * loading and N+1 query issues.</p>
     *
     * @param id the unique identifier of the user; must not be {@code null}
     * @return an {@link Optional} containing the found {@link User}, or
     *         {@link Optional#empty()} if not found
     */
    @EntityGraph(attributePaths = {"emails"})
    @NonNull
    Optional<User> findById(@NonNull UUID id);

    /**
     * Retrieves a user account assigned to the specified {@link Role}.
     *
     * <p>Intended for single-holder role lookups (such as checking whether an
     * {@link Role#OWNER} already exists). If multiple users share the role,
     * Spring Data JPA will throw {@code IncorrectResultSizeDataAccessException}.</p>
     *
     * @param role the role to search for; must not be {@code null}
     * @return an {@link Optional} containing the matching {@link User}, or
     *         {@link Optional#empty()} if none exists
     */
    Optional<User> findByRole(Role role);
}