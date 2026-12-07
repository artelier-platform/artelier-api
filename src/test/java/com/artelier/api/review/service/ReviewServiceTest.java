package com.artelier.api.review.service;

import com.artelier.api.catalog.entity.Product;
import com.artelier.api.config.TestAuth;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.entity.OrderItem;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.exception.OrderItemNotFoundException;
import com.artelier.api.order.repository.OrderItemRepository;
import com.artelier.api.review.dto.request.ReviewRequest;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.entity.Review;
import com.artelier.api.review.exception.OrderItemNotReviewableException;
import com.artelier.api.review.exception.ReviewAlreadyExistsException;
import com.artelier.api.review.exception.ReviewNotFoundException;
import com.artelier.api.review.mapper.ReviewMapper;
import com.artelier.api.review.repository.ReviewRepository;
import com.artelier.api.review.service.impl.ReviewServiceImpl;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * TDD contract for {@link ReviewServiceImpl}. Repositories and mapper are mocked.
 *
 * <p>Rules pinned by these tests:</p>
 * <ul>
 *   <li>Only an {@code ACTIVE} user can create, update or delete reviews
 *       ({@code SUSPENDED} → {@link UserSuspendedException}, {@code PENDING_VERIFICATION}
 *       → 403). The status is checked before anything else is looked up.</li>
 *   <li>Only the owner of an order item can review it, and only when its order is
 *       {@code SHIPPED}. Ownership is checked before the status and before the duplicate
 *       check, so nothing about someone else's purchase is leaked.</li>
 *   <li>One review per order item. A concurrent duplicate surfaces as
 *       {@link DataIntegrityViolationException} <em>inside</em> the method, so creation must
 *       use {@code saveAndFlush} (a plain {@code save} defers the INSERT to commit time).</li>
 *   <li>Only the author operates on a review. The service receives no role, so an ADMIN gets
 *       no extra power over other users' reviews.</li>
 *   <li>The product is derived from the order item and never from the client; user,
 *       order item and product never change on update.</li>
 * </ul>
 *
 * <p>Requires {@code boolean existsByOrderItemId(UUID)} in {@link ReviewRepository}.</p>
 *
 * <p>Lenient on purpose: the happy path is stubbed once in {@link #setUp()} and each test
 * overrides only what it cares about, so the tests do not depend on the order in which the
 * implementation performs its (independent) lookups.</p>
 *
 * <p>Style note: every {@code assertThrows} lambda contains a single invocation; arguments
 * are computed beforehand so a failure can only come from the call under test.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ReviewServiceImpl")
@Disabled
class ReviewServiceTest {

    @Mock
    private ReviewRepository reviewRepository;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ReviewMapper reviewMapper;

    private ReviewServiceImpl reviewService;

    private User buyer;
    private User stranger;
    private UUID buyerId;
    private UUID strangerId;
    private UUID adminId;
    private Product product;
    private OrderItem shippedItem;
    private ReviewRequest shippedItemRequest;
    private ReviewResponse response;

    @BeforeEach
    void setUp() {
        reviewService = new ReviewServiceImpl(reviewRepository, orderItemRepository, userRepository, reviewMapper);

        buyer = TestAuth.user(UUID.randomUUID(), "buyer", Role.BUYER, UserStatus.ACTIVE);
        stranger = TestAuth.user(UUID.randomUUID(), "stranger", Role.BUYER, UserStatus.ACTIVE);
        User admin = TestAuth.user(UUID.randomUUID(), "admin", Role.ADMIN, UserStatus.ACTIVE);
        buyerId = buyer.getId();
        strangerId = stranger.getId();
        adminId = admin.getId();

        product = Product.builder().id(UUID.randomUUID()).name("Handmade Ceramic Mug").build();
        shippedItem = orderItem(buyer, OrderStatus.SHIPPED);
        shippedItemRequest = new ReviewRequest(shippedItem.getId(), 5, "x");
        response = new ReviewResponse(UUID.randomUUID(), buyerId, "buyer", product.getId(),
                5, "ok", Instant.now(), Instant.now());

        // Happy path defaults; every test overrides only what it needs.
        givenUser(buyer);
        givenUser(stranger);
        givenUser(admin);
        givenOrderItem(shippedItem);
        when(reviewRepository.existsByOrderItemId(shippedItem.getId())).thenReturn(false);
        when(reviewMapper.toEntity(any(ReviewRequest.class))).thenAnswer(invocation -> {
            ReviewRequest request = invocation.getArgument(0);
            return Review.builder().rating(request.rating()).comment(request.comment()).build();
        });
        when(reviewRepository.saveAndFlush(any(Review.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(reviewMapper.toResponse(any(Review.class))).thenReturn(response);
    }

    // ---------------------------------------------------------------- helpers

    private OrderItem orderItem(User owner, OrderStatus status) {
        Order order = Order.builder().id(UUID.randomUUID()).user(owner).status(status).build();
        return OrderItem.builder()
                .id(UUID.randomUUID())
                .order(order)
                .product(product)
                .quantity(1)
                .unitPrice(new BigDecimal("29.99"))
                .build();
    }

    private Review reviewOf(User author) {
        return Review.builder()
                .id(UUID.randomUUID())
                .user(author)
                .orderItem(shippedItem)
                .product(product)
                .rating(2)
                .comment("old comment")
                .build();
    }

    private void givenUser(User user) {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    }

    private void givenOrderItem(OrderItem item) {
        when(orderItemRepository.findById(item.getId())).thenReturn(Optional.of(item));
    }

    private void givenReview(Review review) {
        when(reviewRepository.findById(review.getId())).thenReturn(Optional.of(review));
    }

    /** Asserts that the action fails with an {@link ArtelierException} carrying HTTP 403. */
    private static void assertForbidden(Executable action) {
        ArtelierException exception = assertThrows(ArtelierException.class, action);
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }

    // -------------------------------------------------------------------- add

    @Nested
    @DisplayName("add(userId, request)")
    class Add {

        @Test
        @DisplayName("creates the review with author, order item and product derived server-side")
        void createsReview() {
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 5, "Excellent");

            ReviewResponse result = reviewService.add(buyerId, request);

            ArgumentCaptor<Review> captor = ArgumentCaptor.forClass(Review.class);
            verify(reviewRepository).saveAndFlush(captor.capture());
            Review saved = captor.getValue();
            assertSame(buyer, saved.getUser());
            assertSame(shippedItem, saved.getOrderItem());
            assertSame(product, saved.getProduct());
            assertEquals(5, saved.getRating());
            assertEquals("Excellent", saved.getComment());
            assertSame(response, result);
            verify(reviewMapper).toResponse(saved);
        }

        @Test
        @DisplayName("a rating without a comment is valid")
        void commentIsOptional() {
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 3, null);

            reviewService.add(buyerId, request);

            ArgumentCaptor<Review> captor = ArgumentCaptor.forClass(Review.class);
            verify(reviewRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getComment()).isNull();
            assertEquals(3, captor.getValue().getRating());
        }

        @Test
        @DisplayName("404 – unknown user: no order item lookup, nothing saved")
        void userNotFound() {
            UUID missing = UUID.randomUUID();
            when(userRepository.findById(missing)).thenReturn(Optional.empty());

            assertThrows(UserNotFoundException.class, () -> reviewService.add(missing, shippedItemRequest));

            verifyNoInteractions(orderItemRepository);
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("403 – SUSPENDED user cannot review even a shipped purchase, and nothing is looked up")
        void suspendedUser() {
            buyer.setStatus(UserStatus.SUSPENDED);

            UserSuspendedException exception = assertThrows(UserSuspendedException.class,
                    () -> reviewService.add(buyerId, shippedItemRequest));

            assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
            verifyNoInteractions(orderItemRepository);
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("403 – PENDING_VERIFICATION user cannot review, and nothing is looked up")
        void pendingVerificationUser() {
            buyer.setStatus(UserStatus.PENDING_VERIFICATION);

            assertForbidden(() -> reviewService.add(buyerId, shippedItemRequest));

            verifyNoInteractions(orderItemRepository);
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("404 – unknown order item: nothing saved")
        void orderItemNotFound() {
            ReviewRequest request = new ReviewRequest(UUID.randomUUID(), 5, "x");
            when(orderItemRepository.findById(request.orderItemId())).thenReturn(Optional.empty());

            assertThrows(OrderItemNotFoundException.class, () -> reviewService.add(buyerId, request));

            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @ParameterizedTest(name = "order {0}")
        @EnumSource(OrderStatus.class)
        @DisplayName("403 – order item of another user is rejected in any order status, without checking duplicates")
        void foreignOrderItem(OrderStatus status) {
            OrderItem foreign = orderItem(stranger, status);
            givenOrderItem(foreign);
            ReviewRequest request = new ReviewRequest(foreign.getId(), 5, "x");

            assertForbidden(() -> reviewService.add(buyerId, request));

            verify(reviewRepository, never()).existsByOrderItemId(any());
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("403 – an ADMIN cannot review on behalf of the buyer who owns the item")
        void adminCannotReviewForSomeoneElse() {
            assertForbidden(() -> reviewService.add(adminId, shippedItemRequest));

            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @ParameterizedTest(name = "order {0}")
        @EnumSource(value = OrderStatus.class, names = "SHIPPED", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("409 – only items from SHIPPED orders can be reviewed")
        void onlyShippedOrdersAreReviewable(OrderStatus status) {
            OrderItem item = orderItem(buyer, status);
            givenOrderItem(item);
            ReviewRequest request = new ReviewRequest(item.getId(), 5, "x");

            OrderItemNotReviewableException exception = assertThrows(OrderItemNotReviewableException.class,
                    () -> reviewService.add(buyerId, request));

            assertEquals(HttpStatus.CONFLICT, exception.getStatus());
            assertEquals(status, exception.getCurrentStatus());
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("409 – order item already reviewed: nothing saved")
        void alreadyReviewed() {
            when(reviewRepository.existsByOrderItemId(shippedItem.getId())).thenReturn(true);

            ReviewAlreadyExistsException exception = assertThrows(ReviewAlreadyExistsException.class,
                    () -> reviewService.add(buyerId, shippedItemRequest));

            assertEquals(HttpStatus.CONFLICT, exception.getStatus());
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("409 – concurrent duplicate rejected by the database becomes a conflict, not a 500")
        void uniqueViolationBecomesConflict() {
            DataIntegrityViolationException cause = new DataIntegrityViolationException("uk_reviews_order_item");
            when(reviewRepository.saveAndFlush(any(Review.class))).thenThrow(cause);

            ReviewAlreadyExistsException exception = assertThrows(ReviewAlreadyExistsException.class,
                    () -> reviewService.add(buyerId, shippedItemRequest));

            assertEquals(HttpStatus.CONFLICT, exception.getStatus());
            assertSame(cause, exception.getCause());
        }
    }

    // ----------------------------------------------------------------- update

    @Nested
    @DisplayName("update(userId, reviewId, request)")
    class Update {

        private Review existing;
        private UUID reviewId;

        @BeforeEach
        void givenOwnReview() {
            existing = reviewOf(buyer);
            reviewId = existing.getId();
            givenReview(existing);
        }

        private void assertUntouched() {
            assertEquals(2, existing.getRating());
            assertEquals("old comment", existing.getComment());
        }

        @Test
        @DisplayName("the active author updates rating and comment")
        void authorUpdates() {
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 4, "new comment");

            ReviewResponse result = reviewService.update(buyerId, reviewId, request);

            assertEquals(4, existing.getRating());
            assertEquals("new comment", existing.getComment());
            assertSame(response, result);
            verify(reviewMapper).toResponse(existing);
        }

        @Test
        @DisplayName("a null comment clears the existing comment")
        void nullCommentClears() {
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 4, null);

            reviewService.update(buyerId, reviewId, request);

            assertThat(existing.getComment()).isNull();
            assertEquals(4, existing.getRating());
        }

        @Test
        @DisplayName("user, order item and product are immutable; the request's orderItemId is ignored")
        void referencesNeverChange() {
            ReviewRequest request = new ReviewRequest(UUID.randomUUID(), 4, "new");

            reviewService.update(buyerId, reviewId, request);

            assertSame(buyer, existing.getUser());
            assertSame(shippedItem, existing.getOrderItem());
            assertSame(product, existing.getProduct());
            verifyNoInteractions(orderItemRepository);
        }

        @Test
        @DisplayName("404 – unknown review")
        void reviewNotFound() {
            UUID missing = UUID.randomUUID();
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 4, "x");
            when(reviewRepository.findById(missing)).thenReturn(Optional.empty());

            assertThrows(ReviewNotFoundException.class, () -> reviewService.update(buyerId, missing, request));
        }

        @Test
        @DisplayName("404 – unknown user: the review is untouched")
        void userNotFound() {
            UUID missing = UUID.randomUUID();
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 4, "x");
            when(userRepository.findById(missing)).thenReturn(Optional.empty());

            assertThrows(UserNotFoundException.class, () -> reviewService.update(missing, reviewId, request));

            assertUntouched();
        }

        @Test
        @DisplayName("403 – another user cannot update the review")
        void anotherUser() {
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 1, "hijacked");

            assertForbidden(() -> reviewService.update(strangerId, reviewId, request));

            assertUntouched();
        }

        @Test
        @DisplayName("403 – an ADMIN cannot update someone else's review")
        void adminCannotUpdate() {
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 1, "moderated");

            assertForbidden(() -> reviewService.update(adminId, reviewId, request));

            assertUntouched();
        }

        @Test
        @DisplayName("403 – a SUSPENDED author cannot update their review")
        void suspendedAuthor() {
            buyer.setStatus(UserStatus.SUSPENDED);
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 4, "x");

            assertThrows(UserSuspendedException.class, () -> reviewService.update(buyerId, reviewId, request));

            assertUntouched();
        }

        @Test
        @DisplayName("403 – a PENDING_VERIFICATION author cannot update their review")
        void pendingAuthor() {
            buyer.setStatus(UserStatus.PENDING_VERIFICATION);
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 4, "x");

            assertForbidden(() -> reviewService.update(buyerId, reviewId, request));

            assertUntouched();
        }
    }

    // ----------------------------------------------------------------- delete

    @Nested
    @DisplayName("delete(userId, reviewId)")
    class Delete {

        private Review existing;
        private UUID reviewId;

        @BeforeEach
        void givenOwnReview() {
            existing = reviewOf(buyer);
            reviewId = existing.getId();
            givenReview(existing);
        }

        @Test
        @DisplayName("the active author deletes their review")
        void authorDeletes() {
            reviewService.delete(buyerId, reviewId);

            verify(reviewRepository).delete(existing);
        }

        @Test
        @DisplayName("404 – unknown review")
        void reviewNotFound() {
            UUID missing = UUID.randomUUID();
            when(reviewRepository.findById(missing)).thenReturn(Optional.empty());

            assertThrows(ReviewNotFoundException.class, () -> reviewService.delete(buyerId, missing));

            verify(reviewRepository, never()).delete(any(Review.class));
        }

        @Test
        @DisplayName("404 – unknown user: nothing deleted")
        void userNotFound() {
            UUID missing = UUID.randomUUID();
            when(userRepository.findById(missing)).thenReturn(Optional.empty());

            assertThrows(UserNotFoundException.class, () -> reviewService.delete(missing, reviewId));

            verify(reviewRepository, never()).delete(any(Review.class));
        }

        @Test
        @DisplayName("403 – another user cannot delete the review")
        void anotherUser() {
            assertForbidden(() -> reviewService.delete(strangerId, reviewId));

            verify(reviewRepository, never()).delete(any(Review.class));
            verify(reviewRepository, never()).deleteById(any());
        }

        @Test
        @DisplayName("403 – an ADMIN cannot delete someone else's review")
        void adminCannotDelete() {
            assertForbidden(() -> reviewService.delete(adminId, reviewId));

            verify(reviewRepository, never()).delete(any(Review.class));
            verify(reviewRepository, never()).deleteById(any());
        }

        @Test
        @DisplayName("403 – a SUSPENDED author cannot delete their review")
        void suspendedAuthor() {
            buyer.setStatus(UserStatus.SUSPENDED);

            UserSuspendedException exception = assertThrows(UserSuspendedException.class,
                    () -> reviewService.delete(buyerId, reviewId));

            assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
            verify(reviewRepository, never()).delete(any(Review.class));
        }

        @Test
        @DisplayName("403 – a PENDING_VERIFICATION author cannot delete their review")
        void pendingAuthor() {
            buyer.setStatus(UserStatus.PENDING_VERIFICATION);

            assertForbidden(() -> reviewService.delete(buyerId, reviewId));

            verify(reviewRepository, never()).delete(any(Review.class));
        }
    }
}