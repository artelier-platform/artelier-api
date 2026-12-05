package com.artelier.api.user.service;

import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.exception.InvalidPaginationException;
import com.artelier.api.shared.exception.NullArgumentException;
import com.artelier.api.user.dto.request.UpdateUserProfileRequest;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.mapper.UserMapper;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.user.service.impl.UserServiceImpl;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Contract tests for {@link UserService}.
 *
 * <p>They assert observable behaviour (state of the entity, what the caller
 * receives, what must NOT happen), not how the implementation gets there.
 * Lenient stubs on purpose: the order of internal checks is the implementer's
 * call.</p>
 *
 * <p>Persistence of the mutated entity (dirty checking / {@code @Transactional})
 * cannot be proven with mocks: it belongs to a {@code @DataJpaTest}, not to this
 * class.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("UserService")
class UserServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private UserMapper userMapper;

    @InjectMocks private UserServiceImpl userService;

    // =========================================================
    // Fixtures
    // =========================================================

    private static final String BASE_FIRST = "Geronimo";
    private static final String BASE_LAST = "Rodriguez";
    private static final String BASE_URL = "https://img.test/old.jpg";
    private static final Instant PHONE_VERIFIED_AT = Instant.parse("2026-11-05T18:30:00Z");

    private static User userWithStatus(UserStatus status) {
        return User.builder()
                .id(UUID.randomUUID())
                .username("geronimo")
                .passwordHash("hash")
                .firstName(BASE_FIRST)
                .lastName(BASE_LAST)
                .phoneCountryCode("+57")
                .phoneNumber("3001234567")
                .phoneVerifiedAt(PHONE_VERIFIED_AT)
                .profileImageUrl(BASE_URL)
                .role(Role.BUYER)
                .status(status)
                .build();
    }

    /** Snapshot of the entity at the moment the mapper is invoked. */
    private static UserProfileResponse profileOf(User u) {
        return new UserProfileResponse(
                u.getId(), u.getUsername(), u.getFirstName(), u.getLastName(),
                u.getPhoneCountryCode(), u.getPhoneNumber(), u.getPhoneVerifiedAt(),
                u.getProfileImageUrl(), u.getStatus(), u.getRole(), List.of(), u.getCreatedAt());
    }

    /** The user exists, and the mapper maps whatever state the entity has when called. */
    private User givenUser(UserStatus status) {
        User user = userWithStatus(status);
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(userMapper.toProfileResponse(any(User.class)))
                .thenAnswer(inv -> profileOf(inv.getArgument(0)));
        return user;
    }

    private UUID givenNoUser() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.empty());
        return id;
    }

    private static <T extends ArtelierException> T thrown(
            Class<T> type, HttpStatus status, ThrowingCallable call) {
        Throwable t = catchThrowable(call);
        assertThat(t).isInstanceOf(type);
        T ex = type.cast(t);
        assertThat(ex.getStatus()).isEqualTo(status);
        return ex;
    }

    static Stream<Arguments> partialUpdates() {
        return Stream.of(
                Arguments.of("only firstName",
                        new UpdateUserProfileRequest("Nuevo", null, null),
                        "Nuevo", BASE_LAST, BASE_URL),
                Arguments.of("only lastName",
                        new UpdateUserProfileRequest(null, "Apellido", null),
                        BASE_FIRST, "Apellido", BASE_URL),
                Arguments.of("only profileImageUrl",
                        new UpdateUserProfileRequest(null, null, "https://img.test/new.jpg"),
                        BASE_FIRST, BASE_LAST, "https://img.test/new.jpg"),
                Arguments.of("nothing (all null)",
                        new UpdateUserProfileRequest(null, null, null),
                        BASE_FIRST, BASE_LAST, BASE_URL)
        );
    }

    // =========================================================
    // getProfile
    // =========================================================

    @Nested
    @DisplayName("getProfile")
    class GetProfile {

        @Test
        @DisplayName("returns the profile of that user, mapped from the entity")
        void returnsProfile() {
            User user = givenUser(UserStatus.ACTIVE);

            UserProfileResponse result = userService.getProfile(user.getId());

            assertThat(result).isEqualTo(profileOf(user));
        }

        @ParameterizedTest(name = "{0} users can be read")
        @ValueSource(strings = {"ACTIVE", "PENDING_VERIFICATION", "SUSPENDED"})
        @DisplayName("reading a profile does not depend on the account status")
        void anyStatusCanBeRead(String status) {
            User user = givenUser(UserStatus.valueOf(status));

            assertThat(userService.getProfile(user.getId()).id()).isEqualTo(user.getId());
        }

        @Test
        @DisplayName("404 – unknown user, and the mapper is never called")
        void notFound() {
            UUID id = givenNoUser();

            UserNotFoundException ex = thrown(UserNotFoundException.class,
                    HttpStatus.NOT_FOUND, () -> userService.getProfile(id));

            assertThat(ex.getUserId()).isEqualTo(id);
            verifyNoInteractions(userMapper);
        }

        @Test
        @DisplayName("null userId is a caller error, not a lookup")
        void nullId() {
            assertThatThrownBy(() -> userService.getProfile(null))
                    .isInstanceOf(NullArgumentException.class) // ← era IllegalArgumentException
                    .isInstanceOf(IllegalArgumentException.class);

            verifyNoInteractions(userRepository, userMapper);
        }
    }

    // =========================================================
    // updateProfile
    // =========================================================

    @Nested
    @DisplayName("updateProfile")
    class UpdateProfile {

        @Test
        @DisplayName("applies every provided field and the response reflects the UPDATED state")
        void updatesAllFields() {
            User user = givenUser(UserStatus.ACTIVE);

            UserProfileResponse result = userService.updateProfile(user.getId(),
                    new UpdateUserProfileRequest("Nuevo", "Apellido", "https://img.test/p.jpg"));

            assertThat(user.getFirstName()).isEqualTo("Nuevo");
            assertThat(user.getLastName()).isEqualTo("Apellido");
            assertThat(user.getProfileImageUrl()).isEqualTo("https://img.test/p.jpg");
            // The mapper must run AFTER the mutation, not before.
            assertThat(result.firstName()).isEqualTo("Nuevo");
            assertThat(result.lastName()).isEqualTo("Apellido");
            assertThat(result.profileImageUrl()).isEqualTo("https://img.test/p.jpg");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.artelier.api.user.service.UserServiceTest#partialUpdates")
        @DisplayName("partial update: null means leave unchanged (never clear)")
        void partialUpdate(String name, UpdateUserProfileRequest request,
                           String first, String last, String url) {
            User user = givenUser(UserStatus.ACTIVE);

            UserProfileResponse result = userService.updateProfile(user.getId(), request);

            assertThat(user.getFirstName()).isEqualTo(first);
            assertThat(user.getLastName()).isEqualTo(last);
            assertThat(user.getProfileImageUrl()).isEqualTo(url);
            assertThat(result.firstName()).isEqualTo(first);
            assertThat(result.lastName()).isEqualTo(last);
            assertThat(result.profileImageUrl()).isEqualTo(url);
        }

        @Test
        @DisplayName("never touches username, role, status, password, phone or emails")
        void protectedFieldsAreUntouched() {
            User user = givenUser(UserStatus.ACTIVE);
            var emailsBefore = user.getEmails();

            userService.updateProfile(user.getId(),
                    new UpdateUserProfileRequest("Nuevo", "Apellido", "https://img.test/p.jpg"));

            assertThat(user.getUsername()).isEqualTo("geronimo");
            assertThat(user.getRole()).isEqualTo(Role.BUYER);
            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(user.getPasswordHash()).isEqualTo("hash");
            assertThat(user.getPhoneCountryCode()).isEqualTo("+57");
            assertThat(user.getPhoneNumber()).isEqualTo("3001234567");
            assertThat(user.getPhoneVerifiedAt()).isEqualTo(PHONE_VERIFIED_AT);
            assertThat(user.getEmails()).isSameAs(emailsBefore).isEmpty();
        }

        @Test
        @DisplayName("a PENDING_VERIFICATION account can still edit its profile")
        void pendingAccountCanUpdate() {
            User user = givenUser(UserStatus.PENDING_VERIFICATION);

            userService.updateProfile(user.getId(),
                    new UpdateUserProfileRequest("Nuevo", null, null));

            assertThat(user.getFirstName()).isEqualTo("Nuevo");
            assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING_VERIFICATION);
        }

        @Test
        @DisplayName("403 – suspended account: nothing changes and nothing is mapped")
        void suspendedAccountIsRejected() {
            User user = givenUser(UserStatus.SUSPENDED);

            // El servicio lanza UserSuspendedException (subclase de ArtelierException → 403).
            UserSuspendedException ex = thrown(UserSuspendedException.class, HttpStatus.FORBIDDEN, () ->
                    userService.updateProfile(user.getId(),
                            new UpdateUserProfileRequest("Nuevo", "Apellido", "https://img.test/p.jpg")));

            assertThat(ex.getUserId()).isEqualTo(user.getId());
            assertThat(user.getFirstName()).isEqualTo(BASE_FIRST);
            assertThat(user.getLastName()).isEqualTo(BASE_LAST);
            assertThat(user.getProfileImageUrl()).isEqualTo(BASE_URL);
            assertThat(user.getStatus()).isEqualTo(UserStatus.SUSPENDED);
            verifyNoInteractions(userMapper);
        }

        @Test
        @DisplayName("404 – unknown user")
        void notFound() {
            UUID id = givenNoUser();

            UserNotFoundException ex = thrown(UserNotFoundException.class, HttpStatus.NOT_FOUND, () ->
                    userService.updateProfile(id, new UpdateUserProfileRequest("Nuevo", null, null)));

            assertThat(ex.getUserId()).isEqualTo(id);
            verifyNoInteractions(userMapper);
        }

        @Test
        @DisplayName("null userId or null request are caller errors")
        void nullArguments() {
            User user = givenUser(UserStatus.ACTIVE);

            assertThatThrownBy(() -> userService.updateProfile(null,
                    new UpdateUserProfileRequest("Nuevo", null, null)))
                    .isInstanceOf(NullArgumentException.class)     // ← añadido
                    .isInstanceOf(IllegalArgumentException.class); // ← se mantiene
            assertThatThrownBy(() -> userService.updateProfile(user.getId(), null))
                    .isInstanceOf(NullArgumentException.class)     // ← añadido
                    .isInstanceOf(IllegalArgumentException.class); // ← se mantiene

            // Nada se mutó: el fallo fue antes de tocar la entidad.
            assertThat(user.getFirstName()).isEqualTo(BASE_FIRST);
            assertThat(user.getLastName()).isEqualTo(BASE_LAST);
            assertThat(user.getProfileImageUrl()).isEqualTo(BASE_URL);
        }
    }

    // =========================================================
    // suspend
    // =========================================================

    @Nested
    @DisplayName("suspend")
    class Suspend {

        @ParameterizedTest(name = "{0} → SUSPENDED")
        @ValueSource(strings = {"ACTIVE", "PENDING_VERIFICATION"})
        void suspendsUser(String from) {
            User user = givenUser(UserStatus.valueOf(from));

            userService.suspend(user.getId());

            assertThat(user.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        }

        @Test
        @DisplayName("idempotent: suspending an already suspended user does not fail")
        void idempotent() {
            User user = givenUser(UserStatus.SUSPENDED);

            userService.suspend(user.getId());

            assertThat(user.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        }

        @Test
        @DisplayName("changes the status and nothing else")
        void onlyStatusChanges() {
            User user = givenUser(UserStatus.ACTIVE);

            userService.suspend(user.getId());

            assertThat(user.getRole()).isEqualTo(Role.BUYER);
            assertThat(user.getUsername()).isEqualTo("geronimo");
            assertThat(user.getFirstName()).isEqualTo(BASE_FIRST);
            assertThat(user.getPasswordHash()).isEqualTo("hash");
            assertThat(user.getEmails()).isEmpty();
        }

        @Test
        @DisplayName("404 – unknown user")
        void notFound() {
            UUID id = givenNoUser();

            UserNotFoundException ex = thrown(UserNotFoundException.class,
                    HttpStatus.NOT_FOUND, () -> userService.suspend(id));

            assertThat(ex.getUserId()).isEqualTo(id);
        }

        @Test
        @DisplayName("null userId is a caller error")
        void nullId() {
            assertThatThrownBy(() -> userService.suspend(null))
                    .isInstanceOf(NullArgumentException.class)     // ← añadido
                    .isInstanceOf(IllegalArgumentException.class); // ← se mantiene
            verifyNoInteractions(userRepository);
        }
    }

    // =========================================================
    // activate (administrative: lifts a suspension)
    // =========================================================

    @Nested
    @DisplayName("activate")
    class Activate {

        @Test
        @DisplayName("SUSPENDED → ACTIVE")
        void liftsSuspension() {
            User user = givenUser(UserStatus.SUSPENDED);

            userService.activate(user.getId());

            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        }

        @Test
        @DisplayName("idempotent: activating an already active user does not fail")
        void idempotent() {
            User user = givenUser(UserStatus.ACTIVE);

            userService.activate(user.getId());

            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        }

        @Test
        @DisplayName("changes the status and nothing else")
        void onlyStatusChanges() {
            User user = givenUser(UserStatus.SUSPENDED);

            userService.activate(user.getId());

            assertThat(user.getRole()).isEqualTo(Role.BUYER);
            assertThat(user.getUsername()).isEqualTo("geronimo");
            assertThat(user.getFirstName()).isEqualTo(BASE_FIRST);
            assertThat(user.getPasswordHash()).isEqualTo("hash");
        }

        @Test
        @DisplayName("404 – unknown user")
        void notFound() {
            UUID id = givenNoUser();

            UserNotFoundException ex = thrown(UserNotFoundException.class,
                    HttpStatus.NOT_FOUND, () -> userService.activate(id));

            assertThat(ex.getUserId()).isEqualTo(id);
        }

        @Test
        @DisplayName("null userId is a caller error")
        void nullId() {
            assertThatThrownBy(() -> userService.activate(null))
                    .isInstanceOf(NullArgumentException.class)     // ← añadido
                    .isInstanceOf(IllegalArgumentException.class); // ← se mantiene
            verifyNoInteractions(userRepository);
        }
    }

    // =========================================================
    // listUsers
    // =========================================================

    @Nested
    @DisplayName("listUsers")
    class ListUsers {

        @Test
        @DisplayName("negative page is rejected (InvalidPaginationException), repository never hit")
        void negativePageIsRejected() {
            assertThatThrownBy(() -> userService.listUsers(-1, 10))
                    .isInstanceOf(InvalidPaginationException.class);

            verifyNoInteractions(userRepository, userMapper);
        }

        @ParameterizedTest(name = "size {0} is rejected")
        @ValueSource(ints = {0, -1, 101, Integer.MAX_VALUE})
        @DisplayName("size outside 1..100 is rejected (InvalidPaginationException)")
        void invalidSizeIsRejected(int size) {
            assertThatThrownBy(() -> userService.listUsers(0, size))
                    .isInstanceOf(InvalidPaginationException.class);

            verifyNoInteractions(userRepository, userMapper);
        }

        @ParameterizedTest(name = "page {0}, size {1} reaches the repository as asked")
        @CsvSource({"0,1", "0,100", "5,20", "0,10"})
        void validRequestsAreForwardedAsAsked(int page, int size) {
            when(userRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());

            userService.listUsers(page, size);

            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(userRepository).findAll(captor.capture());
            assertThat(captor.getValue().getPageNumber()).isEqualTo(page);
            assertThat(captor.getValue().getPageSize()).isEqualTo(size);
        }

        @Test
        @DisplayName("maps every user, keeps order and paging metadata")
        void mapsEachUserToProfile() {
            User first = userWithStatus(UserStatus.ACTIVE);
            User second = userWithStatus(UserStatus.SUSPENDED);
            when(userRepository.findAll(any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(first, second), PageRequest.of(0, 2), 25));
            when(userMapper.toProfileResponse(any(User.class)))
                    .thenAnswer(inv -> profileOf(inv.getArgument(0)));

            Page<UserProfileResponse> result = userService.listUsers(0, 2);

            assertThat(result.getContent()).containsExactly(profileOf(first), profileOf(second));
            assertThat(result.getTotalElements()).isEqualTo(25);
            assertThat(result.getTotalPages()).isEqualTo(13);
            assertThat(result.getNumber()).isZero();
        }

        @Test
        @DisplayName("an out-of-range page is an empty page, never null and never an error")
        void outOfRangePageIsEmpty() {
            when(userRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());

            Page<UserProfileResponse> result = userService.listUsers(999, 10);

            assertThat(result).isNotNull();
            assertThat(result.getContent()).isEmpty();
        }
    }
}