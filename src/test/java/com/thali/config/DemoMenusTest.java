package com.thali.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.thali.config.DemoMenus.Place;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** A typo in a photo name would only show up as a missing picture in the browser, so it is checked here. */
class DemoMenusTest {

    private static final Path IMAGES = Path.of("src/main/resources/static/images");

    @Test
    void everyDemoRestaurantAndDishHasItsPhoto() {
        for (Place place : DemoMenus.PLACES) {
            assertThat(IMAGES.resolve("covers/" + place.cover() + ".jpg")).exists();
            place.menus().stream().flatMap(menu -> menu.dishes().stream())
                .forEach(dish -> assertThat(IMAGES.resolve("food/" + dish.photo() + ".jpg")).as(dish.name()).exists());
        }
    }

    @Test
    void restaurantNamesAreUnique() {
        assertThat(DemoMenus.PLACES).extracting(Place::name).doesNotHaveDuplicates().hasSize(10);
    }

    /** The seeder skips a review whose dish it cannot find, so a misspelled name would go unnoticed. */
    @Test
    void everyDemoReviewIsAboutADishThatRestaurantSells() {
        for (DemoReviews.DemoReview review : DemoReviews.REVIEWS) {
            Place place = DemoMenus.PLACES.stream().filter(p -> p.name().equals(review.restaurant())).findFirst().orElseThrow();
            assertThat(place.menus().stream().flatMap(menu -> menu.dishes().stream()).map(DemoMenus.Dish::name)).contains(review.dish());
            assertThat(review.rating()).isBetween(1, 5);
            assertThat(review.reviewer()).isBetween(0, DemoReviews.REVIEWERS.size() - 1);
        }
    }
}
