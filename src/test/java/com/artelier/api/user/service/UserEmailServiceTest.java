package com.artelier.api.user.service;

import com.artelier.api.messaging.kafka.email.event.EmailVerificationRequested;
import com.artelier.api.messaging.kafka.email.producer.EmailVerificationProducer;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.exception.NullArgumentException;
import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.*;
import com.artelier.api.user.mapper.UserEmailMapper;
import com.artelier.api.user.repository.UserEmailRepository;
import com.artelier.api.user.repository.UserRepository;
import com.artelier.api.user.service.impl.UserEmailServiceImpl;
import com.artelier.api.verification.exception.InvalidEmailVerificationTokenException;
import com.artelier.api.verification.exception.VerificationResendTooSoonException;
import com.artelier.api.verification.service.AccountVerificationService;
import com.artelier.api.verification.service.EmailVerificationTokens;
import com.artelier.api.verification.service.VerificationRateLimiter;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.*;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("UserEmailService")
class UserEmailServiceTest {

    @Mock private UserEmailRepository emailRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserEmailMapper userEmailMapper;
    @Mock private EmailVerificationTokens tokens;
    @Mock private EmailVerificationProducer verificationProducer;
    @Mock private VerificationRateLimiter rateLimiter;
    @Mock private AccountVerificationService accountVerificationService;

    @InjectMocks private UserEmailServiceImpl service;

    private UUID userId;
    private User user;
    private User otherUser;
    private Locale originalLocale;

    @BeforeEach
    void setUp() {
        originalLocale = Locale.getDefault();
        userId = UUID.randomUUID();
        user = User.builder().id(userId).username("Geronimo01")
                .role(Role.BUYER).status(UserStatus.ACTIVE).build();
        otherUser = User.builder().id(UUID.randomUUID()).username("other")
                .role(Role.BUYER).status(UserStatus.ACTIVE).build();

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userEmailMapper.toResponse(any(UserEmail.class)))
                .thenAnswer(inv -> responseOf(inv.getArgument(0)));

        // El mapper es un mock: se replica el comportamiento real de MapStruct
        when(userEmailMapper.toEntity(any(User.class), anyString(), anyBoolean(), anyBoolean(), any(Instant.class)))
                .thenAnswer(inv -> UserEmail.builder()
                        .user(inv.getArgument(0))
                        .email(inv.getArgument(1))
                        .primary(inv.getArgument(2))
                        .verified(inv.getArgument(3))
                        .createdAt(inv.getArgument(4))
                        .build());
        doAnswer(inv -> {
            UserEmail e = inv.getArgument(2);
            e.setVerified(inv.getArgument(0));
            e.setVerifiedAt(inv.getArgument(1));
            return null;
        }).when(userEmailMapper).updateVerification(anyBoolean(), any(Instant.class), any(UserEmail.class));
        doCallRealMethod().when(userEmailMapper).updatePrimary(anyBoolean(), any(UserEmail.class));

        when(emailRepository.saveAndFlush(any(UserEmail.class))).thenAnswer(inv -> {
            UserEmail e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId(UUID.randomUUID());
            }
            return e;
        });
        when(tokens.issue(any(UUID.class), anyString()))
                .thenAnswer(inv -> "token-for-" + inv.getArgument(0));
        givenEmails();
    }

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    private static UserEmail emailOf(User owner, String address, boolean primary, boolean verified) {
        return UserEmail.builder()
                .id(UUID.randomUUID())
                .email(address)
                .user(owner)
                .primary(primary)
                .verified(verified)
                .verifiedAt(verified ? Instant.now().minusSeconds(3600) : null)
                .build();
    }

    private UserEmail email(String address, boolean primary, boolean verified) {
        return emailOf(user, address, primary, verified);
    }

    private static UserEmailResponse responseOf(UserEmail e) {
        return new UserEmailResponse(e.getId(), e.getEmail(), e.isPrimary(),
                e.isVerified(), e.getVerifiedAt(), null);
    }


    private void givenEmails(UserEmail... owned) {
        List<UserEmail> all = List.of(owned);

        user.getEmails().clear();
        user.getEmails().addAll(all);

        when(emailRepository.findByUserId(userId)).thenReturn(all);
        when(emailRepository.countByUserId(userId)).thenReturn((long) all.size());

        for (UserEmail e : all) {
            registerLookups(e);
            when(emailRepository.findByIdAndUserId(e.getId(), userId)).thenReturn(Optional.of(e));
            when(emailRepository.findByIdAndUserIdWithUser(e.getId(), userId)).thenReturn(Optional.of(e));
        }
    }


    private void givenForeignEmail(UserEmail foreign) {
        registerLookups(foreign);
    }

    private void registerLookups(UserEmail e) {
        when(emailRepository.findById(e.getId())).thenReturn(Optional.of(e));
        when(emailRepository.findByEmail(e.getEmail())).thenReturn(Optional.of(e));
        when(emailRepository.existsByEmail(e.getEmail())).thenReturn(true);
    }

    private UserEmail[] existingEmails(int n) {
        return IntStream.range(0, n)
                .mapToObj(i -> email("existing" + i + "@example.com", i == 0, true))
                .toArray(UserEmail[]::new);
    }

    private static <T extends ArtelierException> T thrown(
            Class<T> type, HttpStatus status, ThrowingCallable call) {
        Throwable t = catchThrowable(call);
        assertThat(t).isInstanceOf(type);
        T ex = type.cast(t);
        assertThat(ex.getStatus()).isEqualTo(status);
        return ex;
    }

    private void assertNothingChanged() {
        verify(emailRepository, never()).saveAndFlush(any(UserEmail.class));
        verify(emailRepository, never()).save(any(UserEmail.class));
        verify(emailRepository, never()).delete(any(UserEmail.class));
        verifyNoInteractions(tokens, verificationProducer);
    }

    @Nested
    @DisplayName("addEmail")
    class AddEmail {

        @Test
        @DisplayName("persists a pending, non-primary email and publishes the verification event")
        void addsPendingEmail() {
            givenEmails(existingEmails(1));

            UserEmailResponse response = service.addEmail(userId, "second@example.com");

            ArgumentCaptor<UserEmail> captor = ArgumentCaptor.forClass(UserEmail.class);
            verify(emailRepository).saveAndFlush(captor.capture());
            UserEmail saved = captor.getValue();
            assertThat(saved.getEmail()).isEqualTo("second@example.com");
            assertThat(saved.getUser()).isSameAs(user);
            assertThat(saved.isPrimary()).isFalse();
            assertThat(saved.isVerified()).isFalse();
            assertThat(saved.getVerifiedAt()).isNull();
            assertThat(saved.getId()).isNotNull();

            assertThat(response.email()).isEqualTo("second@example.com");
            assertThat(response.isPrimary()).isFalse();
            assertThat(response.isVerified()).isFalse();
            assertThat(response.verifiedAt()).isNull();

            InOrder order = inOrder(emailRepository, tokens, verificationProducer);
            order.verify(emailRepository).saveAndFlush(saved);
            order.verify(tokens).issue(saved.getId(), "second@example.com");
            order.verify(verificationProducer).publish(refEq(new EmailVerificationRequested(
                    userId, "second@example.com", "token-for-" + saved.getId())));
        }

        @Test
        @DisplayName("normalizes the address (trim + lowercase) before saving")
        void normalizesEmail() {
            service.addEmail(userId, "  Second@Example.COM ");

            ArgumentCaptor<UserEmail> captor = ArgumentCaptor.forClass(UserEmail.class);
            verify(emailRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getEmail()).isEqualTo("second@example.com");
        }

        @Test
        @DisplayName("normalization must not depend on the JVM default locale (Turkish dotless i)")
        void normalizationIsLocaleIndependent() {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            service.addEmail(userId, "INFO@EXAMPLE.COM");

            ArgumentCaptor<UserEmail> captor = ArgumentCaptor.forClass(UserEmail.class);
            verify(emailRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getEmail()).isEqualTo("info@example.com");
        }

        @Test
        @DisplayName("the duplicate check also uses the normalized address")
        void duplicateIsDetectedAfterNormalization() {
            givenForeignEmail(emailOf(otherUser, "taken@example.com", true, true));

            thrown(UserEmailAlreadyRegisteredException.class, HttpStatus.CONFLICT,
                    () -> service.addEmail(userId, "  TAKEN@Example.com "));

            assertNothingChanged();
        }

        @Test
        @DisplayName("a PENDING_VERIFICATION account can add emails (it is how it gets activated)")
        void pendingAccountCanAdd() {
            user.setStatus(UserStatus.PENDING_VERIFICATION);

            assertThatCode(() -> service.addEmail(userId, "new@example.com"))
                    .doesNotThrowAnyException();

            verify(verificationProducer).publish(any(EmailVerificationRequested.class));
        }

        @ParameterizedTest(name = "{0} existing emails: accepted")
        @ValueSource(ints = {0, 1, 2})
        @DisplayName("up to three emails per account")
        void acceptsUpToThree(int existing) {
            givenEmails(existingEmails(existing));

            assertThatCode(() -> service.addEmail(userId, "new@example.com"))
                    .doesNotThrowAnyException();

            verify(emailRepository).saveAndFlush(any(UserEmail.class));
        }

        @ParameterizedTest(name = "{0} existing emails: rejected")
        @ValueSource(ints = {3, 4})
        @DisplayName("409 – the fourth email is rejected")
        void rejectsFourth(int existing) {
            givenEmails(existingEmails(existing));

            EmailCollectionPolicyViolationException ex = thrown(
                    EmailCollectionPolicyViolationException.class, HttpStatus.CONFLICT,
                    () -> service.addEmail(userId, "new@example.com"));

            assertThat(ex.getReason())
                    .isEqualTo(EmailCollectionPolicyViolationException.Reason.MAX_EMAILS_REACHED);
            assertThat(ex.getUserId()).isEqualTo(userId);
            assertNothingChanged();
        }

        @Test
        @DisplayName("409 – the address is already on this very account")
        void duplicateOnSameAccount() {
            givenEmails(email("mine@example.com", true, true));

            UserEmailAlreadyRegisteredException ex = thrown(
                    UserEmailAlreadyRegisteredException.class, HttpStatus.CONFLICT,
                    () -> service.addEmail(userId, "mine@example.com"));

            assertThat(ex.getEmail()).isEqualTo("mine@example.com");
            assertNothingChanged();
        }

        @ParameterizedTest(name = "owner verified = {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("409 – globally unique: taken by another account, verified or not")
        void duplicateOnAnotherAccount(boolean verified) {
            givenForeignEmail(emailOf(otherUser, "taken@example.com", verified, verified));

            thrown(UserEmailAlreadyRegisteredException.class, HttpStatus.CONFLICT,
                    () -> service.addEmail(userId, "taken@example.com"));

            assertNothingChanged();
        }

        @Test
        @DisplayName("409 – concurrent insert: the DB unique constraint wins, nothing is sent")
        void raceOnUniqueConstraint() {
            when(emailRepository.saveAndFlush(any(UserEmail.class)))
                    .thenThrow(new DataIntegrityViolationException("uk_user_emails_email"));

            UserEmailAlreadyRegisteredException ex = thrown(
                    UserEmailAlreadyRegisteredException.class, HttpStatus.CONFLICT,
                    () -> service.addEmail(userId, "new@example.com"));

            assertThat(ex.getEmail()).isEqualTo("new@example.com");
            verifyNoInteractions(tokens, verificationProducer);
        }

        @Test
        @DisplayName("403 – suspended account")
        void suspendedAccount() {
            user.setStatus(UserStatus.SUSPENDED);

            UserSuspendedException ex = thrown(UserSuspendedException.class, HttpStatus.FORBIDDEN,
                    () -> service.addEmail(userId, "new@example.com"));

            assertThat(ex.getUserId()).isEqualTo(userId);
            assertNothingChanged();
        }

        @Test
        @DisplayName("null address is a caller error, never persisted")
        void nullAddress() {
            assertThatThrownBy(() -> service.addEmail(userId, null))
                    .isInstanceOf(NullArgumentException.class);

            assertNothingChanged();
        }

        @ParameterizedTest(name = "[{0}] is not a valid address")
        @ValueSource(strings = {"", "   ", "not-an-email", "a@"})
        @DisplayName("blank or malformed address is a caller error, never persisted")
        void invalidAddress(String address) {
            assertThatThrownBy(() -> service.addEmail(userId, address))
                    .isInstanceOf(IllegalArgumentException.class);

            assertNothingChanged();
        }

        @Test
        @DisplayName("null userId is a caller error")
        void nullUserId() {
            assertThatThrownBy(() -> service.addEmail(null, "new@example.com"))
                    .isInstanceOf(NullArgumentException.class);

            assertNothingChanged();
        }
    }

    @Nested
    @DisplayName("verifyEmail")
    class VerifyEmail {

        @Test
        @DisplayName("the first verified email becomes primary (V1 forbids a primary that is not verified)")
        void firstVerifiedBecomesPrimary() {
            UserEmail pending = email("first@example.com", false, false);
            givenEmails(pending);
            when(tokens.parse("tok")).thenReturn(pending.getId());

            Instant before = Instant.now();
            UserEmailResponse response = service.verifyEmail("tok");
            Instant after = Instant.now();

            assertThat(pending.isVerified()).isTrue();
            assertThat(pending.getVerifiedAt()).isBetween(before, after);
            assertThat(pending.isPrimary()).isTrue();
            assertThat(response.isPrimary()).isTrue();
            assertThat(response.isVerified()).isTrue();
            assertThat(response.verifiedAt()).isEqualTo(pending.getVerifiedAt());
        }

        @Test
        @DisplayName("persists the change first, then asks for the account activation")
        void persistsThenActivates() {
            UserEmail pending = email("first@example.com", false, false);
            givenEmails(pending);
            when(tokens.parse("tok")).thenReturn(pending.getId());

            service.verifyEmail("tok");

            InOrder order = inOrder(emailRepository, accountVerificationService);
            order.verify(emailRepository).saveAndFlush(pending);
            order.verify(accountVerificationService).activateIfEligible(userId);
        }

        @Test
        @DisplayName("with two pending emails, only the one verified becomes primary")
        void onlyTheVerifiedOneIsPromoted() {
            UserEmail first = email("first@example.com", false, false);
            UserEmail second = email("second@example.com", false, false);
            givenEmails(first, second);
            when(tokens.parse("tok")).thenReturn(second.getId());

            service.verifyEmail("tok");

            assertThat(second.isPrimary()).isTrue();
            assertThat(first.isPrimary()).isFalse();
            assertThat(first.isVerified()).isFalse();
        }

        @Test
        @DisplayName("a later verified email does NOT take over the primary")
        void laterVerifiedStaysSecondary() {
            UserEmail primary = email("primary@example.com", true, true);
            UserEmail pending = email("second@example.com", false, false);
            givenEmails(primary, pending);
            when(tokens.parse("tok")).thenReturn(pending.getId());

            service.verifyEmail("tok");

            assertThat(pending.isVerified()).isTrue();
            assertThat(pending.isPrimary()).isFalse();
            assertThat(primary.isPrimary()).isTrue();
            verify(accountVerificationService).activateIfEligible(userId);
        }

        @Test
        @DisplayName("an already verified email is a no-op: same timestamp, no write, no activation")
        void alreadyVerified() {
            UserEmail already = email("a@example.com", true, true);
            Instant originalVerifiedAt = already.getVerifiedAt();
            givenEmails(already);
            when(tokens.parse("tok")).thenReturn(already.getId());

            UserEmailResponse response = service.verifyEmail("tok");

            assertThat(already.getVerifiedAt()).isEqualTo(originalVerifiedAt);
            assertThat(already.isPrimary()).isTrue();
            assertThat(response.isVerified()).isTrue();
            verify(emailRepository, never()).saveAndFlush(any(UserEmail.class));
            verifyNoInteractions(accountVerificationService);
        }

        @ParameterizedTest(name = "reason {0}")
        @EnumSource(InvalidEmailVerificationTokenException.Reason.class)
        @DisplayName("400 – a rejected token propagates and nothing is touched")
        void invalidToken(InvalidEmailVerificationTokenException.Reason reason) {
            UserEmail pending = email("first@example.com", false, false);
            givenEmails(pending);
            InvalidEmailVerificationTokenException exception = switch (reason) {
                case INVALID_OR_EXPIRED -> InvalidEmailVerificationTokenException.invalidOrExpired(null);
                case MALFORMED_SUBJECT -> InvalidEmailVerificationTokenException.malformedSubject(null);
            };
            when(tokens.parse("bad")).thenThrow(exception);

            InvalidEmailVerificationTokenException ex = thrown(
                    InvalidEmailVerificationTokenException.class, HttpStatus.BAD_REQUEST,
                    () -> service.verifyEmail("bad"));

            assertThat(ex.getReason()).isEqualTo(reason);
            assertThat(pending.isVerified()).isFalse();
            verify(emailRepository, never()).saveAndFlush(any(UserEmail.class));
            verifyNoInteractions(accountVerificationService);
        }

        @Test
        @DisplayName("404 – the email was removed after the token was issued")
        void emailNoLongerExists() {
            UUID emailId = UUID.randomUUID();
            when(tokens.parse("tok")).thenReturn(emailId);

            UserEmailNotFoundException ex = thrown(UserEmailNotFoundException.class,
                    HttpStatus.NOT_FOUND, () -> service.verifyEmail("tok"));

            assertThat(ex.getEmailId()).isEqualTo(emailId);
            verify(emailRepository, never()).saveAndFlush(any(UserEmail.class));
            verifyNoInteractions(accountVerificationService);
        }

        @Test
        @DisplayName("a SUSPENDED owner still verifies the email, and verifying never lifts the suspension")
        void suspendedOwnerStillVerifies() {
            user.setStatus(UserStatus.SUSPENDED);
            UserEmail pending = email("first@example.com", false, false);
            givenEmails(pending);
            when(tokens.parse("tok")).thenReturn(pending.getId());

            UserEmailResponse response = service.verifyEmail("tok");

            assertThat(pending.isVerified()).isTrue();
            assertThat(response.isVerified()).isTrue();
            assertThat(user.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        }
    }

    @Nested
    @DisplayName("findVerifiedOwner")
    class FindVerifiedOwner {

        @Test
        @DisplayName("returns the owner of a verified email, looked up normalized")
        void verified() {
            givenEmails(email("a@example.com", true, true));

            assertThat(service.findVerifiedOwner("  A@Example.COM ")).contains(user);
        }

        @Test
        @DisplayName("works under any default locale")
        void localeIndependent() {
            givenEmails(email("info@example.com", true, true));
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            assertThat(service.findVerifiedOwner("INFO@EXAMPLE.COM")).contains(user);
        }

        @Test
        @DisplayName("empty for a pending email: it cannot be used to log in")
        void pending() {
            givenEmails(email("a@example.com", false, false));

            assertThat(service.findVerifiedOwner("a@example.com")).isEmpty();
        }

        @Test
        @DisplayName("empty for an unknown email")
        void unknown() {
            assertThat(service.findVerifiedOwner("ghost@example.com")).isEmpty();
        }

        @ParameterizedTest(name = "[{0}] is not a valid identifier")
        @NullSource
        @ValueSource(strings = {"", "   "})
        @DisplayName("null or blank is a caller error")
        void invalidIdentifier(String address) {
            assertThatThrownBy(() -> service.findVerifiedOwner(address))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("setPrimary")
    class SetPrimary {

        @Test
        @DisplayName("swaps the primary; the old one is flushed demoted BEFORE the new one is flushed promoted")
        void swapsPrimary() {
            UserEmail oldPrimary = email("old@example.com", true, true);
            UserEmail newPrimary = email("new@example.com", false, true);
            givenEmails(oldPrimary, newPrimary);
            List<String> flushTrace = new ArrayList<>();
            when(emailRepository.saveAndFlush(any(UserEmail.class))).thenAnswer(inv -> {
                UserEmail e = inv.getArgument(0);
                flushTrace.add(e.getEmail() + ":" + e.isPrimary());
                return e;
            });

            UserEmailResponse response = service.setPrimary(userId, newPrimary.getId());

            assertThat(flushTrace).containsExactly("old@example.com:false", "new@example.com:true");
            assertThat(oldPrimary.isPrimary()).isFalse();
            assertThat(newPrimary.isPrimary()).isTrue();
            assertThat(response.email()).isEqualTo("new@example.com");
            assertThat(response.isPrimary()).isTrue();
        }

        @Test
        @DisplayName("with three emails exactly one ends up primary and the third is untouched")
        void exactlyOnePrimary() {
            UserEmail a = email("a@example.com", true, true);
            UserEmail b = email("b@example.com", false, true);
            UserEmail c = email("c@example.com", false, true);
            givenEmails(a, b, c);

            service.setPrimary(userId, c.getId());

            assertThat(Stream.of(a, b, c).filter(UserEmail::isPrimary)).containsExactly(c);
            assertThat(b.isVerified()).isTrue();
        }

        @Test
        @DisplayName("409 – an unverified email cannot be primary; the current primary is kept")
        void unverifiedCandidate() {
            UserEmail primary = email("primary@example.com", true, true);
            UserEmail pending = email("pending@example.com", false, false);
            givenEmails(primary, pending);

            UserEmailNotVerifiedException ex = thrown(UserEmailNotVerifiedException.class,
                    HttpStatus.CONFLICT, () -> service.setPrimary(userId, pending.getId()));

            assertThat(ex.getEmailId()).isEqualTo(pending.getId());
            assertThat(pending.isPrimary()).isFalse();
            assertThat(primary.isPrimary()).isTrue();
            assertNothingChanged();
        }

        @Test
        @DisplayName("choosing the current primary again is an idempotent no-op")
        void alreadyPrimary() {
            UserEmail primary = email("primary@example.com", true, true);
            UserEmail other = email("other@example.com", false, true);
            givenEmails(primary, other);

            UserEmailResponse response = service.setPrimary(userId, primary.getId());

            assertThat(response.isPrimary()).isTrue();
            assertThat(other.isPrimary()).isFalse();
            assertNothingChanged();
        }

        @Test
        @DisplayName("404 – an email of ANOTHER account behaves as if it did not exist, and is not touched")
        void foreignEmail() {
            UserEmail foreign = emailOf(otherUser, "foreign@example.com", false, true);
            givenEmails(email("mine@example.com", true, true));
            givenForeignEmail(foreign);

            UserEmailNotFoundException ex = thrown(UserEmailNotFoundException.class,
                    HttpStatus.NOT_FOUND, () -> service.setPrimary(userId, foreign.getId()));

            assertThat(ex.getEmailId()).isEqualTo(foreign.getId());
            assertThat(ex.getUserId()).isEqualTo(userId);
            assertThat(foreign.isPrimary()).isFalse();
            assertNothingChanged();
        }

        @Test
        @DisplayName("404 – unknown email")
        void unknownEmail() {
            givenEmails(email("mine@example.com", true, true));

            thrown(UserEmailNotFoundException.class, HttpStatus.NOT_FOUND,
                    () -> service.setPrimary(userId, UUID.randomUUID()));

            assertNothingChanged();
        }

        @Test
        @DisplayName("404 – unknown user")
        void unknownUser() {
            when(userRepository.findById(userId)).thenReturn(Optional.empty());

            thrown(UserNotFoundException.class, HttpStatus.NOT_FOUND,
                    () -> service.setPrimary(userId, UUID.randomUUID()));

            assertNothingChanged();
        }

        @Test
        @DisplayName("403 – suspended account: the primary does not move")
        void suspendedAccount() {
            UserEmail oldPrimary = email("old@example.com", true, true);
            UserEmail candidate = email("new@example.com", false, true);
            givenEmails(oldPrimary, candidate);
            user.setStatus(UserStatus.SUSPENDED);

            thrown(UserSuspendedException.class, HttpStatus.FORBIDDEN,
                    () -> service.setPrimary(userId, candidate.getId()));

            assertThat(oldPrimary.isPrimary()).isTrue();
            assertThat(candidate.isPrimary()).isFalse();
            assertNothingChanged();
        }

        @Test
        @DisplayName("null identifiers are caller errors")
        void nullArguments() {
            UUID emailId = UUID.randomUUID();

            assertThatThrownBy(() -> service.setPrimary(null, emailId))
                    .isInstanceOf(NullArgumentException.class);
            assertThatThrownBy(() -> service.setPrimary(userId, null))
                    .isInstanceOf(NullArgumentException.class);

            assertNothingChanged();
        }
    }

    @Nested
    @DisplayName("removeEmail")
    class RemoveEmail {

        @Test
        @DisplayName("removes a secondary email")
        void removesSecondary() {
            UserEmail primary = email("primary@example.com", true, true);
            UserEmail secondary = email("second@example.com", false, true);
            givenEmails(primary, secondary);

            service.removeEmail(userId, secondary.getId());

            verify(emailRepository).delete(secondary);
            verify(emailRepository, never()).delete(primary);
        }

        @Test
        @DisplayName("removes a pending secondary email too")
        void removesPendingSecondary() {
            UserEmail primary = email("primary@example.com", true, true);
            UserEmail pending = email("pending@example.com", false, false);
            givenEmails(primary, pending);

            service.removeEmail(userId, pending.getId());

            verify(emailRepository).delete(pending);
        }

        @Test
        @DisplayName("409 – the primary cannot be removed, even when there are other emails")
        void primaryCannotBeRemoved() {
            UserEmail primary = email("primary@example.com", true, true);
            givenEmails(primary, email("second@example.com", false, true),
                    email("third@example.com", false, false));

            EmailCollectionPolicyViolationException ex = thrown(
                    EmailCollectionPolicyViolationException.class, HttpStatus.CONFLICT,
                    () -> service.removeEmail(userId, primary.getId()));

            assertThat(ex.getReason())
                    .isEqualTo(EmailCollectionPolicyViolationException.Reason.PRIMARY_EMAIL_NOT_REMOVABLE);
            assertThat(ex.getEmailId()).isEqualTo(primary.getId());
            assertNothingChanged();
        }

        @Test
        @DisplayName("409 – the only email of the account cannot be removed")
        void onlyEmailCannotBeRemoved() {
            UserEmail onlyPending = email("pending@example.com", false, false);
            givenEmails(onlyPending);

            EmailCollectionPolicyViolationException ex = thrown(
                    EmailCollectionPolicyViolationException.class, HttpStatus.CONFLICT,
                    () -> service.removeEmail(userId, onlyPending.getId()));

            assertThat(ex.getReason())
                    .isEqualTo(EmailCollectionPolicyViolationException.Reason.LAST_EMAIL_NOT_REMOVABLE);
            assertThat(ex.getUserId()).isEqualTo(userId);
            assertNothingChanged();
        }

        @Test
        @DisplayName("409 – a verified primary that is also the only email cannot be removed")
        void onlyVerifiedPrimaryCannotBeRemoved() {
            UserEmail only = email("only@example.com", true, true);
            givenEmails(only);

            thrown(EmailCollectionPolicyViolationException.class, HttpStatus.CONFLICT,
                    () -> service.removeEmail(userId, only.getId()));

            assertNothingChanged();
        }

        @Test
        @DisplayName("404 – an email of ANOTHER account behaves as if it did not exist, and is not deleted")
        void foreignEmail() {
            UserEmail foreign = emailOf(otherUser, "foreign@example.com", false, true);
            givenEmails(email("mine@example.com", true, true), email("second@example.com", false, true));
            givenForeignEmail(foreign);

            UserEmailNotFoundException ex = thrown(UserEmailNotFoundException.class,
                    HttpStatus.NOT_FOUND, () -> service.removeEmail(userId, foreign.getId()));

            assertThat(ex.getEmailId()).isEqualTo(foreign.getId());
            assertThat(ex.getUserId()).isEqualTo(userId);
            assertNothingChanged();
        }

        @Test
        @DisplayName("404 – unknown email")
        void unknownEmail() {
            givenEmails(email("mine@example.com", true, true));

            thrown(UserEmailNotFoundException.class, HttpStatus.NOT_FOUND,
                    () -> service.removeEmail(userId, UUID.randomUUID()));

            assertNothingChanged();
        }

        @Test
        @DisplayName("404 – unknown user")
        void unknownUser() {
            when(userRepository.findById(userId)).thenReturn(Optional.empty());

            thrown(UserNotFoundException.class, HttpStatus.NOT_FOUND,
                    () -> service.removeEmail(userId, UUID.randomUUID()));

            assertNothingChanged();
        }

        @Test
        @DisplayName("403 – suspended account: nothing is deleted")
        void suspendedAccount() {
            UserEmail secondary = email("second@example.com", false, true);
            givenEmails(email("primary@example.com", true, true), secondary);
            user.setStatus(UserStatus.SUSPENDED);

            thrown(UserSuspendedException.class, HttpStatus.FORBIDDEN,
                    () -> service.removeEmail(userId, secondary.getId()));

            assertNothingChanged();
        }

        @Test
        @DisplayName("null identifiers are caller errors")
        void nullArguments() {
            UUID emailId = UUID.randomUUID();

            assertThatThrownBy(() -> service.removeEmail(null, emailId))
                    .isInstanceOf(NullArgumentException.class);
            assertThatThrownBy(() -> service.removeEmail(userId, null))
                    .isInstanceOf(NullArgumentException.class);

            assertNothingChanged();
        }
    }

    @Nested
    @DisplayName("resendVerificationEmail")
    class resendVerificationEmail {

        @Test
        @DisplayName("acquires the cooldown, THEN issues a token, THEN publishes the event")
        void resends() {
            UserEmail pending = email("pending@example.com", false, false);
            givenEmails(email("primary@example.com", true, true), pending);

            service.resendVerificationEmail(userId, pending.getId());

            InOrder order = inOrder(rateLimiter, tokens, verificationProducer);
            order.verify(rateLimiter).tryAcquireOrThrow(pending.getId());
            order.verify(tokens).issue(pending.getId(), "pending@example.com");
            order.verify(verificationProducer).publish(refEq(new EmailVerificationRequested(
                    userId, "pending@example.com", "token-for-" + pending.getId())));
        }

        @Test
        @DisplayName("resending never changes the email record")
        void doesNotMutate() {
            UserEmail pending = email("pending@example.com", false, false);
            givenEmails(pending);

            service.resendVerificationEmail(userId, pending.getId());

            assertThat(pending.isVerified()).isFalse();
            assertThat(pending.isPrimary()).isFalse();
            verify(emailRepository, never()).saveAndFlush(any(UserEmail.class));
            verify(emailRepository, never()).delete(any(UserEmail.class));
        }

        @Test
        @DisplayName("an already verified email is a no-op: no cooldown slot, no token, no event")
        void alreadyVerified() {
            UserEmail verified = email("verified@example.com", true, true);
            givenEmails(verified);

            assertThatCode(() -> service.resendVerificationEmail(userId, verified.getId()))
                    .doesNotThrowAnyException();

            verifyNoInteractions(rateLimiter, tokens, verificationProducer);
        }

        @Test
        @DisplayName("429 – throttled: the previous token is NOT rotated and nothing is published")
        void throttled() {
            UserEmail pending = email("pending@example.com", false, false);
            givenEmails(pending);
            doThrow(VerificationResendTooSoonException.retryAfterSeconds(42))
                    .when(rateLimiter).tryAcquireOrThrow(pending.getId());

            thrown(VerificationResendTooSoonException.class, HttpStatus.TOO_MANY_REQUESTS,
                    () -> service.resendVerificationEmail(userId, pending.getId()));

            verifyNoInteractions(tokens, verificationProducer);
        }

        @Test
        @DisplayName("an infrastructure failure in the cooldown fails loudly: nothing is published")
        void cooldownInfrastructureFailure() {
            UserEmail pending = email("pending@example.com", false, false);
            givenEmails(pending);
            UUID emailId = pending.getId();
            doThrow(new IllegalStateException("store unavailable"))
                    .when(rateLimiter).tryAcquireOrThrow(emailId);

            assertThatThrownBy(() -> service.resendVerificationEmail(userId, emailId))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("store unavailable");

            verifyNoInteractions(tokens, verificationProducer);
        }

        @Test
        @DisplayName("404 – a foreign email must not even consume ITS cooldown")
        void foreignEmail() {
            UserEmail foreign = emailOf(otherUser, "foreign@example.com", false, false);
            givenEmails(email("mine@example.com", true, true));
            givenForeignEmail(foreign);

            thrown(UserEmailNotFoundException.class, HttpStatus.NOT_FOUND,
                    () -> service.resendVerificationEmail(userId, foreign.getId()));

            verifyNoInteractions(rateLimiter, tokens, verificationProducer);
        }

        @Test
        @DisplayName("404 – unknown email (also covers unknown user: same (userId, emailId) lookup)")
        void unknownEmail() {
            UUID unknownEmailId = UUID.randomUUID();

            UserEmailNotFoundException ex = thrown(UserEmailNotFoundException.class, HttpStatus.NOT_FOUND,
                    () -> service.resendVerificationEmail(userId, unknownEmailId));

            assertThat(ex.getEmailId()).isEqualTo(unknownEmailId);
            assertThat(ex.getUserId()).isEqualTo(userId);
            verifyNoInteractions(rateLimiter, tokens, verificationProducer);
        }

        @Test
        @DisplayName("403 – suspended account")
        void suspendedAccount() {
            UserEmail pending = email("pending@example.com", false, false);
            givenEmails(pending);
            user.setStatus(UserStatus.SUSPENDED);

            thrown(UserSuspendedException.class, HttpStatus.FORBIDDEN,
                    () -> service.resendVerificationEmail(userId, pending.getId()));

            verifyNoInteractions(rateLimiter, tokens, verificationProducer);
        }

        @Test
        @DisplayName("null identifiers are caller errors")
        void nullArguments() {
            UUID emailId = UUID.randomUUID();

            assertThatThrownBy(() -> service.resendVerificationEmail(null, emailId))
                    .isInstanceOf(NullArgumentException.class);
            assertThatThrownBy(() -> service.resendVerificationEmail(userId, null))
                    .isInstanceOf(NullArgumentException.class);

            verifyNoInteractions(rateLimiter, tokens, verificationProducer);
        }
    }

    @Nested
    @DisplayName("existsByEmail")
    class ExistsByEmail {

        @Test
        @DisplayName("returns true when the normalized address exists")
        void exists() {
            givenForeignEmail(emailOf(otherUser, "taken@example.com", false, false));

            assertThat(service.existsByEmail("  TAKEN@Example.COM ")).isTrue();
            verify(emailRepository).existsByEmail("taken@example.com");
        }

        @Test
        @DisplayName("returns false when the address is not registered")
        void doesNotExist() {
            when(emailRepository.existsByEmail("free@example.com")).thenReturn(false);

            assertThat(service.existsByEmail("free@example.com")).isFalse();
        }

        @ParameterizedTest(name = "[{0}] is not a valid address")
        @ValueSource(strings = {"", "   ", "not-an-email", "a@"})
        @DisplayName("rejects blank or malformed address without querying the repository")
        void invalidAddress(String address) {
            assertThatThrownBy(() -> service.existsByEmail(address))
                    .isInstanceOf(IllegalArgumentException.class);

            verify(emailRepository, never()).existsByEmail(anyString());
        }
    }

    @Nested
    @DisplayName("addVerifiedPrimaryEmail")
    class AddVerifiedPrimaryEmail {

        @Test
        @DisplayName("persists a verified primary email without issuing tokens or Kafka events")
        void addsVerifiedPrimary() {
            Instant before = Instant.now();

            UserEmailResponse response = service.addVerifiedPrimaryEmail(userId, "  Google@Example.COM ");

            Instant after = Instant.now();

            ArgumentCaptor<UserEmail> captor = ArgumentCaptor.forClass(UserEmail.class);
            verify(emailRepository).saveAndFlush(captor.capture());
            UserEmail saved = captor.getValue();
            assertThat(saved.getEmail()).isEqualTo("google@example.com");
            assertThat(saved.getUser()).isSameAs(user);
            assertThat(saved.isPrimary()).isTrue();
            assertThat(saved.isVerified()).isTrue();
            assertThat(saved.getVerifiedAt()).isBetween(before, after);

            assertThat(response.email()).isEqualTo("google@example.com");
            assertThat(response.isPrimary()).isTrue();
            assertThat(response.isVerified()).isTrue();
            assertThat(response.verifiedAt()).isBetween(before, after);

            verifyNoInteractions(tokens, verificationProducer, accountVerificationService);
        }

        @Test
        @DisplayName("404 – unknown user")
        void unknownUser() {
            when(userRepository.findById(userId)).thenReturn(Optional.empty());

            thrown(UserNotFoundException.class, HttpStatus.NOT_FOUND,
                    () -> service.addVerifiedPrimaryEmail(userId, "google@example.com"));

            assertNothingChanged();
        }

        @Test
        @DisplayName("403 – suspended account")
        void suspendedAccount() {
            user.setStatus(UserStatus.SUSPENDED);

            thrown(UserSuspendedException.class, HttpStatus.FORBIDDEN,
                    () -> service.addVerifiedPrimaryEmail(userId, "google@example.com"));

            assertNothingChanged();
        }

        @Test
        @DisplayName("409 – email already registered")
        void alreadyRegistered() {
            givenForeignEmail(emailOf(otherUser, "taken@example.com", true, true));

            thrown(UserEmailAlreadyRegisteredException.class, HttpStatus.CONFLICT,
                    () -> service.addVerifiedPrimaryEmail(userId, "taken@example.com"));

            assertNothingChanged();
        }

        @Test
        @DisplayName("409 – max emails per user reached")
        void maxEmailsReached() {
            givenEmails(existingEmails(3));

            thrown(EmailCollectionPolicyViolationException.class, HttpStatus.CONFLICT,
                    () -> service.addVerifiedPrimaryEmail(userId, "google@example.com"));

            assertNothingChanged();
        }

        @Test
        @DisplayName("409 – concurrent insert triggers DataIntegrityViolationException")
        void raceOnUniqueConstraint() {
            when(emailRepository.saveAndFlush(any(UserEmail.class)))
                    .thenThrow(new DataIntegrityViolationException("uk_user_emails_email"));

            thrown(UserEmailAlreadyRegisteredException.class, HttpStatus.CONFLICT,
                    () -> service.addVerifiedPrimaryEmail(userId, "google@example.com"));

            verifyNoInteractions(tokens, verificationProducer);
        }
    }

    @Nested
    @DisplayName("listEmails")
    class ListEmails {

        @Test
        @DisplayName("returns all emails of the user mapped to responses")
        void returnsAllEmails() {
            UserEmail primary = email("primary@example.com", true, true);
            UserEmail secondary = email("second@example.com", false, false);
            givenEmails(primary, secondary);

            List<UserEmailResponse> result = service.listEmails(userId);

            assertThat(result).hasSize(2);
            assertThat(result).extracting(UserEmailResponse::email)
                    .containsExactlyInAnyOrder("primary@example.com", "second@example.com");
            assertThat(result).extracting(UserEmailResponse::id)
                    .containsExactlyInAnyOrder(primary.getId(), secondary.getId());
            verify(userEmailMapper, times(2)).toResponse(any(UserEmail.class));
        }

        @Test
        @DisplayName("returns an empty list when the user has no emails")
        void emptyList() {
            givenEmails();

            List<UserEmailResponse> result = service.listEmails(userId);

            assertThat(result).isEmpty();
            verifyNoInteractions(userEmailMapper);
        }

        @Test
        @DisplayName("404 – unknown user")
        void unknownUser() {
            when(userRepository.findById(userId)).thenReturn(Optional.empty());

            UserNotFoundException ex = thrown(UserNotFoundException.class, HttpStatus.NOT_FOUND,
                    () -> service.listEmails(userId));

            assertThat(ex.getUserId()).isEqualTo(userId);
            verifyNoInteractions(userEmailMapper);
        }

        @Test
        @DisplayName("null userId is a caller error")
        void nullUserId() {
            assertThatThrownBy(() -> service.listEmails(null))
                    .isInstanceOf(NullArgumentException.class);

            verifyNoInteractions(userRepository, userEmailMapper);
        }

        @Test
        @DisplayName("preserves the primary and verification state of each email")
        void preservesState() {
            UserEmail verifiedPrimary = email("primary@example.com", true, true);
            UserEmail pending = email("pending@example.com", false, false);
            givenEmails(verifiedPrimary, pending);

            List<UserEmailResponse> result = service.listEmails(userId);

            UserEmailResponse primaryResponse = result.stream()
                    .filter(r -> r.id().equals(verifiedPrimary.getId()))
                    .findFirst().orElseThrow();
            assertThat(primaryResponse.isPrimary()).isTrue();
            assertThat(primaryResponse.isVerified()).isTrue();
            assertThat(primaryResponse.verifiedAt()).isNotNull();

            UserEmailResponse pendingResponse = result.stream()
                    .filter(r -> r.id().equals(pending.getId()))
                    .findFirst().orElseThrow();
            assertThat(pendingResponse.isPrimary()).isFalse();
            assertThat(pendingResponse.isVerified()).isFalse();
            assertThat(pendingResponse.verifiedAt()).isNull();
        }

        @Test
        @DisplayName("does not write anything and does not touch tokens or the producer")
        void readOnly() {
            givenEmails(email("a@example.com", true, true));

            service.listEmails(userId);

            assertNothingChanged();
        }

        @Test
        @DisplayName("throws UserSuspendedException for a SUSPENDED account")
        void suspendedAccountCannotList() {
            UserEmail primary = email("primary@example.com", true, true);
            givenEmails(primary);
            user.setStatus(UserStatus.SUSPENDED);

            assertThatThrownBy(() -> service.listEmails(userId))
                    .isInstanceOf(UserSuspendedException.class);
        }

        @Test
        @DisplayName("works for a PENDING_VERIFICATION account")
        void pendingAccountCanList() {
            UserEmail pending = email("pending@example.com", false, false);
            givenEmails(pending);
            user.setStatus(UserStatus.PENDING_VERIFICATION);

            List<UserEmailResponse> result = service.listEmails(userId);

            assertThat(result).hasSize(1);
            assertThat(result.getFirst().isVerified()).isFalse();
        }

        @Test
        @DisplayName("does not call findByUserId; it reads the user's email collection")
        void doesNotQueryRepositoryByUserId() {
            givenEmails(email("a@example.com", true, true));

            service.listEmails(userId);

            verify(emailRepository, never()).findByUserId(any());
            verify(emailRepository, never()).countByUserId(any());
            verify(emailRepository, never()).findById(any());
            verify(emailRepository, never()).existsByEmail(anyString());
        }

        @Test
        @DisplayName("the returned list is an unmodifiable projection")
        void returnedListIsUnmodifiable() {
            givenEmails(email("a@example.com", true, true));

            List<UserEmailResponse> result = service.listEmails(userId);

            assertThatThrownBy(result::clear)
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }
}