package com.artelier.api.review.service;

import com.artelier.api.catalog.entity.Product;
import com.artelier.api.config.TestAuth;
import com.artelier.api.order.entity.Order;
import com.artelier.api.order.entity.OrderItem;
import com.artelier.api.order.enums.OrderStatus;
import com.artelier.api.order.exception.OrderItemNotFoundException;
import com.artelier.api.order.repository.OrderItemRepository;
import com.artelier.api.review.dto.projection.ReviewSummaryProjection;
import com.artelier.api.review.dto.request.ReviewRequest;
import com.artelier.api.review.dto.response.ReviewResponse;
import com.artelier.api.review.dto.response.ReviewSummaryResponse;
import com.artelier.api.review.entity.Review;
import com.artelier.api.review.exception.OrderItemNotReviewableException;
import com.artelier.api.review.exception.ReviewAlreadyExistsException;
import com.artelier.api.review.exception.ReviewNotFoundException;
import com.artelier.api.review.mapper.ReviewMapper;
import com.artelier.api.review.repository.ReviewRepository;
import com.artelier.api.review.service.impl.ReviewServiceImpl;
import com.artelier.api.shared.exception.ArtelierException;
import com.artelier.api.shared.exception.NullArgumentException;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.enums.Role;
import com.artelier.api.user.enums.UserStatus;
import com.artelier.api.user.exception.UserNotFoundException;
import com.artelier.api.user.exception.UserSuspendedException;
import com.artelier.api.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit contract tests for {@link ReviewServiceImpl} with mocked repositories and mapper.
 *
 * <p>Combines explicit security/edge-case scenarios with parameterized data generators
 * ({@code @MethodSource}, {@code @ValueSource}, {@code @EnumSource}) to verify invariants
 * across multiple ratings, comments, sort properties, and pagination bounds.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ReviewServiceImpl")
class ReviewServiceTest {

    private static final int MAX_PAGE_SIZE = 100;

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
    private ReviewResponse defaultResponse;

    @BeforeEach
    void setUp() {
        reviewService = new ReviewServiceImpl(
                reviewRepository,
                orderItemRepository,
                userRepository,
                reviewMapper
        );

        buyer = TestAuth.user(UUID.randomUUID(), "buyer", Role.BUYER, UserStatus.ACTIVE);
        stranger = TestAuth.user(UUID.randomUUID(), "stranger", Role.BUYER, UserStatus.ACTIVE);
        User admin = TestAuth.user(UUID.randomUUID(), "admin", Role.ADMIN, UserStatus.ACTIVE);

        buyerId = buyer.getId();
        strangerId = stranger.getId();
        adminId = admin.getId();

        product = Product.builder().id(UUID.randomUUID()).name("Handmade Ceramic Mug").build();
        shippedItem = buildOrderItem(buyer, OrderStatus.SHIPPED);
        shippedItemRequest = new ReviewRequest(shippedItem.getId(), 5, "x");
        defaultResponse = new ReviewResponse(
                UUID.randomUUID(), buyerId, "buyer", product.getId(),
                5, "ok", Instant.now(), Instant.now()
        );

        stubHappyPathDefaults(admin);
    }

    // ─── Fixtures & Stubs ─────────────────────────────────────────────────────

    private void stubHappyPathDefaults(User admin) {
        stubUser(buyer);
        stubUser(stranger);
        stubUser(admin);
        stubOrderItem(shippedItem);

        when(reviewRepository.existsByOrderItemId(shippedItem.getId())).thenReturn(false);
        when(reviewMapper.toEntity(any(ReviewRequest.class))).thenAnswer(invocation -> {
            ReviewRequest request = invocation.getArgument(0);
            return Review.builder().rating(request.rating()).comment(request.comment()).build();
        });
        when(reviewRepository.saveAndFlush(any(Review.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(reviewMapper.toResponse(any(Review.class))).thenReturn(defaultResponse);
    }

    private OrderItem buildOrderItem(User owner, OrderStatus status) {
        Order order = Order.builder().id(UUID.randomUUID()).user(owner).status(status).build();
        return OrderItem.builder()
                .id(UUID.randomUUID())
                .order(order)
                .product(product)
                .quantity(1)
                .unitPrice(new BigDecimal("29.99"))
                .build();
    }

    private Review buildReview(User author) {
        return Review.builder()
                .id(UUID.randomUUID())
                .user(author)
                .orderItem(shippedItem)
                .product(product)
                .rating(2)
                .comment("old comment")
                .build();
    }

    private void stubUser(User user) {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    }

    private void stubOrderItem(OrderItem item) {
        when(orderItemRepository.findById(item.getId())).thenReturn(Optional.of(item));
    }

    private void stubReview(Review review) {
        when(reviewRepository.findById(review.getId())).thenReturn(Optional.of(review));
    }

    private static void assertForbidden(Executable action) {
        ArtelierException exception = assertThrows(ArtelierException.class, action);
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }

    // ─── add ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("add(userId, request)")
    class Add {

        static Stream<Arguments> validRatingsAndComments() {
            List<String> comments = List.of("Great", "  ", "A".repeat(250));
            Stream<Arguments> withComments = IntStream.rangeClosed(1, 5)
                    .boxed()
                    .flatMap(rating -> comments.stream().map(comment -> Arguments.of(rating, comment)));
            Stream<Arguments> nullComments = IntStream.rangeClosed(1, 5)
                    .mapToObj(rating -> Arguments.of(rating, null));
            return Stream.concat(withComments, nullComments);
        }

        @ParameterizedTest(name = "rating={0}, comment={1}")
        @MethodSource("validRatingsAndComments")
        @DisplayName("persists valid ratings and comments with server-derived associations")
        void createsReviewForGeneratedInputs(int rating, String comment) {
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), rating, comment);

            ReviewResponse result = reviewService.add(buyerId, request);

            ArgumentCaptor<Review> captor = ArgumentCaptor.forClass(Review.class);
            verify(reviewRepository).saveAndFlush(captor.capture());
            Review saved = captor.getValue();

            assertSame(buyer, saved.getUser());
            assertSame(shippedItem, saved.getOrderItem());
            assertSame(product, saved.getProduct());
            assertEquals(rating, saved.getRating());
            assertEquals(comment, saved.getComment());
            assertSame(defaultResponse, result);
        }

        @Test
        @DisplayName("404 - unknown user: no order item lookup, nothing saved")
        void userNotFound() {
            UUID missingUserId = UUID.randomUUID();
            when(userRepository.findById(missingUserId)).thenReturn(Optional.empty());

            assertThrows(UserNotFoundException.class,
                    () -> reviewService.add(missingUserId, shippedItemRequest));

            verifyNoInteractions(orderItemRepository);
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("403 - SUSPENDED user cannot review even a shipped purchase")
        void suspendedUser() {
            buyer.setStatus(UserStatus.SUSPENDED);

            UserSuspendedException exception = assertThrows(UserSuspendedException.class,
                    () -> reviewService.add(buyerId, shippedItemRequest));

            assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
            verifyNoInteractions(orderItemRepository);
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("403 - PENDING_VERIFICATION user cannot review")
        void pendingVerificationUser() {
            buyer.setStatus(UserStatus.PENDING_VERIFICATION);

            assertForbidden(() -> reviewService.add(buyerId, shippedItemRequest));

            verifyNoInteractions(orderItemRepository);
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("404 - unknown order item: nothing saved")
        void orderItemNotFound() {
            ReviewRequest request = new ReviewRequest(UUID.randomUUID(), 5, "x");
            when(orderItemRepository.findById(request.orderItemId())).thenReturn(Optional.empty());

            assertThrows(OrderItemNotFoundException.class, () -> reviewService.add(buyerId, request));

            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @ParameterizedTest(name = "order {0}")
        @EnumSource(OrderStatus.class)
        @DisplayName("403 - order item of another user is rejected in any order status")
        void foreignOrderItem(OrderStatus status) {
            OrderItem foreignItem = buildOrderItem(stranger, status);
            stubOrderItem(foreignItem);
            ReviewRequest request = new ReviewRequest(foreignItem.getId(), 5, "x");

            assertForbidden(() -> reviewService.add(buyerId, request));

            verify(reviewRepository, never()).existsByOrderItemId(any());
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("403 - an ADMIN cannot review on behalf of the buyer")
        void adminCannotReviewForSomeoneElse() {
            assertForbidden(() -> reviewService.add(adminId, shippedItemRequest));

            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @ParameterizedTest(name = "order {0}")
        @EnumSource(value = OrderStatus.class, names = "SHIPPED", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("409 - only items from SHIPPED orders can be reviewed")
        void onlyShippedOrdersAreReviewable(OrderStatus status) {
            OrderItem item = buildOrderItem(buyer, status);
            stubOrderItem(item);
            ReviewRequest request = new ReviewRequest(item.getId(), 5, "x");

            OrderItemNotReviewableException exception = assertThrows(OrderItemNotReviewableException.class,
                    () -> reviewService.add(buyerId, request));

            assertEquals(HttpStatus.CONFLICT, exception.getStatus());
            assertEquals(status, exception.getCurrentStatus());
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("409 - order item already reviewed: nothing saved")
        void alreadyReviewed() {
            when(reviewRepository.existsByOrderItemId(shippedItem.getId())).thenReturn(true);

            ReviewAlreadyExistsException exception = assertThrows(ReviewAlreadyExistsException.class,
                    () -> reviewService.add(buyerId, shippedItemRequest));

            assertEquals(HttpStatus.CONFLICT, exception.getStatus());
            verify(reviewRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("409 - concurrent duplicate becomes a conflict")
        void uniqueViolationBecomesConflict() {
            DataIntegrityViolationException cause =
                    new DataIntegrityViolationException("uk_reviews_order_item");
            when(reviewRepository.saveAndFlush(any(Review.class))).thenThrow(cause);

            ReviewAlreadyExistsException exception = assertThrows(ReviewAlreadyExistsException.class,
                    () -> reviewService.add(buyerId, shippedItemRequest));

            assertEquals(HttpStatus.CONFLICT, exception.getStatus());
            assertSame(cause, exception.getCause());
        }
    }

    // ─── update ───────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("update(userId, reviewId, request)")
    class Update {

        private Review existingReview;
        private UUID reviewId;

        @BeforeEach
        void givenOwnReview() {
            existingReview = buildReview(buyer);
            reviewId = existingReview.getId();
            stubReview(existingReview);
        }

        private void assertReviewUntouched() {
            assertEquals(2, existingReview.getRating());
            assertEquals("old comment", existingReview.getComment());
        }

        static Stream<Arguments> updatePayloads() {
            return IntStream.rangeClosed(1, 5)
                    .boxed()
                    .flatMap(rating -> Stream.of(
                            Arguments.of(rating, "updated"),
                            Arguments.of(rating, null)
                    ));
        }

        @ParameterizedTest(name = "rating={0}, comment={1}")
        @MethodSource("updatePayloads")
        @DisplayName("active author updates rating and comment across generated payloads")
        void authorUpdates(int rating, String comment) {
            ReviewRequest request = new ReviewRequest(UUID.randomUUID(), rating, comment);

            ReviewResponse result = reviewService.update(buyerId, reviewId, request);

            assertEquals(rating, existingReview.getRating());
            assertEquals(comment, existingReview.getComment());
            assertSame(buyer, existingReview.getUser());
            assertSame(shippedItem, existingReview.getOrderItem());
            assertSame(product, existingReview.getProduct());
            assertSame(defaultResponse, result);
            verifyNoInteractions(orderItemRepository);
        }

        @Test
        @DisplayName("404 - unknown review")
        void reviewNotFound() {
            UUID missingReviewId = UUID.randomUUID();
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 4, "x");
            when(reviewRepository.findById(missingReviewId)).thenReturn(Optional.empty());

            assertThrows(ReviewNotFoundException.class,
                    () -> reviewService.update(buyerId, missingReviewId, request));
        }

        @Test
        @DisplayName("404 - unknown user: review untouched")
        void userNotFound() {
            UUID missingUserId = UUID.randomUUID();
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 4, "x");
            when(userRepository.findById(missingUserId)).thenReturn(Optional.empty());

            assertThrows(UserNotFoundException.class,
                    () -> reviewService.update(missingUserId, reviewId, request));

            assertReviewUntouched();
        }

        @Test
        @DisplayName("403 - another user cannot update")
        void anotherUser() {
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 1, "hijacked");

            assertForbidden(() -> reviewService.update(strangerId, reviewId, request));

            assertReviewUntouched();
        }

        @Test
        @DisplayName("403 - ADMIN cannot update someone else's review")
        void adminCannotUpdate() {
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 1, "moderated");

            assertForbidden(() -> reviewService.update(adminId, reviewId, request));

            assertReviewUntouched();
        }

        @Test
        @DisplayName("403 - SUSPENDED author cannot update")
        void suspendedAuthor() {
            buyer.setStatus(UserStatus.SUSPENDED);
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 4, "x");

            assertThrows(UserSuspendedException.class,
                    () -> reviewService.update(buyerId, reviewId, request));

            assertReviewUntouched();
        }

        @Test
        @DisplayName("403 - PENDING_VERIFICATION author cannot update")
        void pendingAuthor() {
            buyer.setStatus(UserStatus.PENDING_VERIFICATION);
            ReviewRequest request = new ReviewRequest(shippedItem.getId(), 4, "x");

            assertForbidden(() -> reviewService.update(buyerId, reviewId, request));

            assertReviewUntouched();
        }
    }

    // ─── delete ───────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("delete(userId, reviewId)")
    class Delete {

        private Review existingReview;
        private UUID reviewId;

        @BeforeEach
        void givenOwnReview() {
            existingReview = buildReview(buyer);
            reviewId = existingReview.getId();
            stubReview(existingReview);
        }

        @Test
        @DisplayName("active author deletes their review")
        void authorDeletes() {
            reviewService.delete(buyerId, reviewId);

            verify(reviewRepository).delete(existingReview);
        }

        @Test
        @DisplayName("404 - unknown review")
        void reviewNotFound() {
            UUID missingReviewId = UUID.randomUUID();
            when(reviewRepository.findById(missingReviewId)).thenReturn(Optional.empty());

            assertThrows(ReviewNotFoundException.class,
                    () -> reviewService.delete(buyerId, missingReviewId));

            verify(reviewRepository, never()).delete(any(Review.class));
        }

        @Test
        @DisplayName("404 - unknown user: nothing deleted")
        void userNotFound() {
            UUID missingUserId = UUID.randomUUID();
            when(userRepository.findById(missingUserId)).thenReturn(Optional.empty());

            assertThrows(UserNotFoundException.class,
                    () -> reviewService.delete(missingUserId, reviewId));

            verify(reviewRepository, never()).delete(any(Review.class));
        }

        @Test
        @DisplayName("403 - another user cannot delete")
        void anotherUser() {
            assertForbidden(() -> reviewService.delete(strangerId, reviewId));

            verify(reviewRepository, never()).delete(any(Review.class));
            verify(reviewRepository, never()).deleteById(any());
        }

        @Test
        @DisplayName("403 - ADMIN cannot delete someone else's review")
        void adminCannotDelete() {
            assertForbidden(() -> reviewService.delete(adminId, reviewId));

            verify(reviewRepository, never()).delete(any(Review.class));
            verify(reviewRepository, never()).deleteById(any());
        }

        @Test
        @DisplayName("403 - SUSPENDED author cannot delete")
        void suspendedAuthor() {
            buyer.setStatus(UserStatus.SUSPENDED);

            UserSuspendedException exception = assertThrows(UserSuspendedException.class,
                    () -> reviewService.delete(buyerId, reviewId));

            assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
            verify(reviewRepository, never()).delete(any(Review.class));
        }

        @Test
        @DisplayName("403 - PENDING_VERIFICATION author cannot delete")
        void pendingAuthor() {
            buyer.setStatus(UserStatus.PENDING_VERIFICATION);

            assertForbidden(() -> reviewService.delete(buyerId, reviewId));

            verify(reviewRepository, never()).delete(any(Review.class));
        }
    }

    // ─── getProductReviews ────────────────────────────────────────────────────

    @Nested
    @DisplayName("getProductReviews(productId, pageable)")
    class GetProductReviews {

        private UUID productId;

        @BeforeEach
        void givenProduct() {
            productId = product.getId();
        }

        private Review reviewWithRating(int rating) {
            return Review.builder()
                    .id(UUID.randomUUID())
                    .user(buyer)
                    .orderItem(shippedItem)
                    .product(product)
                    .rating(rating)
                    .comment("r" + rating)
                    .build();
        }

        private ReviewResponse responseFor(Review review) {
            return new ReviewResponse(
                    review.getId(), buyerId, "buyer", productId,
                    review.getRating(), review.getComment(), Instant.now(), Instant.now()
            );
        }

        private Pageable capturePageablePassedToRepository() {
            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(reviewRepository).findByProductId(eq(productId), captor.capture());
            return captor.getValue();
        }

        static IntStream allowedPageSizes() {
            return IntStream.of(1, 3, 10, 50, MAX_PAGE_SIZE);
        }

        static IntStream oversizedPageSizes() {
            return IntStream.of(101, 150, 500, 1000, Integer.MAX_VALUE);
        }

        @ParameterizedTest(name = "size={0}")
        @MethodSource("allowedPageSizes")
        @DisplayName("preserves page sizes within policy bounds")
        void preservesAllowedPageSizes(int size) {
            Pageable incoming = PageRequest.of(0, size);
            when(reviewRepository.findByProductId(eq(productId), any(Pageable.class)))
                    .thenReturn(Page.empty(incoming));

            reviewService.getProductReviews(productId, incoming);

            assertThat(capturePageablePassedToRepository().getPageSize()).isEqualTo(size);
        }

        @ParameterizedTest(name = "requestedSize={0}")
        @MethodSource("oversizedPageSizes")
        @DisplayName("clamps oversized page sizes to 100")
        void clampsOversizedPageSizes(int requestedSize) {
            Pageable incoming = PageRequest.of(0, requestedSize);
            when(reviewRepository.findByProductId(eq(productId), any(Pageable.class)))
                    .thenReturn(Page.empty(PageRequest.of(0, MAX_PAGE_SIZE)));

            reviewService.getProductReviews(productId, incoming);

            assertThat(capturePageablePassedToRepository().getPageSize()).isEqualTo(MAX_PAGE_SIZE);
        }

        @ParameterizedTest(name = "disallowedProperty={0}")
        @ValueSource(strings = {"comment", "id", "userId", "productId"})
        @DisplayName("replaces disallowed sort properties with createdAt DESC")
        void disallowedSortFallsBackToDefault(String property) {
            Pageable incoming = PageRequest.of(0, 10, Sort.by(property));
            when(reviewRepository.findByProductId(eq(productId), any(Pageable.class)))
                    .thenReturn(Page.empty(incoming));

            reviewService.getProductReviews(productId, incoming);

            assertThat(capturePageablePassedToRepository().getSort())
                    .isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
        }

        @Test
        @DisplayName("maps each review through the mapper and preserves page metadata")
        void mapsEveryReview() {
            Review first = reviewWithRating(5);
            Review second = reviewWithRating(3);
            Pageable incoming = PageRequest.of(1, 10, Sort.by(Sort.Direction.DESC, "createdAt"));
            Page<Review> repoPage = new PageImpl<>(List.of(first, second), incoming, 42);

            when(reviewRepository.findByProductId(eq(productId), any(Pageable.class)))
                    .thenReturn(repoPage);
            when(reviewMapper.toResponse(first)).thenReturn(responseFor(first));
            when(reviewMapper.toResponse(second)).thenReturn(responseFor(second));

            Page<ReviewResponse> result = reviewService.getProductReviews(productId, incoming);

            assertThat(result.getContent()).hasSize(2);
            assertThat(result.getTotalElements()).isEqualTo(42);
            assertThat(result.getTotalPages()).isEqualTo(5);
            verify(reviewMapper).toResponse(first);
            verify(reviewMapper).toResponse(second);
        }

        @Test
        @DisplayName("400 - null productId fails before touching the repository")
        void nullProductId() {
            Pageable incoming = PageRequest.of(0, 10);

            NullArgumentException exception = assertThrows(NullArgumentException.class,
                    () -> reviewService.getProductReviews(null, incoming));

            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
            assertEquals("productId", exception.getArgumentName());
            verifyNoInteractions(reviewRepository);
        }

        @Test
        @DisplayName("400 - null pageable fails before touching the repository")
        void nullPageable() {
            NullArgumentException exception = assertThrows(NullArgumentException.class,
                    () -> reviewService.getProductReviews(productId, null));

            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
            assertEquals("pageable", exception.getArgumentName());
            verifyNoInteractions(reviewRepository);
        }

        @Test
        @DisplayName("propagates repository failures untouched")
        void repositoryFailurePropagates() {
            Pageable incoming = PageRequest.of(0, 10);
            RuntimeException boom = new RuntimeException("db down");
            when(reviewRepository.findByProductId(eq(productId), any(Pageable.class))).thenThrow(boom);

            RuntimeException thrown = assertThrows(RuntimeException.class,
                    () -> reviewService.getProductReviews(productId, incoming));

            assertSame(boom, thrown);
            verify(reviewMapper, never()).toResponse(any(Review.class));
        }
    }

    // ─── getProductSummary ───────────────────────────────────────────────────

    @Nested
    @DisplayName("getProductSummary(productId)")
    class GetProductSummary {

        private UUID productId;

        @BeforeEach
        void givenProduct() {
            productId = product.getId();
        }

        static Stream<Arguments> summaryProjections() {
            return Stream.of(
                    Arguments.of(null, 0L),
                    Arguments.of(5.0, 1L),
                    Arguments.of(4.5, 12L),
                    Arguments.of(3.25, 8L)
            );
        }

        @ParameterizedTest(name = "avg={0}, count={1}")
        @MethodSource("summaryProjections")
        @DisplayName("maps repository projections to summary response")
        void mapsProjectionToSummaryResponse(Double averageRating, long reviewCount) {
            ReviewSummaryProjection projection = mock(ReviewSummaryProjection.class);
            when(projection.getAverageRating()).thenReturn(averageRating);
            when(projection.getTotalReviews()).thenReturn(reviewCount);
            when(reviewRepository.getProductSummary(productId)).thenReturn(projection);

            ReviewSummaryResponse expected = new ReviewSummaryResponse(
                    averageRating != null ? averageRating : 0.0,
                    reviewCount
            );
            when(reviewMapper.toSummaryResponse(projection)).thenReturn(expected);

            ReviewSummaryResponse result = reviewService.getProductSummary(productId);

            assertEquals(expected, result);
            assertEquals(expected.averageRating(), result.averageRating());
            assertEquals(expected.reviewCount(), result.reviewCount());
            verify(reviewMapper).toSummaryResponse(projection);
        }

        @Test
        @DisplayName("400 - null productId fails before touching the repository")
        void nullProductId() {
            NullArgumentException exception = assertThrows(NullArgumentException.class,
                    () -> reviewService.getProductSummary(null));

            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
            assertEquals("productId", exception.getArgumentName());
            verifyNoInteractions(reviewRepository);
        }

        @Test
        @DisplayName("is repeatable across identical calls")
        void repeatedCallsAreConsistent() {
            ReviewSummaryProjection projection = mock(ReviewSummaryProjection.class);
            when(projection.getAverageRating()).thenReturn(4.0);
            when(projection.getTotalReviews()).thenReturn(2L);
            when(reviewRepository.getProductSummary(productId)).thenReturn(projection);

            ReviewSummaryResponse expected = new ReviewSummaryResponse(4.0, 2L);
            when(reviewMapper.toSummaryResponse(projection)).thenReturn(expected);

            ReviewSummaryResponse first = reviewService.getProductSummary(productId);
            ReviewSummaryResponse second = reviewService.getProductSummary(productId);

            assertThat(first).isEqualTo(expected).isEqualTo(second);
            verify(reviewRepository, times(2)).getProductSummary(productId);
            verify(reviewMapper, times(2)).toSummaryResponse(projection);
        }
    }
}