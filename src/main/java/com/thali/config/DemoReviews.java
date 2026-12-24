package com.thali.config;

import java.util.List;

/**
 * Made-up reviews for the demo restaurants, saved by {@link DemoReviewSeeder}: plain data, like {@link DemoMenus}.
 * Green Bowl has none on purpose, to show what a restaurant without ratings looks like.
 */
final class DemoReviews {

    /** Names of the invented customers; {@code DemoReview.reviewer} is a position in this list. */
    static final List<String> REVIEWERS = List.of(
        "Asha Kulkarni", "Rohan Mehta", "Fatima Shaikh", "Vikram Iyer", "Neha Joshi", "Daniel Fernandes");

    /** One delivered order (two of {@code dish}) and what the customer said about it. {@code comment} may be null: stars only. */
    record DemoReview(String restaurant, int reviewer, String dish, int rating, String comment) {
    }

    static final List<DemoReview> REVIEWS = List.of(
        new DemoReview("Spice Route", 0, "Butter Chicken", 5, "The gravy is silky and not too sweet. Naan arrived hot."),
        new DemoReview("Spice Route", 1, "Dal Makhani", 5, "Tastes like it really did simmer all night."),
        new DemoReview("Spice Route", 2, "Paneer Tikka", 4, "Nice char on the paneer. A little more chutney would help."),
        new DemoReview("Spice Route", 3, "Tandoori Chicken", 4, null),
        new DemoReview("Spice Route", 4, "Palak Paneer", 3, "Good flavour, but it came lukewarm."),

        new DemoReview("Dosa Junction", 3, "Masala Dosa", 5, "Still crisp after the ride. That never happens."),
        new DemoReview("Dosa Junction", 4, "Filter Coffee", 5, "Proper filter coffee, strong and frothy."),
        new DemoReview("Dosa Junction", 0, "Idli Sambar", 5, "Soft idlis and plenty of sambar."),
        new DemoReview("Dosa Junction", 5, "Medu Vada", 4, null),

        new DemoReview("Pizza Piazza", 5, "Margherita Pizza", 4, "Thin base, good basil. Simple and right."),
        new DemoReview("Pizza Piazza", 1, "Pepperoni Pizza", 4, "Generous with the pepperoni."),
        new DemoReview("Pizza Piazza", 2, "Garlic Bread", 3, "Tasty but a bit greasy."),
        new DemoReview("Pizza Piazza", 4, "Tiramisu", 5, null),

        new DemoReview("Wok This Way", 1, "Hakka Noodles", 4, "Smoky, not oily. Big portion."),
        new DemoReview("Wok This Way", 3, "Gobi Manchurian", 3, "Sauce was great, the gobi had gone soft."),
        new DemoReview("Wok This Way", 0, "Chilli Chicken", 4, null),

        new DemoReview("Biryani House", 2, "Hyderabadi Chicken Biryani", 5, "Opened the box and the whole room smelled of saffron."),
        new DemoReview("Biryani House", 1, "Mutton Biryani", 5, "Mutton falls off the bone."),
        new DemoReview("Biryani House", 5, "Egg Biryani", 4, "Good value for two people."),
        new DemoReview("Biryani House", 3, "Hyderabadi Chicken Biryani", 5, null),
        new DemoReview("Biryani House", 4, "Achari Biryani", 4, "Tangy and a little spicy, exactly as described."),

        new DemoReview("Burger Barn", 5, "Classic Cheeseburger", 4, "Juicy patty and the bun held together."),
        new DemoReview("Burger Barn", 0, "French Fries", 3, "Fries need to be eaten at once, they do not travel well."),
        new DemoReview("Burger Barn", 1, "Chocolate Milkshake", 5, "Thick enough to need a spoon."),

        new DemoReview("Mithai Mahal", 4, "Gulab Jamun", 5, "Soft all the way through. Ordering again for Diwali."),
        new DemoReview("Mithai Mahal", 0, "Rasmalai", 5, null),
        new DemoReview("Mithai Mahal", 2, "Red Velvet Cake", 4, "Light sponge, not too sugary."),

        new DemoReview("Chaat Gali", 2, "Pani Puri", 4, "Packed separately so nothing went soggy. Clever."),
        new DemoReview("Chaat Gali", 3, "Vada Pav", 5, "As good as the stall near my office."),
        new DemoReview("Chaat Gali", 5, "Pav Bhaji", 4, "Buttery, with extra pav without asking."),
        new DemoReview("Chaat Gali", 4, "Samosa", 4, null),

        new DemoReview("Roll Republic", 1, "Chicken Kathi Roll", 4, "Well filled and easy to eat on the move."),
        new DemoReview("Roll Republic", 5, "Falafel Pita", 3, "Falafel was fine, the pita was dry."));

    private DemoReviews() {
    }
}
