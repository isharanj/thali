package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.PageResponse;
import com.thali.dto.ReviewRequest;
import com.thali.dto.ReviewResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Review;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.OrderRepository;
import com.thali.repository.RestaurantRepository;
import com.thali.repository.ReviewRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    private static final String EMAIL = "asha@example.com";

    @Mock ReviewRepository reviewRepository;
    @Mock OrderRepository orderRepository;
    @Mock RestaurantRepository restaurantRepository;
    @Mock RestaurantService restaurantService;
    @Mock UserService userService;
    @InjectMocks ReviewService reviewService;

    private final User customer = withId(new User(EMAIL, "h", "Asha Kulkarni", Role.CUSTOMER), 5L);
    private final User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 7L);
    private final Restaurant restaurant = withId(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), 1L);
    private final Order order = withId(new Order(customer, restaurant, "4 FC Road"), 42L);

    private void callerOwnsTheOrderWithStatus(OrderStatus status) {
        order.setStatus(status);
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(42L, 5L)).thenReturn(Optional.of(order));
    }

    @Test
    void savesTheReviewAndUpdatesTheRestaurantsTotalsFirst() {
        callerOwnsTheOrderWithStatus(OrderStatus.DELIVERED);
        when(reviewRepository.save(any(Review.class))).thenAnswer(call -> withId(call.<Review>getArgument(0), 9L));

        ReviewResponse response = reviewService.create(EMAIL, 42L, new ReviewRequest(4, "  Hot and fresh "));

        assertThat(response.id()).isEqualTo(9L);
        assertThat(response.rating()).isEqualTo(4);
        assertThat(response.comment()).isEqualTo("Hot and fresh");
        assertThat(response.customerName()).isEqualTo("Asha K.");
        ArgumentCaptor<Review> saved = ArgumentCaptor.forClass(Review.class);
        InOrder inOrder = inOrder(restaurantRepository, reviewRepository); // this order prevents a deadlock, see ReviewService.create
        inOrder.verify(restaurantRepository).addRating(1L, 4);
        inOrder.verify(reviewRepository).save(saved.capture());
        assertThat(saved.getValue().getOrder()).isSameAs(order);
        assertThat(saved.getValue().getRestaurant()).isSameAs(restaurant);
        assertThat(saved.getValue().getCustomer()).isSameAs(customer);
    }

    @Test
    void aBlankCommentIsStoredAsNothing() {
        callerOwnsTheOrderWithStatus(OrderStatus.DELIVERED);
        when(reviewRepository.save(any(Review.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(reviewService.create(EMAIL, 42L, new ReviewRequest(5, "   ")).comment()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = "DELIVERED", mode = EnumSource.Mode.EXCLUDE)
    void onlyADeliveredOrderCanBeReviewed(OrderStatus status) {
        callerOwnsTheOrderWithStatus(status);

        assertThatThrownBy(() -> reviewService.create(EMAIL, 42L, new ReviewRequest(5, null)))
            .isInstanceOf(BusinessRuleException.class).hasMessageContaining("delivered");
        verifyNothingWasSaved();
    }

    @Test
    void anOrderCanBeReviewedOnlyOnce() {
        callerOwnsTheOrderWithStatus(OrderStatus.DELIVERED);
        when(reviewRepository.existsByOrderId(42L)).thenReturn(true);

        assertThatThrownBy(() -> reviewService.create(EMAIL, 42L, new ReviewRequest(5, null)))
            .isInstanceOf(BusinessRuleException.class).hasMessageContaining("already");
        verifyNothingWasSaved();
    }

    @Test
    void anotherCustomersOrderIsNotFound() {
        when(userService.requireUser(EMAIL)).thenReturn(customer);
        when(orderRepository.findByIdAndCustomerId(77L, 5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reviewService.create(EMAIL, 77L, new ReviewRequest(5, null)))
            .isInstanceOf(ResourceNotFoundException.class);
        verifyNothingWasSaved();
    }

    @Test
    void listsARestaurantsReviewsNewestFirst() {
        Review review = withId(new Review(order, customer, restaurant, 5, "Great"), 3L);
        when(reviewRepository.findByRestaurantId(eq(1L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(review)));

        PageResponse<ReviewResponse> result = reviewService.listForRestaurant(1L, 0, 10);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(reviewRepository).findByRestaurantId(eq(1L), pageable.capture());
        assertThat(pageable.getValue().getSort().toString()).isEqualTo("createdAt: DESC,id: DESC");
        assertThat(result.content()).extracting(ReviewResponse::comment).containsExactly("Great");
    }

    @Test
    void reviewsOfAHiddenRestaurantAreNotFound() {
        when(restaurantService.findPublicRestaurant(9L)).thenThrow(new ResourceNotFoundException("Restaurant not found"));

        assertThatThrownBy(() -> reviewService.listForRestaurant(9L, 0, 10)).isInstanceOf(ResourceNotFoundException.class);
        verify(reviewRepository, never()).findByRestaurantId(any(), any());
    }

    private void verifyNothingWasSaved() {
        verify(restaurantRepository, never()).addRating(any(), anyInt());
        verify(reviewRepository, never()).save(any());
    }
}
