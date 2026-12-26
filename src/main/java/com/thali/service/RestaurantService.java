package com.thali.service;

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
import com.thali.mapper.RestaurantMapper;
import com.thali.model.ApprovalStatus;
import com.thali.model.Restaurant;
import com.thali.model.User;
import com.thali.pattern.strategy.assignment.GeoDistance;
import com.thali.pattern.strategy.assignment.GeoPoint;
import com.thali.repository.RestaurantRepository;
import com.thali.repository.RestaurantSpecifications;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RestaurantService {

    /** Further away than this, a customer is not in the restaurant's city or its surroundings. */
    static final double NEARBY_KM = 50;

    private final RestaurantRepository restaurantRepository;
    private final UserService userService;

    public RestaurantService(RestaurantRepository restaurantRepository, UserService userService) {
        this.restaurantRepository = restaurantRepository;
        this.userService = userService;
    }

    // ---- restaurant owner ----

    @Transactional
    public RestaurantResponse create(String ownerEmail, RestaurantRequest request) {
        User owner = userService.requireUser(ownerEmail);
        Restaurant restaurant = new Restaurant(owner, request.name().trim(), request.addressLine().trim(), request.city().trim());
        applyDetails(restaurant, request);
        return RestaurantMapper.toResponse(restaurantRepository.save(restaurant)); // starts as PENDING until an admin approves
    }

    @Transactional(readOnly = true)
    public List<RestaurantResponse> listOwn(String ownerEmail) {
        User owner = userService.requireUser(ownerEmail);
        return restaurantRepository.findByOwnerIdOrderByCreatedAtDesc(owner.getId()).stream()
            .map(RestaurantMapper::toResponse)
            .toList();
    }

    @Transactional
    public RestaurantResponse update(String ownerEmail, Long restaurantId, RestaurantRequest request) {
        Restaurant restaurant = findOwnedRestaurant(ownerEmail, restaurantId);
        restaurant.setName(request.name().trim());
        restaurant.setAddressLine(request.addressLine().trim());
        restaurant.setCity(request.city().trim());
        applyDetails(restaurant, request);
        return RestaurantMapper.toResponse(restaurant);
    }

    /**
     * The ownership rule lives here: an owner can only reach restaurants they own. Someone else's restaurant
     * is reported as "not found", so owners can't even discover which ids exist.
     */
    @Transactional(readOnly = true)
    public Restaurant findOwnedRestaurant(String ownerEmail, Long restaurantId) {
        User owner = userService.requireUser(ownerEmail);
        return restaurantRepository.findByIdAndOwnerId(restaurantId, owner.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
    }

    // ---- public ----

    /**
     * Customer search over approved, active restaurants, filtered, sorted and paginated by the database
     * (see {@link RestaurantSpecifications}). {@code page} starts at 0.
     */
    @Transactional(readOnly = true)
    public PageResponse<RestaurantResponse> search(RestaurantSearchCriteria criteria, RestaurantSort sortBy,
                                                   boolean descending, int page, int size) {
        if (criteria.minPrice() != null && criteria.maxPrice() != null && criteria.minPrice().compareTo(criteria.maxPrice()) > 0) {
            throw new BadRequestException("minPrice must not be greater than maxPrice");
        }
        // "id" as a second sort key keeps page boundaries stable when many restaurants share the same name or fee.
        Sort sort = Sort.by(descending ? Sort.Direction.DESC : Sort.Direction.ASC, sortBy.properties()).and(Sort.by("id"));
        Page<Restaurant> result = restaurantRepository.findAll(RestaurantSpecifications.matching(criteria), PageRequest.of(page, size, sort));
        return PageResponse.from(result.map(RestaurantMapper::toResponse));
    }

    /**
     * The city of the restaurant closest to a customer. Our own restaurants are the map here, so the customer's position does
     * not have to be sent to an outside address service, and the answer is always a city the search can find something in.
     */
    @Transactional(readOnly = true)
    public NearestCityResponse nearestCity(BigDecimal latitude, BigDecimal longitude) {
        GeoPoint customer = new GeoPoint(latitude.doubleValue(), longitude.doubleValue());
        return restaurantRepository.findPublicLocations().stream()
            .map(location -> distanceTo(customer, location))
            .min(Comparator.comparingDouble(CityDistance::km))
            .map(nearest -> new NearestCityResponse(nearest.city(), Math.round(nearest.km()), nearest.km() <= NEARBY_KM))
            .orElseThrow(() -> new ResourceNotFoundException("No restaurant has a map position yet"));
    }

    private record CityDistance(String city, double km) {
    }

    private static CityDistance distanceTo(GeoPoint customer, RestaurantLocation location) {
        GeoPoint restaurant = new GeoPoint(location.latitude().doubleValue(), location.longitude().doubleValue());
        return new CityDistance(location.city(), GeoDistance.haversineKm(customer, restaurant));
    }

    /** The details of one restaurant customers may see (pending, rejected and switched-off ones are "not found"). */
    @Transactional(readOnly = true)
    public RestaurantResponse getPublic(Long restaurantId) {
        return RestaurantMapper.toResponse(findPublicRestaurant(restaurantId));
    }

    /** A restaurant customers may see. Pending, rejected and switched-off ones are "not found" to them. */
    @Transactional(readOnly = true)
    public Restaurant findPublicRestaurant(Long restaurantId) {
        return restaurantRepository.findById(restaurantId)
            .filter(restaurant -> restaurant.isActive() && restaurant.getApprovalStatus() == ApprovalStatus.APPROVED)
            .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
    }

    // ---- admin ----

    @Transactional(readOnly = true)
    public List<RestaurantResponse> listByApprovalStatus(ApprovalStatus status) {
        return restaurantRepository.findByApprovalStatusOrderByCreatedAtAsc(status).stream()
            .map(RestaurantMapper::toResponse)
            .toList();
    }

    @Transactional
    public RestaurantResponse approve(Long restaurantId) {
        return decide(restaurantId, ApprovalStatus.APPROVED);
    }

    @Transactional
    public RestaurantResponse reject(Long restaurantId) {
        return decide(restaurantId, ApprovalStatus.REJECTED);
    }

    /** Only a PENDING restaurant can be decided on; deciding twice is a conflict. */
    private RestaurantResponse decide(Long restaurantId, ApprovalStatus decision) {
        Restaurant restaurant = restaurantRepository.findById(restaurantId)
            .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found"));
        if (restaurant.getApprovalStatus() != ApprovalStatus.PENDING) {
            throw new BusinessRuleException("Restaurant was already " + restaurant.getApprovalStatus());
        }
        restaurant.setApprovalStatus(decision);
        return RestaurantMapper.toResponse(restaurant);
    }

    private void applyDetails(Restaurant restaurant, RestaurantRequest request) {
        restaurant.setDescription(request.description());
        restaurant.setCuisine(request.cuisine());
        restaurant.setPhone(request.phone());
        restaurant.setLatitude(request.latitude());
        restaurant.setLongitude(request.longitude());
        restaurant.setDeliveryFee(request.deliveryFee());
        restaurant.setMinOrderAmount(request.minOrderAmount() == null ? BigDecimal.ZERO : request.minOrderAmount());
        restaurant.setImageUrl(request.imageUrl());
        if (request.open() != null) {
            restaurant.setOpen(request.open());
        }
    }
}
