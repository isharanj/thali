package com.thali.config;

import com.thali.dto.RiderPositionRequest;
import com.thali.exception.BusinessRuleException;
import com.thali.model.Address;
import com.thali.model.DeliveryAssignment;
import com.thali.model.Restaurant;
import com.thali.pattern.strategy.assignment.GeoDistance;
import com.thali.pattern.strategy.assignment.GeoPoint;
import com.thali.repository.DeliveryAssignmentRepository;
import com.thali.service.RiderTrackingService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Drives the demo rider, so the live map can be tried without anyone riding around. Once the demo rider has picked an order up,
 * this moves them from the restaurant to the customer in 90 seconds and reports each position exactly like a real rider's phone
 * does. It stops at the door: "Mark delivered" is still a click on the rider's page.
 * Only exists with the "demo" profile, and only moves the demo rider account, never a real one.
 *
 * It remembers nothing: the position follows from how long ago the food was picked up. So several rides at once, or a restart in
 * the middle of one, need no extra care.
 */
@Component
@Profile("demo")
@EnableScheduling
public class DemoRiderSimulator {

    static final Duration RIDE = Duration.ofSeconds(90);
    /** Keep going a little past the end, so the last step (at the door) is always sent. After that a ride costs nothing. */
    static final Duration MARGIN = Duration.ofSeconds(10);
    /** Where to ride (about 1.8 km) when the customer saved an address without a map position. */
    private static final double NEARBY_DEGREES = 0.012;

    private final DeliveryAssignmentRepository assignmentRepository;
    private final RiderTrackingService trackingService;
    private final Clock clock;

    public DemoRiderSimulator(DeliveryAssignmentRepository assignmentRepository, RiderTrackingService trackingService, Clock clock) {
        this.assignmentRepository = assignmentRepository;
        this.trackingService = trackingService;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 2000)
    public void moveDemoRider() {
        LocalDateTime now = LocalDateTime.now(clock);
        for (DeliveryAssignment ride : assignmentRepository.findRidesStartedSince(DemoDataSeeder.PARTNER_EMAIL, now.minus(RIDE).minus(MARGIN))) {
            Restaurant restaurant = ride.getOrder().getRestaurant();
            if (restaurant.getLatitude() == null || restaurant.getLongitude() == null) {
                continue; // nowhere to start
            }
            GeoPoint start = new GeoPoint(restaurant.getLatitude().doubleValue(), restaurant.getLongitude().doubleValue());
            double progress = (double) Duration.between(ride.getPickedUpAt(), now).toMillis() / RIDE.toMillis();
            GeoPoint position = positionAt(start, destination(start, ride.getOrder().getDeliveryAddress()), progress);
            try {
                trackingService.reportPosition(DemoDataSeeder.PARTNER_EMAIL, ride.getOrder().getId(),
                    new RiderPositionRequest(degrees(position.latitude()), degrees(position.longitude())));
            } catch (BusinessRuleException deliveredMeanwhile) {
                // somebody clicked "Mark delivered" since the query above: this ride is simply over
            }
        }
    }

    private static GeoPoint destination(GeoPoint start, Address address) {
        return address == null || address.getLatitude() == null || address.getLongitude() == null
            ? new GeoPoint(start.latitude() + NEARBY_DEGREES, start.longitude() + NEARBY_DEGREES)
            : new GeoPoint(address.getLatitude().doubleValue(), address.getLongitude().doubleValue());
    }

    /**
     * The point after `progress` (0 to 1) of the way. The way has two turns, like riding along city blocks, but it does not know
     * the real streets: half of the north-south distance, all of the east-west distance, then the other half.
     */
    static GeoPoint positionAt(GeoPoint from, GeoPoint to, double progress) {
        double halfway = (from.latitude() + to.latitude()) / 2;
        List<GeoPoint> corners = List.of(from, new GeoPoint(halfway, from.longitude()), new GeoPoint(halfway, to.longitude()), to);
        double total = 0;
        for (int i = 1; i < corners.size(); i++) {
            total += GeoDistance.haversineKm(corners.get(i - 1), corners.get(i));
        }
        double left = total * Math.max(0, progress);
        for (int i = 1; i < corners.size(); i++) {
            GeoPoint a = corners.get(i - 1);
            GeoPoint b = corners.get(i);
            double leg = GeoDistance.haversineKm(a, b);
            if (left < leg) {
                double part = left / leg;
                return new GeoPoint(a.latitude() + (b.latitude() - a.latitude()) * part, a.longitude() + (b.longitude() - a.longitude()) * part);
            }
            left -= leg;
        }
        return to;
    }

    private static BigDecimal degrees(double value) {
        return BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
    }
}
