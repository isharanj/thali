package com.thali.repository;

import com.thali.dto.RestaurantSearchCriteria;
import com.thali.model.ApprovalStatus;
import com.thali.model.MenuItem;
import com.thali.model.Restaurant;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import org.springframework.data.jpa.domain.Specification;

/**
 * Builds the customer search as ONE database query: a restaurant filter plus EXISTS subqueries on the menu,
 * so no restaurants or dishes are loaded into Java just to be filtered there.
 * Only the filters the client actually sent become SQL conditions, which keeps the query simple for the optimizer.
 *
 * Text matches use plain "=" and LIKE on purpose: MySQL's default collation (utf8mb4_0900_ai_ci) is case-insensitive,
 * and wrapping a column in lower() would stop MySQL from using its indexes.
 */
public final class RestaurantSpecifications {

    private RestaurantSpecifications() {
    }

    public static Specification<Restaurant> matching(RestaurantSearchCriteria criteria) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            // Customers only ever see approved, active restaurants.
            where.add(cb.equal(root.get("approvalStatus"), ApprovalStatus.APPROVED));
            where.add(cb.isTrue(root.get("active")));

            if (hasText(criteria.city())) {
                where.add(cb.equal(root.get("city"), criteria.city().trim()));
            }
            if (hasText(criteria.cuisine())) {
                where.add(cb.equal(root.get("cuisine"), criteria.cuisine().trim()));
            }
            if (hasText(criteria.name())) {
                where.add(cb.like(root.get("name"), "%" + escapeLike(criteria.name().trim()) + "%", '\\'));
            }
            if (hasText(criteria.query())) {
                // One search box for everything: "biryani" finds Biryani House, the Biryani cuisine and any kitchen selling a biryani.
                String contains = "%" + escapeLike(criteria.query().trim()) + "%";
                where.add(cb.or(
                    cb.like(root.get("name"), contains, '\\'),
                    cb.like(root.get("cuisine"), contains, '\\'),
                    cb.exists(availableItemSubquery(root, query, cb,
                        (item, conditions) -> conditions.add(cb.like(item.get("name"), contains, '\\'))))));
            }
            if (criteria.minRating() != null) {
                where.add(cb.greaterThanOrEqualTo(root.<BigDecimal>get("ratingAverage"), criteria.minRating())); // NULL (no reviews) never matches
            }
            if (criteria.minPrice() != null || criteria.maxPrice() != null) {
                where.add(cb.exists(availableItemSubquery(root, query, cb, (item, conditions) -> {
                    if (criteria.minPrice() != null) {
                        conditions.add(cb.greaterThanOrEqualTo(item.<BigDecimal>get("price"), criteria.minPrice()));
                    }
                    if (criteria.maxPrice() != null) {
                        conditions.add(cb.lessThanOrEqualTo(item.<BigDecimal>get("price"), criteria.maxPrice()));
                    }
                })));
            }
            if (Boolean.TRUE.equals(criteria.vegOnly())) {
                // Pure veg = has something to order, and nothing available that is non-vegetarian.
                where.add(cb.exists(availableItemSubquery(root, query, cb, (item, conditions) -> { })));
                where.add(cb.not(cb.exists(availableItemSubquery(root, query, cb,
                    (item, conditions) -> conditions.add(cb.isFalse(item.get("vegetarian")))))));
            }
            return cb.and(where.toArray(new Predicate[0]));
        };
    }

    /** "SELECT 1 FROM menu_items i JOIN menu_categories c ... WHERE c.restaurant_id = r.id AND i.is_available AND <extra>" */
    private static Subquery<Integer> availableItemSubquery(Root<Restaurant> restaurant, CriteriaQuery<?> query, CriteriaBuilder cb,
                                                           BiConsumer<Root<MenuItem>, List<Predicate>> extraConditions) {
        Subquery<Integer> subquery = query.subquery(Integer.class);
        Root<MenuItem> item = subquery.from(MenuItem.class);
        List<Predicate> conditions = new ArrayList<>();
        conditions.add(cb.equal(item.get("category").get("restaurant").get("id"), restaurant.get("id")));
        conditions.add(cb.isTrue(item.get("available")));
        extraConditions.accept(item, conditions);
        return subquery.select(cb.literal(1)).where(conditions.toArray(new Predicate[0]));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** A user typing "50%_off" must search for that text, not use % and _ as wildcards. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
