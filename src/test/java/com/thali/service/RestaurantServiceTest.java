package com.thali.service;

import static com.thali.support.TestEntities.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.NearestCityResponse;
import com.thali.dto.PageResponse;
import com.thali.dto.RestaurantLocation;
import com.thali.dto.RestaurantRequest;
import com.thali.dto.RestaurantResponse;
import com.thali.dto.RestaurantSearchCriteria;
import com.thali.dto.RestaurantSort;
import com.thali.exception.BadRequestException;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.ApprovalStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.RestaurantRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
class RestaurantServiceTest {

    @Mock RestaurantRepository restaurantRepository;
    @Mock UserService userService;
    @InjectMocks RestaurantService restaurantService;

    private final User owner = withId(new User("owner@example.com", "h", "Ravi", Role.RESTAURANT_OWNER), 7L);

    private static RestaurantRequest request(String name, Boolean open) {
        return new RestaurantRequest(name, "North Indian", "Indian", "12 MG Road", "Pune", "+91 20 1234 5678",
            new BigDecimal("30.00"), new BigDecimal("150.00"), null, null, open, "/images/food/butter-chicken.jpg");
    }

    private Restaurant restaurant(long id, ApprovalStatus status) {
        Restaurant restaurant = withId(new Restaurant(owner, "Spice Hub", "12 MG Road", "Pune"), id);
        restaurant.setApprovalStatus(status);
        return restaurant;
    }

    // ---- owner ----

    @Test
    void createMakesPendingRestaurantOwnedByCaller() {
        when(userService.requireUser("owner@example.com")).thenReturn(owner);
        when(restaurantRepository.save(any(Restaurant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RestaurantResponse response = restaurantService.create("owner@example.com", request("  Spice Hub ", null));

        ArgumentCaptor<Restaurant> saved = ArgumentCaptor.forClass(Restaurant.class);
        verify(restaurantRepository).save(saved.capture());
        assertThat(saved.getValue().getOwner()).isSameAs(owner);
        assertThat(saved.getValue().getName()).isEqualTo("Spice Hub");
        assertThat(saved.getValue().getApprovalStatus()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(saved.getValue().isOpen()).isTrue();
        assertThat(response.approvalStatus()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(response.deliveryFee()).isEqualByComparingTo("30.00");
        assertThat(response.imageUrl()).isEqualTo("/images/food/butter-chicken.jpg");
    }

    @Test
    void listOwnQueriesByCallerId() {
        when(userService.requireUser("owner@example.com")).thenReturn(owner);
        when(restaurantRepository.findByOwnerIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(restaurant(1, ApprovalStatus.APPROVED)));

        assertThat(restaurantService.listOwn("owner@example.com")).hasSize(1);
    }

    @Test
    void updateChangesOwnRestaurant() {
        Restaurant existing = restaurant(1, ApprovalStatus.APPROVED);
        when(userService.requireUser("owner@example.com")).thenReturn(owner);
        when(restaurantRepository.findByIdAndOwnerId(1L, 7L)).thenReturn(Optional.of(existing));

        RestaurantResponse response = restaurantService.update("owner@example.com", 1L, request("New Name", false));

        assertThat(response.name()).isEqualTo("New Name");
        assertThat(response.open()).isFalse();
        assertThat(existing.getApprovalStatus()).isEqualTo(ApprovalStatus.APPROVED); // approval is not owner-editable
    }

    @Test
    void updateOfSomeoneElsesRestaurantIsNotFound() {
        when(userService.requireUser("owner@example.com")).thenReturn(owner);
        when(restaurantRepository.findByIdAndOwnerId(99L, 7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> restaurantService.update("owner@example.com", 99L, request("Hack", null)))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- public ----

    private static final RestaurantSearchCriteria NO_FILTERS = new RestaurantSearchCriteria(null, null, null, null, null, null, null, null);

    @Test
    @SuppressWarnings("unchecked")
    void searchPassesPagingAndWhitelistedSortToTheRepository() {
        Page<Restaurant> page = new PageImpl<>(List.of(restaurant(1, ApprovalStatus.APPROVED)), PageRequest.of(2, 5), 11);
        when(restaurantRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        PageResponse<RestaurantResponse> result = restaurantService.search(NO_FILTERS, RestaurantSort.DELIVERY_FEE, true, 2, 5);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(restaurantRepository).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
        assertThat(pageable.getValue().getSort().toList()).extracting(Sort.Order::getProperty, Sort.Order::getDirection)
            .containsExactly(tuple("deliveryFee", Sort.Direction.DESC), tuple("id", Sort.Direction.ASC));
        assertThat(result.content()).hasSize(1);
        assertThat(result.totalElements()).isEqualTo(11);
        assertThat(result.totalPages()).isEqualTo(3);
        assertThat(result.page()).isEqualTo(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void sortingByRatingPutsTheMoreReviewedRestaurantFirstWhenAveragesAreEqual() {
        when(restaurantRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

        restaurantService.search(NO_FILTERS, RestaurantSort.RATING, true, 0, 10);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(restaurantRepository).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getSort().toString()).isEqualTo("ratingAverage: DESC,ratingCount: DESC,id: ASC");
    }

    @Test
    void searchRejectsMinPriceAboveMaxPrice() {
        RestaurantSearchCriteria backwards = new RestaurantSearchCriteria(null, null, null, null, new BigDecimal("300"), new BigDecimal("100"), null, null);

        assertThatThrownBy(() -> restaurantService.search(backwards, RestaurantSort.NAME, false, 0, 10))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("minPrice");
        verify(restaurantRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    void findPublicRestaurantHidesUnapprovedAndInactive() {
        when(restaurantRepository.findById(1L)).thenReturn(Optional.of(restaurant(1, ApprovalStatus.PENDING)));
        Restaurant switchedOff = restaurant(2, ApprovalStatus.APPROVED);
        switchedOff.setActive(false);
        when(restaurantRepository.findById(2L)).thenReturn(Optional.of(switchedOff));
        when(restaurantRepository.findById(3L)).thenReturn(Optional.of(restaurant(3, ApprovalStatus.APPROVED)));

        assertThatThrownBy(() -> restaurantService.findPublicRestaurant(1L)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> restaurantService.findPublicRestaurant(2L)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(restaurantService.findPublicRestaurant(3L).getId()).isEqualTo(3L);
    }

    // ---- admin ----

    @Test
    void approveMovesPendingToApproved() {
        Restaurant pending = restaurant(1, ApprovalStatus.PENDING);
        when(restaurantRepository.findById(1L)).thenReturn(Optional.of(pending));

        assertThat(restaurantService.approve(1L).approvalStatus()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(pending.getApprovalStatus()).isEqualTo(ApprovalStatus.APPROVED);
    }

    @Test
    void rejectMovesPendingToRejected() {
        when(restaurantRepository.findById(1L)).thenReturn(Optional.of(restaurant(1, ApprovalStatus.PENDING)));

        assertThat(restaurantService.reject(1L).approvalStatus()).isEqualTo(ApprovalStatus.REJECTED);
    }

    // ---- nearest city ----

    private static final RestaurantLocation PUNE = new RestaurantLocation("Pune", new BigDecimal("18.5204"), new BigDecimal("73.8567"));
    private static final RestaurantLocation MUMBAI = new RestaurantLocation("Mumbai", new BigDecimal("19.0760"), new BigDecimal("72.8777"));

    @Test
    void nearestCityIsTheCityOfTheClosestRestaurant() {
        when(restaurantRepository.findPublicLocations()).thenReturn(List.of(PUNE, MUMBAI));

        // Thane, just outside Mumbai
        NearestCityResponse nearest = restaurantService.nearestCity(new BigDecimal("19.22"), new BigDecimal("72.98"));

        assertThat(nearest.city()).isEqualTo("Mumbai");
        assertThat(nearest.distanceKm()).isBetween(15L, 25L);
        assertThat(nearest.nearby()).isTrue();
    }

    @Test
    void nearestCityFarAwayIsReportedAsNotNearby() {
        when(restaurantRepository.findPublicLocations()).thenReturn(List.of(PUNE, MUMBAI));

        // Delhi
        NearestCityResponse nearest = restaurantService.nearestCity(new BigDecimal("28.61"), new BigDecimal("77.21"));

        assertThat(nearest.nearby()).isFalse();
        assertThat(nearest.distanceKm()).isGreaterThan(1000);
    }

    @Test
    void nearestCityIsNotFoundWhenNoRestaurantHasAPosition() {
        when(restaurantRepository.findPublicLocations()).thenReturn(List.of());

        assertThatThrownBy(() -> restaurantService.nearestCity(BigDecimal.ONE, BigDecimal.ONE))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void decidingTwiceIsAConflict() {
        when(restaurantRepository.findById(1L)).thenReturn(Optional.of(restaurant(1, ApprovalStatus.APPROVED)));

        assertThatThrownBy(() -> restaurantService.reject(1L))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("APPROVED");
    }

    @Test
    void approveUnknownRestaurantIsNotFound() {
        when(restaurantRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> restaurantService.approve(5L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listByApprovalStatusReturnsMatching() {
        when(restaurantRepository.findByApprovalStatusOrderByCreatedAtAsc(ApprovalStatus.PENDING))
            .thenReturn(List.of(restaurant(1, ApprovalStatus.PENDING), restaurant(2, ApprovalStatus.PENDING)));

        assertThat(restaurantService.listByApprovalStatus(ApprovalStatus.PENDING)).hasSize(2);
    }
}
