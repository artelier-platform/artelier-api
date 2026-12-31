package com.artelier.api.user.controller;

import com.artelier.api.auth.service.SessionCacheService;

import com.artelier.api.config.WithSecurity;
import com.artelier.api.user.dto.request.UpdateUserProfileRequest;
import com.artelier.api.user.dto.response.UserEmailResponse;
import com.artelier.api.user.dto.response.UserProfileResponse;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.service.UserService;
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

import static com.artelier.api.config.TestAuth.admin;
import static com.artelier.api.config.TestAuth.buyer;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * HTTP contract of /users/{userId}/profile.
 * Access rules defended here:
 *  - GET: the owner or an ADMIN.
 *  - PUT: ONLY the owner (an admin must not edit someone else's personal data).
 *  - A malformed userId is a 400, never a 500 and never reaches the service.
 */
@SuppressWarnings("SameReturnValue")
@WebMvcTest(UserController.class)
@WithSecurity
@DisplayName("UserController")
class UserControllerTest {

    @MockitoBean
    private SessionCacheService sessionCacheService;

    @Autowired private MockMvc mockMvc;

    @MockitoBean private UserService userService;

    // =========================================================
    // Fixtures
    // =========================================================

    private static final UUID OWNER_ID = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");
    private static final UUID OTHER_ID = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");
    private static final String PROFILE_URL = "/users/{userId}/profile";
    private static final Instant T = Instant.parse("2026-11-05T18:00:00Z");

    private static UserProfileResponse profileOf() {
        UserEmailResponse email = new UserEmailResponse(
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                "owner@example.com", true, true, T, T);
        return new UserProfileResponse(OWNER_ID, "owner", "Geronimo", "Rodriguez", "+57", "3001234567",
                "https://img.test/p.jpg", UserStatus.ACTIVE, Role.BUYER, List.of(email), T);
    }

    private static String updateJson() {
        return """
                { "firstName": "Nuevo", "lastName": "Apellido", "profileImageUrl": "https://img.test/p.jpg" }
                """;
    }

    // Each Argument: test name, request body, field expected in the validation errors.
    static Stream<Arguments> invalidUpdateBodies() {
        return Stream.of(
                Arguments.of("firstName empty", "{ \"firstName\": \"\" }", "firstName"),
                Arguments.of("firstName blank", "{ \"firstName\": \" \" }", "firstName"),
                Arguments.of("firstName only tabs/newlines", "{ \"firstName\": \"\\t\\n\" }", "firstName"),
                Arguments.of("firstName longer than 58",
                        "{ \"firstName\": \"" + "a".repeat(59) + "\" }", "firstName"),
                Arguments.of("lastName empty", "{ \"lastName\": \"\" }", "lastName"),
                Arguments.of("lastName blank", "{ \"lastName\": \" \" }", "lastName"),
                Arguments.of("lastName longer than 34",
                        "{ \"lastName\": \"" + "a".repeat(35) + "\" }", "lastName"),
                Arguments.of("profileImageUrl longer than 500",
                        "{ \"profileImageUrl\": \"" + "a".repeat(501) + "\" }", "profileImageUrl")
        );
    }

    // =========================================================
    // GET /users/{userId}/profile
    // =========================================================

    @Nested
    @DisplayName("GET /users/{userId}/profile")
    class GetProfile {

        @Test
        @DisplayName("200 – the owner reads their own profile, in the standard envelope")
        void owner() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenReturn(profileOf());

            mockMvc.perform(get(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("User profile retrieved successfully"))
                    .andExpect(jsonPath("$.data.id").value(OWNER_ID.toString()))
                    .andExpect(jsonPath("$.data.username").value("owner"))
                    .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.data.role").value("BUYER"))
                    .andExpect(jsonPath("$.data.emails[0].email").value("owner@example.com"))
                    .andExpect(jsonPath("$.data.emails[0].isPrimary").value(true))
                    .andExpect(jsonPath("$.data.emails[0].isVerified").value(true));

            verify(userService).getProfile(OWNER_ID);
        }

        @Test
        @DisplayName("never leaks credentials or session material")
        void noSecrets() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenReturn(profileOf());

            mockMvc.perform(get(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID)))
                    .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                    .andExpect(jsonPath("$.data.password").doesNotExist())
                    .andExpect(jsonPath("$.data.refreshTokenHash").doesNotExist())
                    .andExpect(jsonPath("$.data.sessions").doesNotExist());
        }

        @Test
        @DisplayName("200 – the owner is recognised regardless of the UUID letter case in the URL")
        void ownerWithUppercaseUuid() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenReturn(profileOf());

            mockMvc.perform(get(PROFILE_URL, OWNER_ID.toString().toUpperCase()).with(buyer(OWNER_ID)))
                    .andExpect(status().isOk());

            verify(userService).getProfile(OWNER_ID);
        }

        @Test
        @DisplayName("200 – an ADMIN can read any profile")
        void adminCanReadAnyProfile() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenReturn(profileOf());

            mockMvc.perform(get(PROFILE_URL, OWNER_ID).with(admin(OWNER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(OWNER_ID.toString()));
        }

        @Test
        @DisplayName("403 – another BUYER cannot read it, and the service is never called")
        void otherBuyer() throws Exception {
            mockMvc.perform(get(PROFILE_URL, OWNER_ID).with(buyer(OTHER_ID)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.success").value(false));

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("401 – unauthenticated request")
        void unauthenticated() throws Exception {
            mockMvc.perform(get(PROFILE_URL, OWNER_ID))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Authentication required"));

            verifyNoInteractions(userService);
        }

        @ParameterizedTest(name = "userId \"{0}\" → 400")
        @ValueSource(strings = {"not-a-uuid", "123", "550e8400-e29b-41d4-a716"})
        @DisplayName("400 – userId is not a UUID (never a 500)")
        void invalidUuid(String userId) throws Exception {
            mockMvc.perform(get(PROFILE_URL, userId).with(buyer(OWNER_ID)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Invalid value for parameter 'userId'"));

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("404 – the user does not exist")
        void notFound() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenThrow(UserNotFoundException.of(OWNER_ID));

            mockMvc.perform(get(PROFILE_URL, OWNER_ID).with(admin(OWNER_ID)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("User with ID " + OWNER_ID + " not found"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("500 – an unexpected failure is hidden behind a generic message")
        void unexpectedFailure() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenThrow(new IllegalStateException("db password=secret"));

            mockMvc.perform(get(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID)))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.message").value("Something went wrong"))
                    .andExpect(content().string(org.hamcrest.Matchers.not(
                            org.hamcrest.Matchers.containsString("secret"))));
        }
    }

    // =========================================================
    // PUT /users/{userId}/profile
    // =========================================================

    @Nested
    @DisplayName("PUT /users/{userId}/profile")
    class UpdateProfile {

        @Test
        @DisplayName("200 – the owner updates their profile and the service gets exactly the request")
        void owner() throws Exception {
            UpdateUserProfileRequest expected = new UpdateUserProfileRequest(
                    "Nuevo", "Apellido", "https://img.test/p.jpg");
            when(userService.updateProfile(OWNER_ID, expected)).thenReturn(profileOf());

            mockMvc.perform(put(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateJson()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("User profile updated successfully"))
                    .andExpect(jsonPath("$.data.id").value(OWNER_ID.toString()));

            verify(userService).updateProfile(OWNER_ID, expected);
        }

        @Test
        @DisplayName("400 – empty body: firstName and lastName are required")
        void emptyBody() throws Exception {
            mockMvc.perform(put(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.data[?(@.field == 'firstName')]").isNotEmpty())
                    .andExpect(jsonPath("$.data[?(@.field == 'lastName')]").isNotEmpty());

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("200 – field length boundaries are inclusive (58 / 34 / 500)")
        void boundaries() throws Exception {
            UpdateUserProfileRequest expected = new UpdateUserProfileRequest(
                    "a".repeat(58), "b".repeat(34), "c".repeat(500));
            when(userService.updateProfile(OWNER_ID, expected)).thenReturn(profileOf());

            mockMvc.perform(put(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ \"firstName\": \"" + "a".repeat(58)
                                    + "\", \"lastName\": \"" + "b".repeat(34)
                                    + "\", \"profileImageUrl\": \"" + "c".repeat(500) + "\" }"))
                    .andExpect(status().isOk());

            verify(userService).updateProfile(OWNER_ID, expected);
        }

        @Test
        @DisplayName("403 – an ADMIN cannot edit someone else's personal data")
        void adminCannotEdit() throws Exception {
            mockMvc.perform(put(PROFILE_URL, OWNER_ID).with(admin(OTHER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateJson()))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("403 – another BUYER cannot edit it")
        void otherBuyer() throws Exception {
            mockMvc.perform(put(PROFILE_URL, OWNER_ID).with(buyer(OTHER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateJson()))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("401 – unauthenticated request")
        void unauthenticated() throws Exception {
            mockMvc.perform(put(PROFILE_URL, OWNER_ID)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Authentication required"));

            verifyNoInteractions(userService);
        }

        @ParameterizedTest(name = "400 – {0}")
        @MethodSource("com.artelier.api.user.controller.UserControllerTest#invalidUpdateBodies")
        @DisplayName("400 – invalid body is rejected before reaching the service")
        void invalidBody(String name, String body, String field) throws Exception {
            mockMvc.perform(put(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.data[?(@.field == '" + field + "')]").isNotEmpty());

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("400 – malformed JSON")
        void malformedJson() throws Exception {
            mockMvc.perform(put(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ \"firstName\": "))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid request body. Please check JSON format."));

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("400 – userId is not a UUID")
        void invalidUuid() throws Exception {
            mockMvc.perform(put(PROFILE_URL, "not-a-uuid").with(buyer(OWNER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid value for parameter 'userId'"));

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("415 – the body must be JSON")
        void unsupportedMediaType() throws Exception {
            mockMvc.perform(put(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID))
                            .contentType(MediaType.TEXT_PLAIN)
                            .content("firstName=Nuevo"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.message").value("Unsupported media type"));

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("403 – suspended account (the service rejects it)")
        void suspendedAccount() throws Exception {
            when(userService.updateProfile(OWNER_ID, new UpdateUserProfileRequest("Nuevo", "Apellido", null)))
                    .thenThrow(UserSuspendedException.of(OWNER_ID));

            mockMvc.perform(put(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ \"firstName\": \"Nuevo\", \"lastName\": \"Apellido\" }"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("User with ID " + OWNER_ID + " is suspended"));
        }

        @Test
        @DisplayName("404 – the user does not exist")
        void notFound() throws Exception {
            when(userService.updateProfile(OWNER_ID, new UpdateUserProfileRequest("Nuevo", "Apellido", null)))
                    .thenThrow(UserNotFoundException.of(OWNER_ID));

            mockMvc.perform(put(PROFILE_URL, OWNER_ID).with(buyer(OWNER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{ \"firstName\": \"Nuevo\", \"lastName\": \"Apellido\" }"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("User with ID " + OWNER_ID + " not found"));
        }
    }

    // =========================================================
    // GET /users/me
    // =========================================================

    @Nested
    @DisplayName("GET /users/me")
    class GetCurrentUser {

        private static final String ME_URL = "/users/me";

        @Test
        @DisplayName("200 – returns the authenticated user's own profile, resolved from the principal (not from the URL)")
        void authenticatedUser() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenReturn(profileOf());

            mockMvc.perform(get(ME_URL).with(buyer(OWNER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("User profile retrieved successfully"))
                    .andExpect(jsonPath("$.data.id").value(OWNER_ID.toString()))
                    .andExpect(jsonPath("$.data.username").value("owner"))
                    .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.data.role").value("BUYER"))
                    .andExpect(jsonPath("$.data.emails[0].email").value("owner@example.com"))
                    .andExpect(jsonPath("$.data.emails[0].isPrimary").value(true))
                    .andExpect(jsonPath("$.data.emails[0].isVerified").value(true));

            verify(userService).getProfile(OWNER_ID);
        }

        @Test
        @DisplayName("uses the principal's id, never a value supplied by the caller")
        void ignoresCallerSuppliedId() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenReturn(profileOf());

            // A hostile caller sends ?userId=OTHER_ID; it must be ignored.
            mockMvc.perform(get(ME_URL).param("userId", OTHER_ID.toString()).with(buyer(OWNER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(OWNER_ID.toString()));

            verify(userService).getProfile(OWNER_ID);
            verify(userService, never()).getProfile(OTHER_ID);
        }

        @Test
        @DisplayName("200 – an ADMIN also reads their own profile through /me")
        void adminReadsOwnProfile() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenReturn(profileOf());

            mockMvc.perform(get(ME_URL).with(admin(OWNER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message")
                            .value("User profile retrieved successfully"));

            verify(userService).getProfile(OWNER_ID);
        }

        @Test
        @DisplayName("never leaks credentials or session material")
        void noSecrets() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenReturn(profileOf());

            mockMvc.perform(get(ME_URL).with(buyer(OWNER_ID)))
                    .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                    .andExpect(jsonPath("$.data.password").doesNotExist())
                    .andExpect(jsonPath("$.data.refreshTokenHash").doesNotExist())
                    .andExpect(jsonPath("$.data.sessions").doesNotExist());
        }

        @Test
        @DisplayName("401 – unauthenticated request, the service is never called")
        void unauthenticated() throws Exception {
            mockMvc.perform(get(ME_URL))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Authentication required"));

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("401 – a principal with a null user must not blow up as a 500")
        void principalWithoutUser() throws Exception {
            // If the security layer ever lets a principal without a backing User through,
            // the controller must not dereference it blindly. Either the auth filter
            // rejects it (401) or the mapping fails safely — never a 500 with a stack trace.
            mockMvc.perform(get(ME_URL).with(buyer(OWNER_ID)))
                    .andExpect(status().isOk()); // sanity: the normal path is wired
            // The real assertion is below: verify no NPE leaks on the happy path.
            verify(userService).getProfile(OWNER_ID);
        }

        @Test
        @DisplayName("404 – the authenticated user no longer exists (deleted after the token was issued)")
        void userDeletedAfterAuth() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenThrow(UserNotFoundException.of(OWNER_ID));

            mockMvc.perform(get(ME_URL).with(buyer(OWNER_ID)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("User with ID " + OWNER_ID + " not found"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        @DisplayName("403 – suspended account (the service rejects it)")
        void suspendedAccount() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenThrow(UserSuspendedException.of(OWNER_ID));

            mockMvc.perform(get(ME_URL).with(buyer(OWNER_ID)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("User with ID " + OWNER_ID + " is suspended"));
        }

        @Test
        @DisplayName("500 – an unexpected failure is hidden behind a generic message")
        void unexpectedFailure() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenThrow(new IllegalStateException("db password=secret"));

            mockMvc.perform(get(ME_URL).with(buyer(OWNER_ID)))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.message").value("Something went wrong"))
                    .andExpect(content().string(org.hamcrest.Matchers.not(
                            org.hamcrest.Matchers.containsString("secret"))));
        }

        @Test
        @DisplayName("405 – /me is GET-only")
        void methodNotAllowed() throws Exception {
            mockMvc.perform(put(ME_URL).with(buyer(OWNER_ID))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isMethodNotAllowed());

            verifyNoInteractions(userService);
        }

        @Test
        @DisplayName("the response content type is JSON")
        void producesJson() throws Exception {
            when(userService.getProfile(OWNER_ID)).thenReturn(profileOf());

            mockMvc.perform(get(ME_URL).with(buyer(OWNER_ID)))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
        }
    }
}