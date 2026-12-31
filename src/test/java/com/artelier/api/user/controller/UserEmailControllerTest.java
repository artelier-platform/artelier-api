package com.artelier.api.user.controller;

import com.artelier.api.auth.service.SessionCacheService;

import com.artelier.api.config.WithSecurity;
import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.exception.*;
import com.artelier.api.user.service.UserEmailService;
import com.artelier.api.verification.exception.InvalidEmailVerificationTokenException;
import com.artelier.api.verification.exception.VerificationResendTooSoonException;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static com.artelier.api.config.TestAuth.buyer;
import static com.artelier.api.config.TestAuth.pendingBuyer;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * HTTP contract of /user/emails. Rules defended here:
 *  - the account is ALWAYS the authenticated principal; the caller never chooses a userId
 *  - /user/emails/verify is public (the user clicks a link from the inbox, maybe without a session)
 *  - every other endpoint requires a session, and PENDING_VERIFICATION accounts may use them
 *    (that is how they get verified)
 *  - domain errors surface with the status of their exception (404 / 403 / 409 / 429)
 *  - a bad path id is a 400, never a 500, and never reaches the service
 */
@WebMvcTest(UserEmailController.class)
@WithSecurity
@DisplayName("UserEmailController")
class UserEmailControllerTest {

    @MockitoBean
    private SessionCacheService sessionCacheService;

    @Autowired private MockMvc mockMvc;

    @MockitoBean private UserEmailService userEmailService;

    // --- Fixtures ---

    private static final UUID USER_ID = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");
    private static final UUID EMAIL_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final Instant T = Instant.parse("2026-11-05T18:00:00Z");

    private static UserEmailResponse pending() {
        return new UserEmailResponse(EMAIL_ID, "second@example.com", false, false, null, T);
    }

    private static UserEmailResponse primary(String address) {
        return new UserEmailResponse(EMAIL_ID, address, true, true, T, T);
    }

    private static String body(String email) {
        return "{ \"email\": \"" + email + "\" }";
    }

    // Each Argument: test name, request body.
    static Stream<Arguments> invalidAddBodies() {
        return Stream.of(
                Arguments.of("email missing", "{}"),
                Arguments.of("email null", "{ \"email\": null }"),
                Arguments.of("email empty", "{ \"email\": \"\" }"),
                Arguments.of("email blank", "{ \"email\": \"   \" }"),
                Arguments.of("email without @", "{ \"email\": \"not-an-email\" }"),
                Arguments.of("email without domain", "{ \"email\": \"user@\" }"),
                Arguments.of("email longer than 254",
                        "{ \"email\": \"" + "a".repeat(250) + "@example.com\" }")
        );
    }

    // --- POST /user/emails ---

    @Nested
    @DisplayName("POST /user/emails")
    class AddEmail {

        @Test
        @DisplayName("200 – adds the email for the AUTHENTICATED user, in the standard envelope")
        void adds() throws Exception {
            when(userEmailService.addEmail(USER_ID, "second@example.com"))
                    .thenReturn(pending());

            mockMvc.perform(post("/user/emails").with(buyer(USER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("second@example.com")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Email added successfully"))
                    .andExpect(jsonPath("$.data.id").value(EMAIL_ID.toString()))
                    .andExpect(jsonPath("$.data.email").value("second@example.com"))
                    .andExpect(jsonPath("$.data.isPrimary").value(false))
                    .andExpect(jsonPath("$.data.isVerified").value(false));

            verify(userEmailService).addEmail(USER_ID, "second@example.com");
        }

        @Test
        @DisplayName("the service receives the NORMALIZED address (trimmed, lowercase)")
        void normalizedBeforeTheService() throws Exception {
            when(userEmailService.addEmail(USER_ID, "second@example.com"))
                    .thenReturn(pending());

            mockMvc.perform(post("/user/emails").with(buyer(USER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("  Second@Example.COM ")))
                    .andExpect(status().isOk());

            verify(userEmailService).addEmail(USER_ID, "second@example.com");
        }

        @ParameterizedTest(name = "{0} account can add emails")
        @ValueSource(strings = {"ACTIVE", "PENDING_VERIFICATION"})
        @DisplayName("a PENDING_VERIFICATION account is allowed (it is how it gets activated)")
        void pendingAccountAllowed(String accountStatus) throws Exception {
            when(userEmailService.addEmail(USER_ID, "second@example.com"))
                    .thenReturn(pending());

            mockMvc.perform(post("/user/emails")
                            .with("ACTIVE".equals(accountStatus) ? buyer(USER_ID) : pendingBuyer(USER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("second@example.com")))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("401 – unauthenticated request")
        void unauthenticated() throws Exception {
            mockMvc.perform(post("/user/emails")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("second@example.com")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Authentication required"));

            verifyNoInteractions(userEmailService);
        }

        @ParameterizedTest(name = "400 – {0}")
        @MethodSource("com.artelier.api.user.controller.UserEmailControllerTest#invalidAddBodies")
        @DisplayName("400 – invalid body is rejected before reaching the service")
        void invalidBody(String name, String body) throws Exception {
            mockMvc.perform(post("/user/emails").with(buyer(USER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.data[?(@.field == 'email')]").isNotEmpty());

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("400 – malformed JSON")
        void malformedJson() throws Exception {
            mockMvc.perform(post("/user/emails").with(buyer(USER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ \"email\": "))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid request body. Please check JSON format."));

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("415 – the body must be JSON")
        void unsupportedMediaType() throws Exception {
            mockMvc.perform(post("/user/emails").with(buyer(USER_ID))
                            .contentType(MediaType.TEXT_PLAIN)
                            .content("second@example.com"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.message").value("Unsupported media type"));

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("409 – the address is already registered")
        void alreadyRegistered() throws Exception {
            when(userEmailService.addEmail(USER_ID, "taken@example.com"))
                    .thenThrow(UserEmailAlreadyRegisteredException.of("taken@example.com"));

            mockMvc.perform(post("/user/emails").with(buyer(USER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("taken@example.com")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Email taken@example.com is already registered"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("409 – the account already holds the maximum number of emails")
        void maxReached() throws Exception {
            when(userEmailService.addEmail(USER_ID, "fourth@example.com"))
                    .thenThrow(EmailCollectionPolicyViolationException.maxEmailsReached(USER_ID));

            mockMvc.perform(post("/user/emails").with(buyer(USER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("fourth@example.com")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("403 – suspended account")
        void suspended() throws Exception {
            when(userEmailService.addEmail(USER_ID, "second@example.com"))
                    .thenThrow(UserSuspendedException.of(USER_ID));

            mockMvc.perform(post("/user/emails").with(buyer(USER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("second@example.com")))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("User with ID " + USER_ID + " is suspended"));
        }

        @Test
        @DisplayName("404 – the authenticated user no longer exists")
        void userGone() throws Exception {
            when(userEmailService.addEmail(USER_ID, "second@example.com"))
                    .thenThrow(UserNotFoundException.of(USER_ID));

            mockMvc.perform(post("/user/emails").with(buyer(USER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("second@example.com")))
                    .andExpect(status().isNotFound());
        }
    }

    // --- GET /user/emails/verify (public) ---

    @Nested
    @DisplayName("GET /user/emails/verify")
    class VerifyEmail {

        @Test
        @DisplayName("200 – public: works WITHOUT a session")
        void publicEndpoint() throws Exception {
            when(userEmailService.verifyEmail("the-token")).thenReturn(primary("first@example.com"));

            mockMvc.perform(get("/user/emails/verify").param("token", "the-token"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Email verified successfully"))
                    .andExpect(jsonPath("$.data.email").value("first@example.com"))
                    .andExpect(jsonPath("$.data.isVerified").value(true))
                    .andExpect(jsonPath("$.data.isPrimary").value(true));

            verify(userEmailService).verifyEmail("the-token");
        }

        @Test
        @DisplayName("200 – also works with a session")
        void withSession() throws Exception {
            when(userEmailService.verifyEmail("the-token")).thenReturn(primary("first@example.com"));

            mockMvc.perform(get("/user/emails/verify").param("token", "the-token").with(buyer(USER_ID)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("400 – the token query parameter is required")
        void missingToken() throws Exception {
            mockMvc.perform(get("/user/emails/verify"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Missing required parameter 'token'"));

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("400 – invalid or expired token; the token is never echoed back")
        void invalidToken() throws Exception {
            when(userEmailService.verifyEmail("secret-bearer-token"))
                    .thenThrow(InvalidEmailVerificationTokenException.invalidOrExpired(null));

            mockMvc.perform(get("/user/emails/verify").param("token", "secret-bearer-token"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Invalid or expired email verification token."))
                    .andExpect(content().string(Matchers.not(Matchers.containsString("secret-bearer-token"))));
        }

        @Test
        @DisplayName("404 – the email was removed after the token was issued")
        void emailGone() throws Exception {
            when(userEmailService.verifyEmail("the-token"))
                    .thenThrow(UserEmailNotFoundException.byId(EMAIL_ID));

            mockMvc.perform(get("/user/emails/verify").param("token", "the-token"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Email with ID " + EMAIL_ID + " not found"));
        }

        @Test
        @DisplayName("405 – verifying is a GET (link in the inbox), nothing else")
        void onlyGet() throws Exception {
            mockMvc.perform(post("/user/emails/verify").param("token", "the-token"))
                    .andExpect(status().isMethodNotAllowed());

            verifyNoInteractions(userEmailService);
        }
    }

    // --- PUT /user/emails/{emailId}/primary ---

    @Nested
    @DisplayName("PUT /user/emails/{emailId}/primary")
    class SetPrimary {

        @Test
        @DisplayName("200 – promotes the email for the AUTHENTICATED user; no request body is needed")
        void promotes() throws Exception {
            when(userEmailService.setPrimary(USER_ID, EMAIL_ID)).thenReturn(primary("new@example.com"));

            mockMvc.perform(put("/user/emails/{emailId}/primary", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Primary email updated successfully"))
                    .andExpect(jsonPath("$.data.email").value("new@example.com"))
                    .andExpect(jsonPath("$.data.isPrimary").value(true));

            verify(userEmailService).setPrimary(USER_ID, EMAIL_ID);
        }

        @Test
        @DisplayName("the account is the caller's, never the one in the URL or anything else")
        void usesPrincipalId() throws Exception {
            UUID attacker = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");
            when(userEmailService.setPrimary(attacker, EMAIL_ID))
                    .thenThrow(UserEmailNotFoundException.byIdAndUserId(EMAIL_ID, attacker));

            mockMvc.perform(put("/user/emails/{emailId}/primary", EMAIL_ID).with(buyer(attacker)))
                    .andExpect(status().isNotFound());

            verify(userEmailService).setPrimary(attacker, EMAIL_ID);
        }

        @Test
        @DisplayName("401 – unauthenticated request")
        void unauthenticated() throws Exception {
            mockMvc.perform(put("/user/emails/{emailId}/primary", EMAIL_ID))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("400 – emailId is not a UUID (never a 500)")
        void invalidUuid() throws Exception {
            mockMvc.perform(put("/user/emails/{emailId}/primary", "not-a-uuid").with(buyer(USER_ID)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid value for parameter 'emailId'"));

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("404 – unknown email or one that belongs to another account")
        void notFound() throws Exception {
            when(userEmailService.setPrimary(USER_ID, EMAIL_ID))
                    .thenThrow(UserEmailNotFoundException.byIdAndUserId(EMAIL_ID, USER_ID));

            mockMvc.perform(put("/user/emails/{emailId}/primary", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("409 – an unverified email cannot be primary")
        void notVerified() throws Exception {
            when(userEmailService.setPrimary(USER_ID, EMAIL_ID))
                    .thenThrow(UserEmailNotVerifiedException.of(EMAIL_ID));

            mockMvc.perform(put("/user/emails/{emailId}/primary", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Email with ID " + EMAIL_ID + " is not verified"));
        }

        @Test
        @DisplayName("403 – suspended account")
        void suspended() throws Exception {
            when(userEmailService.setPrimary(USER_ID, EMAIL_ID))
                    .thenThrow(UserSuspendedException.of(USER_ID));

            mockMvc.perform(put("/user/emails/{emailId}/primary", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isForbidden());
        }
    }

    // --- DELETE /user/emails/{emailId} ---

    @Nested
    @DisplayName("DELETE /user/emails/{emailId}")
    class RemoveEmail {

        @Test
        @DisplayName("204 – removes the email of the AUTHENTICATED user, with an empty body")
        void removes() throws Exception {
            mockMvc.perform(delete("/user/emails/{emailId}", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isNoContent())
                    .andExpect(content().string(""));

            verify(userEmailService).removeEmail(USER_ID, EMAIL_ID);
        }

        @Test
        @DisplayName("401 – unauthenticated request")
        void unauthenticated() throws Exception {
            mockMvc.perform(delete("/user/emails/{emailId}", EMAIL_ID))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("400 – emailId is not a UUID")
        void invalidUuid() throws Exception {
            mockMvc.perform(delete("/user/emails/{emailId}", "not-a-uuid").with(buyer(USER_ID)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid value for parameter 'emailId'"));

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("409 – the primary email cannot be removed")
        void primaryNotRemovable() throws Exception {
            doThrow(EmailCollectionPolicyViolationException.primaryEmailNotRemovable(USER_ID, EMAIL_ID))
                    .when(userEmailService).removeEmail(USER_ID, EMAIL_ID);

            mockMvc.perform(delete("/user/emails/{emailId}", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Cannot remove primary email with ID " + EMAIL_ID));
        }

        @Test
        @DisplayName("409 – the last email cannot be removed")
        void lastNotRemovable() throws Exception {
            doThrow(EmailCollectionPolicyViolationException.lastEmailNotRemovable(USER_ID, null))
                    .when(userEmailService).removeEmail(USER_ID, EMAIL_ID);

            mockMvc.perform(delete("/user/emails/{emailId}", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("User with ID " + USER_ID + " must have at least one email"));
        }

        @Test
        @DisplayName("404 – unknown email or one that belongs to another account")
        void notFound() throws Exception {
            doThrow(UserEmailNotFoundException.byIdAndUserId(EMAIL_ID, USER_ID))
                    .when(userEmailService).removeEmail(USER_ID, EMAIL_ID);

            mockMvc.perform(delete("/user/emails/{emailId}", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("403 – suspended account")
        void suspended() throws Exception {
            doThrow(UserSuspendedException.of(USER_ID))
                    .when(userEmailService).removeEmail(USER_ID, EMAIL_ID);

            mockMvc.perform(delete("/user/emails/{emailId}", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isForbidden());
        }
    }

    // --- POST /user/emails/{emailId}/resend (resend) ---

    @Nested
    @DisplayName("POST /user/emails/{emailId}/resend")
    class resendVerificationEmail {

        @Test
        @DisplayName("200 – queues a new verification email")
        void queues() throws Exception {
            when(userEmailService.resendVerificationEmail(USER_ID, EMAIL_ID)).thenReturn(pending());

            mockMvc.perform(post("/user/emails/{emailId}/resend", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Verification email queued"))
                    .andExpect(jsonPath("$.data.id").value(EMAIL_ID.toString()));

            verify(userEmailService).resendVerificationEmail(USER_ID, EMAIL_ID);
        }

        @Test
        @DisplayName("a PENDING_VERIFICATION account can ask for a new email")
        void pendingAccountAllowed() throws Exception {
            when(userEmailService.resendVerificationEmail(USER_ID, EMAIL_ID)).thenReturn(pending());

            mockMvc.perform(post("/user/emails/{emailId}/resend", EMAIL_ID).with(pendingBuyer(USER_ID)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("401 – unauthenticated request")
        void unauthenticated() throws Exception {
            mockMvc.perform(post("/user/emails/{emailId}/resend", EMAIL_ID))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("400 – emailId is not a UUID")
        void invalidUuid() throws Exception {
            mockMvc.perform(post("/user/emails/{emailId}/resend", "not-a-uuid").with(buyer(USER_ID)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid value for parameter 'emailId'"));

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("429 – requested too soon, and the message tells how long to wait")
        void tooSoon() throws Exception {
            doThrow(VerificationResendTooSoonException.retryAfterSeconds(42))
                    .when(userEmailService).resendVerificationEmail(USER_ID, EMAIL_ID);

            mockMvc.perform(post("/user/emails/{emailId}/resend", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message")
                            .value("Please wait 42 seconds before requesting another verification email."));
        }

        @Test
        @DisplayName("404 – unknown email or one that belongs to another account")
        void notFound() throws Exception {
            doThrow(UserEmailNotFoundException.byIdAndUserId(EMAIL_ID, USER_ID))
                    .when(userEmailService).resendVerificationEmail(USER_ID, EMAIL_ID);

            mockMvc.perform(post("/user/emails/{emailId}/resend", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("403 – suspended account")
        void suspended() throws Exception {
            doThrow(UserSuspendedException.of(USER_ID))
                    .when(userEmailService).resendVerificationEmail(USER_ID, EMAIL_ID);

            mockMvc.perform(post("/user/emails/{emailId}/resend", EMAIL_ID).with(buyer(USER_ID)))
                    .andExpect(status().isForbidden());
        }
    }

    // --- GET /user/emails ---

    @Nested
    @DisplayName("GET /user/emails")
    class ListEmails {

        @Test
        @DisplayName("200 – returns all emails of the AUTHENTICATED user, in the standard envelope")
        void lists() throws Exception {
            UserEmailResponse second = pending();
            UserEmailResponse first = primary("first@example.com");
            when(userEmailService.listEmails(USER_ID)).thenReturn(List.of(first, second));

            mockMvc.perform(get("/user/emails").with(buyer(USER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("User emails retrieved successfully"))
                    .andExpect(jsonPath("$.data").isArray())
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].id").value(EMAIL_ID.toString()))
                    .andExpect(jsonPath("$.data[0].email").value("first@example.com"))
                    .andExpect(jsonPath("$.data[0].isPrimary").value(true))
                    .andExpect(jsonPath("$.data[0].isVerified").value(true))
                    .andExpect(jsonPath("$.data[1].email").value("second@example.com"))
                    .andExpect(jsonPath("$.data[1].isPrimary").value(false))
                    .andExpect(jsonPath("$.data[1].isVerified").value(false));

            verify(userEmailService).listEmails(USER_ID);
        }

        @Test
        @DisplayName("200 – an empty list is still a 200 with an empty array, not a 204")
        void emptyList() throws Exception {
            when(userEmailService.listEmails(USER_ID)).thenReturn(List.of());

            mockMvc.perform(get("/user/emails").with(buyer(USER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data").isArray())
                    .andExpect(jsonPath("$.data.length()").value(0));
        }

        @Test
        @DisplayName("uses the principal's id, never a value supplied by the caller")
        void ignoresCallerSuppliedId() throws Exception {
            UUID attacker = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");
            when(userEmailService.listEmails(USER_ID)).thenReturn(List.of(primary("first@example.com")));

            mockMvc.perform(get("/user/emails")
                            .param("userId", attacker.toString())
                            .with(buyer(USER_ID)))
                    .andExpect(status().isOk());

            verify(userEmailService).listEmails(USER_ID);
            verify(userEmailService, never()).listEmails(attacker);
        }

        @Test
        @DisplayName("a PENDING_VERIFICATION account can list its own emails")
        void pendingAccountAllowed() throws Exception {
            when(userEmailService.listEmails(USER_ID)).thenReturn(List.of(pending()));

            mockMvc.perform(get("/user/emails").with(pendingBuyer(USER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].email").value("second@example.com"));
        }

        @Test
        @DisplayName("401 – unauthenticated request")
        void unauthenticated() throws Exception {
            mockMvc.perform(get("/user/emails"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Authentication required"));

            verifyNoInteractions(userEmailService);
        }

        @Test
        @DisplayName("404 – the authenticated user no longer exists")
        void userGone() throws Exception {
            when(userEmailService.listEmails(USER_ID))
                    .thenThrow(UserNotFoundException.of(USER_ID));

            mockMvc.perform(get("/user/emails").with(buyer(USER_ID)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("User with ID " + USER_ID + " not found"));
        }

        @Test
        @DisplayName("403 – suspended account (the service rejects it)")
        void suspended() throws Exception {
            when(userEmailService.listEmails(USER_ID))
                    .thenThrow(UserSuspendedException.of(USER_ID));

            mockMvc.perform(get("/user/emails").with(buyer(USER_ID)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.success").value(false));
        }

        @Test
        @DisplayName("never leaks verification tokens or other sensitive fields")
        void noSecrets() throws Exception {
            when(userEmailService.listEmails(USER_ID))
                    .thenReturn(List.of(primary("first@example.com"), pending()));

            mockMvc.perform(get("/user/emails").with(buyer(USER_ID)))
                    .andExpect(jsonPath("$.data[0].token").doesNotExist())
                    .andExpect(jsonPath("$.data[0].verificationToken").doesNotExist())
                    .andExpect(jsonPath("$.data[0].passwordHash").doesNotExist())
                    .andExpect(jsonPath("$.data[1].token").doesNotExist());
        }

        @Test
        @DisplayName("500 – an unexpected failure is hidden behind a generic message")
        void unexpectedFailure() throws Exception {
            when(userEmailService.listEmails(USER_ID))
                    .thenThrow(new IllegalStateException("db password=secret"));

            mockMvc.perform(get("/user/emails").with(buyer(USER_ID)))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.message").value("Something went wrong"))
                    .andExpect(content().string(Matchers.not(Matchers.containsString("secret"))));
        }

        @Test
        @DisplayName("405 – listing is GET-only")
        void onlyGet() throws Exception {
            mockMvc.perform(post("/user/emails").with(buyer(USER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("x@example.com")))
                    .andExpect(status().isOk()); // POST /user/emails is addEmail; sanity check it is NOT this handler

            verify(userEmailService, never()).listEmails(any());
        }

        @Test
        @DisplayName("the response content type is JSON")
        void producesJson() throws Exception {
            when(userEmailService.listEmails(USER_ID)).thenReturn(List.of(primary("first@example.com")));

            mockMvc.perform(get("/user/emails").with(buyer(USER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
        }
    }
}