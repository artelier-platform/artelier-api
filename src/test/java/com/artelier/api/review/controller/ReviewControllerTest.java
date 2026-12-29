package com.artelier.api.review.controller;

import com.artelier.api.auth.service.SessionCacheService;

import com.artelier.api.config.TestAuth;
import com.artelier.api.config.WithSecurity;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.exception.OrderItemNotFoundException;
import com.artelier.api.review.dto.request.ReviewRequest;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.exception.OrderItemNotReviewableException;
import com.artelier.api.review.exception.ReviewAlreadyExistsException;
import com.artelier.api.review.exception.ReviewNotFoundException;
import com.artelier.api.review.service.ReviewService;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.exception.UserSuspendedException;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * TDD contract for {@link ReviewController} with the real security chain
 * ({@link WithSecurity}) and the real {@code GlobalExceptionHandler}.
 *
 * <p>Pinned here: HTTP codes and {@code AppResponse} shape, input validation (400),
 * mapping of every service failure, and above all that the user id handed to the service
 * always comes from the authenticated principal, never from the body, and is the caller's
 * own id even for an ADMIN.</p>
 */
@WebMvcTest(ReviewController.class)
@WithSecurity
@DisplayName("ReviewController")
class ReviewControllerTest {

    @MockitoBean
    private SessionCacheService sessionCacheService;

    private static final String BASE = "/reviews";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReviewService reviewService;

    private final UUID buyerId = UUID.randomUUID();
    private final UUID adminId = UUID.randomUUID();
    private final UUID orderItemId = UUID.randomUUID();
    private final UUID reviewId = UUID.randomUUID();

    private final RequestPostProcessor asBuyer = TestAuth.authenticatedAs(
            TestAuth.user(buyerId, "buyer", Role.BUYER, UserStatus.ACTIVE));
    private final RequestPostProcessor asAdmin = TestAuth.authenticatedAs(
            TestAuth.user(adminId, "admin", Role.ADMIN, UserStatus.ACTIVE));

    // ---------------------------------------------------------------- helpers

    private ReviewResponse response(int rating, String comment) {
        return new ReviewResponse(reviewId, buyerId, "buyer", UUID.randomUUID(), rating, comment,
                Instant.parse("2026-12-05T18:00:00Z"), Instant.parse("2026-12-05T19:00:00Z"));
    }

    private String body(UUID item, int rating, String comment) {
        return """
                {"orderItemId": "%s", "rating": %d, "comment": "%s"}
                """.formatted(item, rating, comment);
    }

    record InvalidBody(String label, String json, String field) {
        @Override
        public @NonNull String toString() {
            return label;
        }
    }

    record ServiceFailure(String label, ArtelierException exception) {
        @Override
        public @NonNull String toString() {
            return label;
        }
    }

    /** Bodies rejected by bean validation: 400 "Validation failed" naming the offending field. */
    static Stream<InvalidBody> invalidBodies() {
        String item = UUID.randomUUID().toString();
        return Stream.of(
                new InvalidBody("orderItemId missing", "{\"rating\": 5}", "orderItemId"),
                new InvalidBody("orderItemId null", "{\"orderItemId\": null, \"rating\": 5}", "orderItemId"),
                new InvalidBody("rating missing", "{\"orderItemId\": \"" + item + "\"}", "rating"),
                new InvalidBody("rating null", "{\"orderItemId\": \"" + item + "\", \"rating\": null}", "rating"),
                new InvalidBody("rating 0", "{\"orderItemId\": \"" + item + "\", \"rating\": 0}", "rating"),
                new InvalidBody("rating 6", "{\"orderItemId\": \"" + item + "\", \"rating\": 6}", "rating"),
                new InvalidBody("rating negative", "{\"orderItemId\": \"" + item + "\", \"rating\": -1}", "rating"),
                new InvalidBody("comment over 2000 chars",
                        "{\"orderItemId\": \"" + item + "\", \"rating\": 5, \"comment\": \""
                                + "a".repeat(2001) + "\"}", "comment")
        );
    }

    /** Bodies that cannot even be parsed: 400 "Invalid request body". */
    static Stream<String> unreadableBodies() {
        String item = UUID.randomUUID().toString();
        return Stream.of(
                "{\"orderItemId\": \"not-a-uuid\", \"rating\": 5}",
                "{\"orderItemId\": \"" + item + "\", \"rating\": \"five\"}",
                "{ not-json",
                ""
        );
    }

    /** Every failure the service can report, with the status its exception carries. */
    static Stream<ServiceFailure> serviceFailures() {
        UUID id = UUID.randomUUID();
        return Stream.of(
                new ServiceFailure("user not found", UserNotFoundException.of(id)),
                new ServiceFailure("user suspended", UserSuspendedException.of(id)),
                new ServiceFailure("account not active",
                        ArtelierException.forbidden("Only active accounts can review products")),
                new ServiceFailure("order item not found", OrderItemNotFoundException.byId(id)),
                new ServiceFailure("order item not shipped",
                        OrderItemNotReviewableException.forStatus(id, OrderStatus.PAID)),
                new ServiceFailure("already reviewed", ReviewAlreadyExistsException.forOrderItem(id)),
                new ServiceFailure("review not found", ReviewNotFoundException.byId(id)),
                new ServiceFailure("review of another user",
                        ArtelierException.forbidden("Access denied to this review"))
        );
    }

    // ------------------------------------------------------------------- POST

    @Nested
    @DisplayName("POST /reviews")
    class Create {

        @Test
        @DisplayName("201 – creates the review and maps the response")
        void created() throws Exception {
            when(reviewService.add(eq(buyerId), any(ReviewRequest.class))).thenReturn(response(5, "Excellent"));

            mockMvc.perform(post(BASE)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 5, "Excellent")))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Review created successfully"))
                    .andExpect(jsonPath("$.data.id").value(reviewId.toString()))
                    .andExpect(jsonPath("$.data.userId").value(buyerId.toString()))
                    .andExpect(jsonPath("$.data.username").value("buyer"))
                    .andExpect(jsonPath("$.data.rating").value(5))
                    .andExpect(jsonPath("$.data.comment").value("Excellent"))
                    .andExpect(jsonPath("$.data.createdAt").value("2026-12-05T18:00:00Z"))
                    .andExpect(jsonPath("$.data.updatedAt").value("2026-12-05T19:00:00Z"));
        }

        @Test
        @DisplayName("hands the principal's id and the request to the service")
        void passesPrincipalIdAndRequest() throws Exception {
            when(reviewService.add(any(), any())).thenReturn(response(4, "ok"));

            mockMvc.perform(post(BASE)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 4, "ok")))
                    .andExpect(status().isCreated());

            ArgumentCaptor<ReviewRequest> captor = ArgumentCaptor.forClass(ReviewRequest.class);
            verify(reviewService).add(eq(buyerId), captor.capture());
            assertThat(captor.getValue()).isEqualTo(new ReviewRequest(orderItemId, 4, "ok"));
        }

        @Test
        @DisplayName("a userId smuggled in the body is ignored: the principal wins")
        void bodyUserIdIgnored() throws Exception {
            UUID victim = UUID.randomUUID();
            when(reviewService.add(any(), any())).thenReturn(response(5, "x"));

            String json = """
                    {"orderItemId": "%s", "rating": 5, "comment": "x", "userId": "%s"}
                    """.formatted(orderItemId, victim);

            mockMvc.perform(post(BASE)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andExpect(status().isCreated());

            verify(reviewService).add(eq(buyerId), any(ReviewRequest.class));
        }

        @Test
        @DisplayName("an ADMIN acts only as themselves, never on behalf of another user")
        void adminActsAsItself() throws Exception {
            when(reviewService.add(any(), any())).thenReturn(response(5, "x"));

            mockMvc.perform(post(BASE)
                            .with(asAdmin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 5, "x")))
                    .andExpect(status().isCreated());

            verify(reviewService).add(eq(adminId), any(ReviewRequest.class));
        }

        @Test
        @DisplayName("201 – comment is optional")
        void commentOptional() throws Exception {
            when(reviewService.add(any(), any())).thenReturn(response(3, null));

            mockMvc.perform(post(BASE)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"orderItemId\": \"" + orderItemId + "\", \"rating\": 3}"))
                    .andExpect(status().isCreated());

            ArgumentCaptor<ReviewRequest> captor = ArgumentCaptor.forClass(ReviewRequest.class);
            verify(reviewService).add(eq(buyerId), captor.capture());
            assertThat(captor.getValue().comment()).isNull();
        }

        @Test
        @DisplayName("201 – a comment of exactly 2000 characters is accepted")
        void commentAtLimit() throws Exception {
            when(reviewService.add(any(), any())).thenReturn(response(5, "x"));

            mockMvc.perform(post(BASE)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 5, "a".repeat(2000))))
                    .andExpect(status().isCreated());
        }

        @ParameterizedTest(name = "400 – {0}")
        @MethodSource("com.artelier.api.review.controller.ReviewControllerTest#invalidBodies")
        @DisplayName("400 – bean validation failures name the offending field")
        void validationFailures(InvalidBody invalid) throws Exception {
            mockMvc.perform(post(BASE)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(invalid.json()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.data[?(@.field == '" + invalid.field() + "')]").isNotEmpty());

            verifyNoInteractions(reviewService);
        }

        @ParameterizedTest(name = "400 – unreadable body #{index}")
        @MethodSource("com.artelier.api.review.controller.ReviewControllerTest#unreadableBodies")
        @DisplayName("400 – unreadable bodies never reach the service")
        void unreadableBodies(String json) throws Exception {
            mockMvc.perform(post(BASE)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("Invalid request body. Please check JSON format."));

            verifyNoInteractions(reviewService);
        }

        @Test
        @DisplayName("415 – non-JSON content type")
        void unsupportedMediaType() throws Exception {
            mockMvc.perform(post(BASE)
                            .with(asBuyer)
                            .contentType(MediaType.TEXT_PLAIN)
                            .content("hello"))
                    .andExpect(status().isUnsupportedMediaType());

            verifyNoInteractions(reviewService);
        }

        @Test
        @DisplayName("401 – anonymous request never reaches the service")
        void anonymousRejected() throws Exception {
            mockMvc.perform(post(BASE)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 5, "x")))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(reviewService);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.artelier.api.review.controller.ReviewControllerTest#serviceFailures")
        @DisplayName("service failures are mapped to their own status and message")
        void serviceFailuresAreMapped(ServiceFailure failure) throws Exception {
            when(reviewService.add(any(), any())).thenThrow(failure.exception());

            mockMvc.perform(post(BASE)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 5, "x")))
                    .andExpect(status().is(failure.exception().getStatus().value()))
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value(failure.exception().getMessage()));
        }
    }

    // -------------------------------------------------------------------- PUT

    @Nested
    @DisplayName("PUT /reviews/{reviewId}")
    class Update {

        @Test
        @DisplayName("200 – updates the review and maps the response")
        void updated() throws Exception {
            when(reviewService.update(eq(buyerId), eq(reviewId), any(ReviewRequest.class)))
                    .thenReturn(response(4, "new comment"));

            mockMvc.perform(put(BASE + "/{id}", reviewId)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 4, "new comment")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Review updated successfully"))
                    .andExpect(jsonPath("$.data.id").value(reviewId.toString()))
                    .andExpect(jsonPath("$.data.rating").value(4))
                    .andExpect(jsonPath("$.data.comment").value("new comment"));
        }

        @Test
        @DisplayName("hands the principal's id, the path id and the request to the service")
        void passesIdsAndRequest() throws Exception {
            when(reviewService.update(any(), any(), any())).thenReturn(response(4, "x"));

            mockMvc.perform(put(BASE + "/{id}", reviewId)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 4, "x")))
                    .andExpect(status().isOk());

            verify(reviewService).update(buyerId, reviewId, new ReviewRequest(orderItemId, 4, "x"));
        }

        @Test
        @DisplayName("an ADMIN acts only as themselves, never on behalf of another user")
        void adminActsAsItself() throws Exception {
            when(reviewService.update(any(), any(), any())).thenReturn(response(4, "x"));

            mockMvc.perform(put(BASE + "/{id}", reviewId)
                            .with(asAdmin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 4, "x")))
                    .andExpect(status().isOk());

            verify(reviewService).update(eq(adminId), eq(reviewId), any(ReviewRequest.class));
        }

        @ParameterizedTest(name = "400 – {0}")
        @MethodSource("com.artelier.api.review.controller.ReviewControllerTest#invalidBodies")
        @DisplayName("400 – bean validation failures name the offending field")
        void validationFailures(InvalidBody invalid) throws Exception {
            mockMvc.perform(put(BASE + "/{id}", reviewId)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(invalid.json()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.data[?(@.field == '" + invalid.field() + "')]").isNotEmpty());

            verifyNoInteractions(reviewService);
        }

        @ParameterizedTest(name = "400 – unreadable body #{index}")
        @MethodSource("com.artelier.api.review.controller.ReviewControllerTest#unreadableBodies")
        @DisplayName("400 – unreadable bodies never reach the service")
        void unreadableBodies(String json) throws Exception {
            mockMvc.perform(put(BASE + "/{id}", reviewId)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid request body. Please check JSON format."));

            verifyNoInteractions(reviewService);
        }

        @Test
        @DisplayName("400 – reviewId that is not a UUID")
        void reviewIdNotAUuid() throws Exception {
            mockMvc.perform(put(BASE + "/{id}", "not-a-uuid")
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 4, "x")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid value for parameter 'reviewId'"));

            verifyNoInteractions(reviewService);
        }

        @Test
        @DisplayName("401 – anonymous request never reaches the service")
        void anonymousRejected() throws Exception {
            mockMvc.perform(put(BASE + "/{id}", reviewId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 4, "x")))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(reviewService);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.artelier.api.review.controller.ReviewControllerTest#serviceFailures")
        @DisplayName("service failures are mapped to their own status and message")
        void serviceFailuresAreMapped(ServiceFailure failure) throws Exception {
            when(reviewService.update(any(), any(), any())).thenThrow(failure.exception());

            mockMvc.perform(put(BASE + "/{id}", reviewId)
                            .with(asBuyer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(orderItemId, 4, "x")))
                    .andExpect(status().is(failure.exception().getStatus().value()))
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value(failure.exception().getMessage()));
        }
    }

    // ----------------------------------------------------------------- DELETE

    @Nested
    @DisplayName("DELETE /reviews/{reviewId}")
    class Remove {

        @Test
        @DisplayName("200 – deletes the review; the response carries no data")
        void deleted() throws Exception {
            mockMvc.perform(delete(BASE + "/{id}", reviewId).with(asBuyer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.message").value("Review deleted successfully"))
                    .andExpect(jsonPath("$.data").doesNotExist());

            verify(reviewService).delete(buyerId, reviewId);
        }

        @Test
        @DisplayName("an ADMIN acts only as themselves, never on behalf of another user")
        void adminActsAsItself() throws Exception {
            mockMvc.perform(delete(BASE + "/{id}", reviewId).with(asAdmin))
                    .andExpect(status().isOk());

            verify(reviewService).delete(adminId, reviewId);
        }

        @Test
        @DisplayName("400 – reviewId that is not a UUID")
        void reviewIdNotAUuid() throws Exception {
            mockMvc.perform(delete(BASE + "/{id}", "not-a-uuid").with(asBuyer))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid value for parameter 'reviewId'"));

            verifyNoInteractions(reviewService);
        }

        @Test
        @DisplayName("401 – anonymous request never reaches the service")
        void anonymousRejected() throws Exception {
            mockMvc.perform(delete(BASE + "/{id}", reviewId))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(reviewService);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.artelier.api.review.controller.ReviewControllerTest#serviceFailures")
        @DisplayName("service failures are mapped to their own status and message")
        void serviceFailuresAreMapped(ServiceFailure failure) throws Exception {
            doThrow(failure.exception()).when(reviewService).delete(any(), any());

            mockMvc.perform(delete(BASE + "/{id}", reviewId).with(asBuyer))
                    .andExpect(status().is(failure.exception().getStatus().value()))
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value(failure.exception().getMessage()));
        }
    }
}