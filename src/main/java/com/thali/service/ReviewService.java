package com.thali.service;

import com.thali.dto.PageResponse;
import com.thali.dto.ReviewRequest;
import com.thali.dto.ReviewResponse;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.mapper.ReviewMapper;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Review;
import com.thali.model.User;
import com.thali.repository.OrderRepository;
import com.thali.repository.RestaurantRepository;
import com.thali.repository.ReviewRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reviews hang on an order, not on a restaurant: only someone who really received food can rate it, and only once per order. */
@Service
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final RestaurantService restaurantService;
    private final UserService userService;

    public ReviewService(ReviewRepository reviewRepository, OrderRepository orderRepository, RestaurantRepository restaurantRepository,
                         RestaurantService restaurantService, UserService userService) {
        this.reviewRepository = reviewRepository;
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.restaurantService = restaurantService;
        this.userService = userService;
    }

    /**
     * The totals are updated BEFORE the review is inserted, on purpose. The update locks the restaurant's row, so two customers
     * reviewing the same restaurant at once take turns. In the other order both inserts would first take a shared lock on that row
     * (the foreign key check) and then wait for each other: a deadlock. If the insert fails, the rollback undoes the totals too.
     */
    @Transactional
    public ReviewResponse create(String customerEmail, Long orderId, ReviewRequest request) {
        User customer = userService.requireUser(customerEmail);
        Order order = orderRepository.findByIdAndCustomerId(orderId, customer.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new BusinessRuleException("You can review an order once it has been delivered");
        }
        if (reviewRepository.existsByOrderId(orderId)) {
            throw new BusinessRuleException("You have already reviewed this order");
        }
        Restaurant restaurant = order.getRestaurant();
        restaurantRepository.addRating(restaurant.getId(), request.rating());
        return ReviewMapper.toResponse(reviewRepository.save(
            new Review(order, customer, restaurant, request.rating(), trimToNull(request.comment()))));
    }

    /** Newest first. A restaurant customers may not see has no public reviews either ("not found"). */
    @Transactional(readOnly = true)
    public PageResponse<ReviewResponse> listForRestaurant(Long restaurantId, int page, int size) {
        restaurantService.findPublicRestaurant(restaurantId);
        Sort newestFirst = Sort.by(Sort.Direction.DESC, "createdAt", "id");
        return PageResponse.from(reviewRepository.findByRestaurantId(restaurantId, PageRequest.of(page, size, newestFirst))
            .map(ReviewMapper::toResponse));
    }

    private static String trimToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
