package com.thali.support;

import com.thali.model.Address;
import com.thali.model.Coupon;
import com.thali.model.DeliveryPartnerProfile;
import com.thali.model.DiscountType;
import com.thali.model.ApprovalStatus;
import com.thali.model.MenuCategory;
import com.thali.model.MenuItem;
import com.thali.model.Order;
import com.thali.model.OrderStatus;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.AddressRepository;
import com.thali.repository.CouponRepository;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.repository.DeliveryPartnerProfileRepository;
import com.thali.repository.MenuCategoryRepository;
import com.thali.repository.MenuItemRepository;
import com.thali.repository.OrderRepository;
import com.thali.repository.OrderStatusHistoryRepository;
import com.thali.repository.PaymentRepository;
import com.thali.repository.RestaurantRepository;
import com.thali.repository.UserRepository;
import com.thali.security.JwtService;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Base for controller integration tests. Subclasses add @AutoConfigureMockMvc and @Transactional
 * (each test rolls back its data). Users are created straight in the database and get a real signed JWT,
 * so tests of other features don't depend on the register/login endpoints.
 */
public abstract class AbstractApiIT extends AbstractIntegrationTest {

    @Autowired protected MockMvc mockMvc;
    @Autowired protected UserRepository userRepository;
    @Autowired protected RestaurantRepository restaurantRepository;
    @Autowired protected MenuCategoryRepository menuCategoryRepository;
    @Autowired protected MenuItemRepository menuItemRepository;
    @Autowired protected AddressRepository addressRepository;
    @Autowired protected FakePaymentGateway gateway;
    @Autowired protected PaymentRepository paymentRepository;
    @Autowired protected CouponRepository couponRepository;
    @Autowired protected DeliveryAssignmentRepository deliveryAssignmentRepository;
    @Autowired protected DeliveryPartnerProfileRepository partnerProfileRepository;
    @Autowired protected OrderRepository orderRepository;
    @Autowired protected OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Autowired protected PasswordEncoder passwordEncoder;
    @Autowired protected JwtService jwtService;

    @BeforeEach
    void resetFakeGateway() {
        gateway.reset();
    }

    protected User createUser(String email, Role role) {
        return userRepository.save(new User(email, passwordEncoder.encode("Secret123!"), "Test " + role, role));
    }

    protected Restaurant createRestaurant(User owner, String name, String city, ApprovalStatus status) {
        Restaurant restaurant = new Restaurant(owner, name, "1 Main Street", city);
        restaurant.setApprovalStatus(status);
        return restaurantRepository.save(restaurant);
    }

    /** A coupon that is valid right now (started yesterday, ends in 30 days). Tweak it and save again for other cases. */
    protected Coupon createCoupon(String code, DiscountType type, String value) {
        Coupon coupon = new Coupon(code, type, new BigDecimal(value), LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(30));
        return couponRepository.save(coupon);
    }

    /** A delivery partner who is on duty at the given position, ready to be offered deliveries. */
    protected User createOnDutyPartner(String email, String latitude, String longitude) {
        User partner = createUser(email, Role.DELIVERY_PARTNER);
        DeliveryPartnerProfile profile = new DeliveryPartnerProfile(partner);
        profile.update(latitude == null ? null : new BigDecimal(latitude), longitude == null ? null : new BigDecimal(longitude),
            true, LocalDateTime.now());
        partnerProfileRepository.save(profile);
        return partner;
    }

    protected Address createAddress(User customer) {
        Address address = new Address(customer, "Home", "4 FC Road", "Pune", "411004");
        address.setDefaultAddress(true);
        return addressRepository.save(address);
    }

    /** An order straight in the database, in any status. Bypasses the state machine on purpose: it is test setup. */
    protected Order createOrder(User customer, Restaurant restaurant, OrderStatus status) {
        Order order = new Order(customer, restaurant, "4 FC Road, Pune 411004");
        order.setStatus(status);
        order.setSubtotal(new BigDecimal("100.00"));
        order.setTotalAmount(new BigDecimal("100.00"));
        return orderRepository.save(order);
    }

    protected MenuCategory createCategory(Restaurant restaurant, String name) {
        return menuCategoryRepository.save(new MenuCategory(restaurant, name, 0));
    }

    protected MenuItem createItem(MenuCategory category, String name, String price, boolean vegetarian, boolean available) {
        MenuItem item = new MenuItem(category, name, new BigDecimal(price));
        item.setVegetarian(vegetarian);
        item.setAvailable(available);
        return menuItemRepository.save(item);
    }

    /** {@code user == null} sends the request without a token (anonymous). The URL is sent exactly as written, so encode special characters (%20). */
    protected ResultActions doGet(String url, User user) throws Exception {
        return mockMvc.perform(withToken(MockMvcRequestBuilders.get(URI.create(url)), user));
    }

    protected ResultActions doPost(String url, User user, String jsonBody) throws Exception {
        return mockMvc.perform(withToken(MockMvcRequestBuilders.post(url), user)
            .contentType(MediaType.APPLICATION_JSON).content(jsonBody));
    }

    protected ResultActions doPut(String url, User user, String jsonBody) throws Exception {
        return mockMvc.perform(withToken(MockMvcRequestBuilders.put(url), user)
            .contentType(MediaType.APPLICATION_JSON).content(jsonBody));
    }

    protected ResultActions doPatch(String url, User user, String jsonBody) throws Exception {
        return mockMvc.perform(withToken(MockMvcRequestBuilders.patch(url), user)
            .contentType(MediaType.APPLICATION_JSON).content(jsonBody));
    }

    protected ResultActions doDelete(String url, User user) throws Exception {
        return mockMvc.perform(withToken(MockMvcRequestBuilders.delete(url), user));
    }

    private MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request, User user) {
        if (user != null) {
            request.header("Authorization", "Bearer " + jwtService.generateToken(user.getEmail(), user.getRole()));
        }
        return request;
    }
}
