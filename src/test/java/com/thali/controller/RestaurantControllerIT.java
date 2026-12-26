package com.thali.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.ApprovalStatus;
import com.thali.model.MenuCategory;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.support.AbstractApiIT;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs the real search query against MySQL (Testcontainers).
 *
 * Fixture (all approved unless noted):
 *   Alpha Dosa     Pune    South Indian  pure veg: Dosa 80, Idli 60
 *   Beta Grill     Pune    North Indian  Paneer 180 (veg), Chicken 250 (non-veg)
 *   Gamma Bites    Mumbai  Italian       Pasta 300 (veg)
 *   Empty Kitchen  Pune    -             no dishes
 *   Off Menu Veg   Pune    -             one veg dish, switched off (150)
 *   Pending Pizza  Pune    PENDING       veg dish 90 (must never show up)
 */
@AutoConfigureMockMvc
@Transactional
class RestaurantControllerIT extends AbstractApiIT {

    private static final String URL = "/api/restaurants";

    @PersistenceContext EntityManager entityManager;

    private User owner;
    private Restaurant beta;

    @BeforeEach
    void setUp() {
        owner = createUser("owner@example.com", Role.RESTAURANT_OWNER);

        Restaurant alpha = restaurant("Alpha Dosa", "Pune", "South Indian", ApprovalStatus.APPROVED);
        MenuCategory alphaMenu = createCategory(alpha, "Tiffin");
        createItem(alphaMenu, "Dosa", "80.00", true, true);
        createItem(alphaMenu, "Idli", "60.00", true, true);

        beta = restaurant("Beta Grill", "Pune", "North Indian", ApprovalStatus.APPROVED);
        MenuCategory betaMenu = createCategory(beta, "Mains");
        createItem(betaMenu, "Paneer Tikka", "180.00", true, true);
        createItem(betaMenu, "Chicken Tikka", "250.00", false, true);

        Restaurant gamma = restaurant("Gamma Bites", "Mumbai", "Italian", ApprovalStatus.APPROVED);
        createItem(createCategory(gamma, "Pasta"), "Penne", "300.00", true, true);

        restaurant("Empty Kitchen", "Pune", null, ApprovalStatus.APPROVED);

        Restaurant offMenu = restaurant("Off Menu Veg", "Pune", null, ApprovalStatus.APPROVED);
        createItem(createCategory(offMenu, "Specials"), "Switched Off Thali", "150.00", true, false);

        Restaurant pending = restaurant("Pending Pizza", "Pune", "Italian", ApprovalStatus.PENDING);
        createItem(createCategory(pending, "Pizza"), "Margherita", "90.00", true, true);
    }

    private Restaurant restaurant(String name, String city, String cuisine, ApprovalStatus approval) {
        Restaurant restaurant = createRestaurant(owner, name, city, approval);
        restaurant.setCuisine(cuisine);
        return restaurantRepository.save(restaurant);
    }

    // ---- one search box ----

    @Test
    void searchTextMatchesRestaurantNameCuisineOrAnAvailableDish() throws Exception {
        doGet(URL + "?q=alpha", null).andExpect(jsonPath("$.content[*].name", contains("Alpha Dosa")));
        doGet(URL + "?q=indian", null).andExpect(jsonPath("$.content[*].name", contains("Alpha Dosa", "Beta Grill")));
        doGet(URL + "?q=chicken", null).andExpect(jsonPath("$.content[*].name", contains("Beta Grill")));
    }

    @Test
    void searchTextIgnoresSwitchedOffDishesPendingRestaurantsAndWildcards() throws Exception {
        doGet(URL + "?q=thali", null).andExpect(jsonPath("$.content", empty()));
        doGet(URL + "?q=margherita", null).andExpect(jsonPath("$.content", empty()));
        doGet(URL + "?q=%25", null).andExpect(jsonPath("$.content", empty()));
    }

    // ---- nearest city ----

    private void locate(Restaurant restaurant, String latitude, String longitude) {
        restaurant.setLatitude(new BigDecimal(latitude));
        restaurant.setLongitude(new BigDecimal(longitude));
        restaurantRepository.saveAndFlush(restaurant);
    }

    @Test
    void anyoneCanAskForTheNearestCity() throws Exception {
        locate(beta, "18.520400", "73.856700");

        doGet(URL + "/nearest-city?latitude=18.53&longitude=73.87", null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.city").value("Pune"))
            .andExpect(jsonPath("$.nearby").value(true));
        doGet(URL + "/nearest-city?latitude=28.61&longitude=77.21", null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nearby").value(false));
    }

    @Test
    void nearestCityIgnoresRestaurantsCustomersCannotSee() throws Exception {
        locate(beta, "18.520400", "73.856700");
        locate(restaurant("Hidden Pending", "Delhi", null, ApprovalStatus.PENDING), "28.613900", "77.209000");
        Restaurant switchedOff = restaurant("Hidden Off", "Agra", null, ApprovalStatus.APPROVED);
        switchedOff.setActive(false);
        locate(switchedOff, "27.176700", "78.008100");

        doGet(URL + "/nearest-city?latitude=28.61&longitude=77.21", null).andExpect(jsonPath("$.city").value("Pune"));
    }

    @Test
    void nearestCityNeedsAValidPosition() throws Exception {
        doGet(URL + "/nearest-city", null).andExpect(status().isBadRequest());
        doGet(URL + "/nearest-city?latitude=91&longitude=10", null).andExpect(status().isBadRequest());
        doGet(URL + "/nearest-city?latitude=here&longitude=10", null).andExpect(status().isBadRequest());
        doGet(URL + "/nearest-city?latitude=18.53&longitude=73.87", null).andExpect(status().isNotFound()); // nobody has a position
    }

    // ---- browsing ----

    @Test
    void anyoneCanBrowseApprovedRestaurantsSortedByName() throws Exception {
        doGet(URL, null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[*].name",
                contains("Alpha Dosa", "Beta Grill", "Empty Kitchen", "Gamma Bites", "Off Menu Veg")))
            .andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    void pendingRejectedAndSwitchedOffRestaurantsAreHidden() throws Exception {
        Restaurant switchedOff = restaurant("Closed Down", "Pune", null, ApprovalStatus.APPROVED);
        switchedOff.setActive(false);
        restaurantRepository.saveAndFlush(switchedOff);
        restaurant("Rejected Rolls", "Pune", null, ApprovalStatus.REJECTED);

        doGet(URL + "?size=50", null)
            .andExpect(jsonPath("$.content[*].name", org.hamcrest.Matchers.not(hasItem("Pending Pizza"))))
            .andExpect(jsonPath("$.content[*].name", org.hamcrest.Matchers.not(hasItem("Closed Down"))))
            .andExpect(jsonPath("$.content[*].name", org.hamcrest.Matchers.not(hasItem("Rejected Rolls"))))
            .andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    void responseNeverContainsOwnerDetails() throws Exception {
        doGet(URL, null)
            .andExpect(jsonPath("$.content[0].owner").doesNotExist())
            .andExpect(jsonPath("$.content[0].ownerId").doesNotExist());
    }

    // ---- filters ----

    @Test
    void searchByNameIsCaseInsensitiveAndMatchesAnyPart() throws Exception {
        doGet(URL + "?name=gRiL", null)
            .andExpect(jsonPath("$.content", hasSize(1)))
            .andExpect(jsonPath("$.content[0].name").value("Beta Grill"));
        doGet(URL + "?name=mma", null) // middle of "Gamma Bites"
            .andExpect(jsonPath("$.content[*].name", contains("Gamma Bites")));
    }

    @Test
    void percentAndUnderscoreInTheSearchTextAreNotWildcards() throws Exception {
        doGet(URL + "?name=%25", null).andExpect(jsonPath("$.content", empty())); // "%" url-encoded
        doGet(URL + "?name=_", null).andExpect(jsonPath("$.content", empty()));
    }

    @Test
    void searchByCuisineAndCityIgnoresCase() throws Exception {
        doGet(URL + "?cuisine=south%20indian", null)
            .andExpect(jsonPath("$.content[*].name", contains("Alpha Dosa")));
        doGet(URL + "?city=pUnE", null)
            .andExpect(jsonPath("$.content[*].name", contains("Alpha Dosa", "Beta Grill", "Empty Kitchen", "Off Menu Veg")));
        doGet(URL + "?city=Pune&cuisine=North%20Indian", null)
            .andExpect(jsonPath("$.content[*].name", contains("Beta Grill")));
    }

    @Test
    void vegOnlyMeansEveryAvailableDishIsVegetarian() throws Exception {
        // Beta has a non-veg dish; Empty Kitchen has nothing to order; Off Menu Veg's only dish is switched off.
        doGet(URL + "?vegOnly=true", null)
            .andExpect(jsonPath("$.content[*].name", contains("Alpha Dosa", "Gamma Bites")));
    }

    @Test
    void vegOnlyFalseDoesNotFilter() throws Exception {
        doGet(URL + "?vegOnly=false", null).andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    void priceRangeMatchesRestaurantsWithAnAvailableDishInThatRange() throws Exception {
        doGet(URL + "?minPrice=200", null)
            .andExpect(jsonPath("$.content[*].name", contains("Beta Grill", "Gamma Bites")));
        doGet(URL + "?maxPrice=100", null)
            .andExpect(jsonPath("$.content[*].name", contains("Alpha Dosa")));
        // Off Menu Veg's 150 dish is switched off, so only Beta's Paneer (180) counts.
        doGet(URL + "?minPrice=100&maxPrice=200", null)
            .andExpect(jsonPath("$.content[*].name", contains("Beta Grill")));
    }

    @Test
    void filtersCombineWithAnd() throws Exception {
        doGet(URL + "?vegOnly=true&minPrice=200", null)
            .andExpect(jsonPath("$.content[*].name", contains("Gamma Bites")));
        doGet(URL + "?city=Pune&vegOnly=true&maxPrice=100", null)
            .andExpect(jsonPath("$.content[*].name", contains("Alpha Dosa")));
        doGet(URL + "?name=zzz", null).andExpect(jsonPath("$.content", empty()));
    }

    // ---- pagination and sorting ----

    @Test
    void paginationReturnsTheRightSlicesAndTotals() throws Exception {
        doGet(URL + "?size=2&page=0", null)
            .andExpect(jsonPath("$.content[*].name", contains("Alpha Dosa", "Beta Grill")))
            .andExpect(jsonPath("$.page").value(0))
            .andExpect(jsonPath("$.size").value(2))
            .andExpect(jsonPath("$.totalElements").value(5))
            .andExpect(jsonPath("$.totalPages").value(3));
        doGet(URL + "?size=2&page=2", null)
            .andExpect(jsonPath("$.content[*].name", contains("Off Menu Veg")));
        doGet(URL + "?size=2&page=9", null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content", empty()))
            .andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    void totalsRespectFiltersNotJustThePage() throws Exception {
        doGet(URL + "?city=Pune&size=1", null)
            .andExpect(jsonPath("$.content", hasSize(1)))
            .andExpect(jsonPath("$.totalElements").value(4))
            .andExpect(jsonPath("$.totalPages").value(4));
    }

    @Test
    void sortsDescendingByWhitelistedField() throws Exception {
        doGet(URL + "?sortBy=NAME&descending=true", null)
            .andExpect(jsonPath("$.content[0].name").value("Off Menu Veg"))
            .andExpect(jsonPath("$.content[4].name").value("Alpha Dosa"));
    }

    @Test
    void sortsByDeliveryFee() throws Exception {
        beta.setDeliveryFee(new java.math.BigDecimal("99.00"));
        restaurantRepository.saveAndFlush(beta);

        doGet(URL + "?sortBy=DELIVERY_FEE&descending=true", null)
            .andExpect(jsonPath("$.content[0].name").value("Beta Grill"));
    }

    // ---- ratings ----

    @Test
    void sortsAndFiltersByRating() throws Exception {
        Restaurant alpha = restaurantRepository.findAll().stream().filter(r -> r.getName().equals("Alpha Dosa")).findFirst().orElseThrow();
        restaurantRepository.addRating(alpha.getId(), 4);
        restaurantRepository.addRating(alpha.getId(), 3);
        restaurantRepository.addRating(beta.getId(), 5);
        entityManager.clear(); // forget the cached restaurants, so the next request reads the new totals

        doGet(URL + "?sortBy=RATING&descending=true", null)
            .andExpect(jsonPath("$.content", hasSize(5))) // unrated ones are still listed, after the rated ones
            .andExpect(jsonPath("$.content[0].name").value("Beta Grill"))
            .andExpect(jsonPath("$.content[1].name").value("Alpha Dosa"))
            .andExpect(jsonPath("$.content[1].rating").value(3.5))
            .andExpect(jsonPath("$.content[1].ratingCount").value(2))
            .andExpect(jsonPath("$.content[2].rating").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.content[2].ratingCount").value(0));
        doGet(URL + "?minRating=4", null).andExpect(jsonPath("$.content[*].name", contains("Beta Grill")));
        doGet(URL + "?minRating=3.5", null).andExpect(jsonPath("$.content[*].name", contains("Alpha Dosa", "Beta Grill")));
        doGet(URL + "?minRating=6", null).andExpect(status().isBadRequest());
    }

    // ---- validation of the query parameters ----

    @Test
    void badPagingParametersAre400() throws Exception {
        doGet(URL + "?size=0", null)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("size: must be greater than or equal to 1")));
        doGet(URL + "?size=51", null).andExpect(status().isBadRequest());
        doGet(URL + "?page=-1", null).andExpect(status().isBadRequest());
        doGet(URL + "?page=abc", null).andExpect(status().isBadRequest());
    }

    @Test
    void badFilterParametersAre400() throws Exception {
        doGet(URL + "?minPrice=-5", null).andExpect(status().isBadRequest());
        doGet(URL + "?minPrice=300&maxPrice=100", null)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("minPrice must not be greater than maxPrice"));
        doGet(URL + "?sortBy=PASSWORD", null).andExpect(status().isBadRequest());
        doGet(URL + "?name=" + "x".repeat(101), null).andExpect(status().isBadRequest());
    }

    @Test
    void writingToThePublicListIsNotAllowed() throws Exception {
        doPost(URL, owner, "{}").andExpect(status().isMethodNotAllowed());
    }

    // ---- one restaurant ----

    @Test
    void anyoneCanReadOneApprovedRestaurant() throws Exception {
        doGet(URL + "/" + beta.getId(), null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(beta.getId()))
            .andExpect(jsonPath("$.name").value("Beta Grill"))
            .andExpect(jsonPath("$.cuisine").value("North Indian"))
            .andExpect(jsonPath("$.open").value(true))
            .andExpect(jsonPath("$.approvalStatus").value("APPROVED"))
            .andExpect(jsonPath("$.owner").doesNotExist())
            .andExpect(jsonPath("$.ownerId").doesNotExist());
    }

    @Test
    void pendingSwitchedOffAndUnknownRestaurantsAreNotFound() throws Exception {
        Restaurant pending = restaurantRepository.findAll().stream()
            .filter(r -> r.getName().equals("Pending Pizza")).findFirst().orElseThrow();
        Restaurant switchedOff = restaurant("Closed Down", "Pune", null, ApprovalStatus.APPROVED);
        switchedOff.setActive(false);
        restaurantRepository.saveAndFlush(switchedOff);

        doGet(URL + "/" + pending.getId(), null).andExpect(status().isNotFound());
        doGet(URL + "/" + switchedOff.getId(), null).andExpect(status().isNotFound());
        doGet(URL + "/999999", null).andExpect(status().isNotFound());
        doGet(URL + "/abc", null).andExpect(status().isBadRequest());
    }

    // ---- public menu ----

    @Test
    void menuShowsCategoriesWithAvailableItemsOnly() throws Exception {
        Restaurant mixed = restaurant("Mixed Menu", "Pune", null, ApprovalStatus.APPROVED);
        MenuCategory mains = createCategory(mixed, "Mains");
        createCategory(mixed, "Desserts"); // empty category stays listed
        createItem(mains, "On Sale", "100.00", true, true);
        createItem(mains, "Sold Out", "120.00", true, false);

        doGet(URL + "/" + mixed.getId() + "/menu", null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.restaurantName").value("Mixed Menu"))
            .andExpect(jsonPath("$.categories[*].name", containsInAnyOrder("Mains", "Desserts")))
            .andExpect(jsonPath("$.categories[?(@.name=='Mains')].items[*].name", contains("On Sale")))
            .andExpect(jsonPath("$.categories[?(@.name=='Desserts')].items[0]").doesNotExist());
    }

    @Test
    void menuOfPendingOrUnknownRestaurantIs404() throws Exception {
        Restaurant pending = restaurantRepository.findAll().stream()
            .filter(r -> r.getName().equals("Pending Pizza")).findFirst().orElseThrow();

        doGet(URL + "/" + pending.getId() + "/menu", null).andExpect(status().isNotFound());
        doGet(URL + "/999999/menu", null).andExpect(status().isNotFound());
        doGet(URL + "/abc/menu", null).andExpect(status().isBadRequest());
    }
}
