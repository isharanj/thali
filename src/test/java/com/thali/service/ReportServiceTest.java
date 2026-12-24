package com.thali.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.thali.dto.DailyRevenue;
import com.thali.dto.SalesReport;
import com.thali.exception.BadRequestException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Restaurant;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.ReportRepository;
import com.thali.repository.ReportRepository.DailyRevenueRow;
import com.thali.repository.ReportRepository.DeliveryTimeRow;
import com.thali.repository.ReportRepository.HourRow;
import com.thali.repository.ReportRepository.TopDishRow;
import com.thali.repository.RestaurantRepository;
import com.thali.support.TestEntities;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    private static final LocalDate FROM = LocalDate.of(2026, 3, 10);
    private static final LocalDate TO = LocalDate.of(2026, 3, 12);
    private static final LocalDateTime START = LocalDate.of(2026, 3, 10).atStartOfDay();
    private static final LocalDateTime UNTIL = LocalDate.of(2026, 3, 13).atStartOfDay();   // end of 12 March, exclusive

    @Mock ReportRepository reportRepository;
    @Mock RestaurantRepository restaurantRepository;
    @Mock UserService userService;

    private ReportService service;
    private User owner;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC);
        service = new ReportService(reportRepository, restaurantRepository, userService, clock);
        owner = TestEntities.withId(new User("owner@example.com", "hash", "Owner", Role.RESTAURANT_OWNER), 7L);
    }

    private Restaurant restaurant(long id) {
        return TestEntities.withId(new Restaurant(owner, "Place " + id, "1 Main Street", "Pune"), id);
    }

    private void ownerHasRestaurants(long... ids) {
        when(userService.requireUser("owner@example.com")).thenReturn(owner);
        when(restaurantRepository.findByOwnerIdOrderByCreatedAtDesc(7L))
            .thenReturn(java.util.Arrays.stream(ids).mapToObj(this::restaurant).toList());
    }

    private static DailyRevenueRow day(String day, String revenue, long orders) {
        return new DailyRevenueRow() {
            public String getDay() { return day; }
            public BigDecimal getRevenue() { return new BigDecimal(revenue); }
            public Number getOrderCount() { return orders; }
        };
    }

    private static TopDishRow dish(String name, long quantity, String revenue) {
        return new TopDishRow() {
            public String getName() { return name; }
            public Number getTotalQuantity() { return quantity; }
            public BigDecimal getRevenue() { return new BigDecimal(revenue); }
        };
    }

    private static HourRow hour(int hour, long orders) {
        return new HourRow() {
            public Number getHourOfDay() { return hour; }
            public Number getOrderCount() { return orders; }
        };
    }

    private static DeliveryTimeRow times(long deliveries, Number placedToDelivered, Number pickedUpToDelivered) {
        return new DeliveryTimeRow() {
            public Number getDeliveries() { return deliveries; }
            public Number getAvgPlacedToDelivered() { return placedToDelivered; }
            public Number getAvgPickedUpToDelivered() { return pickedUpToDelivered; }
        };
    }

    @Test
    void ownerReportShapesTheRowsAndFillsDaysWithoutOrders() {
        ownerHasRestaurants(1L, 2L);
        List<Long> ids = List.of(1L, 2L);
        when(reportRepository.revenuePerDay(ids, START, UNTIL))
            .thenReturn(List.of(day("2026-03-10", "150.00", 2), day("2026-03-12", "70.00", 1)));
        when(reportRepository.topDishes(ids, START, UNTIL)).thenReturn(List.of(dish("Paneer Tikka", 3, "150.00")));
        when(reportRepository.busiestHours(ids, START, UNTIL)).thenReturn(List.of(hour(12, 2), hour(19, 1)));
        when(reportRepository.deliveryTimes(ids, START, UNTIL)).thenReturn(times(2, new BigDecimal("30.0000"), new BigDecimal("12.5")));

        SalesReport report = service.ownerReport("owner@example.com", null, FROM, TO);

        assertThat(report.restaurantId()).isNull();
        assertThat(report.revenuePerDay()).extracting(DailyRevenue::date)
            .containsExactly(FROM, LocalDate.of(2026, 3, 11), TO);
        assertThat(report.revenuePerDay().get(1).revenue()).isEqualByComparingTo("0");
        assertThat(report.revenuePerDay().get(1).orders()).isZero();
        assertThat(report.totalRevenue()).isEqualByComparingTo("220.00");
        assertThat(report.deliveredOrders()).isEqualTo(3);
        assertThat(report.topDishes()).singleElement().satisfies(top -> {
            assertThat(top.name()).isEqualTo("Paneer Tikka");
            assertThat(top.quantity()).isEqualTo(3);
        });
        assertThat(report.busiestHours()).extracting(h -> h.hour()).containsExactly(12, 19);
        assertThat(report.deliveryTime().deliveries()).isEqualTo(2);
        assertThat(report.deliveryTime().avgMinutesPlacedToDelivered()).isEqualTo(30.0);
        assertThat(report.deliveryTime().avgMinutesPickedUpToDelivered()).isEqualTo(12.5);
    }

    @Test
    void averagesAreRoundedToOneDecimalAndStayNullWhenThereAreNoDeliveries() {
        ownerHasRestaurants(1L);
        List<Long> ids = List.of(1L);
        when(reportRepository.revenuePerDay(ids, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.topDishes(ids, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.busiestHours(ids, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.deliveryTimes(ids, START, UNTIL)).thenReturn(times(0, null, null));

        SalesReport empty = service.ownerReport("owner@example.com", null, FROM, TO);

        assertThat(empty.deliveryTime().avgMinutesPlacedToDelivered()).isNull();
        assertThat(empty.deliveryTime().avgMinutesPickedUpToDelivered()).isNull();
        assertThat(empty.totalRevenue()).isEqualByComparingTo("0");
        assertThat(empty.revenuePerDay()).hasSize(3);

        when(reportRepository.deliveryTimes(ids, START, UNTIL)).thenReturn(times(1, new BigDecimal("33.3333"), new BigDecimal("7.25")));
        SalesReport rounded = service.ownerReport("owner@example.com", null, FROM, TO);
        assertThat(rounded.deliveryTime().avgMinutesPlacedToDelivered()).isEqualTo(33.3);
        assertThat(rounded.deliveryTime().avgMinutesPickedUpToDelivered()).isEqualTo(7.3);
    }

    @Test
    void ownerCanNarrowTheReportToOneOfTheirRestaurants() {
        ownerHasRestaurants(1L, 2L);
        List<Long> only = List.of(2L);
        when(reportRepository.revenuePerDay(only, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.topDishes(only, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.busiestHours(only, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.deliveryTimes(only, START, UNTIL)).thenReturn(times(0, null, null));

        SalesReport report = service.ownerReport("owner@example.com", 2L, FROM, TO);

        assertThat(report.restaurantId()).isEqualTo(2L);
    }

    @Test
    void ownerAskingForSomeoneElsesRestaurantGetsNotFoundAndNoQueryRuns() {
        ownerHasRestaurants(1L);

        assertThatThrownBy(() -> service.ownerReport("owner@example.com", 99L, FROM, TO))
            .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(reportRepository);
    }

    @Test
    void ownerWithoutRestaurantsGetsAnEmptyReportWithoutRunningSql() {
        ownerHasRestaurants();

        SalesReport report = service.ownerReport("owner@example.com", null, FROM, TO);

        assertThat(report.totalRevenue()).isEqualByComparingTo("0");
        assertThat(report.revenuePerDay()).hasSize(3);
        assertThat(report.topDishes()).isEmpty();
        assertThat(report.deliveryTime().deliveries()).isZero();
        verifyNoInteractions(reportRepository);
    }

    @Test
    void withoutDatesTheReportCoversTheLastThirtyDaysUpToToday() {
        ownerHasRestaurants(1L);
        LocalDateTime start = LocalDate.of(2026, 10, 7).atStartOfDay();     // 30 days ending 5 November, inclusive
        LocalDateTime until = LocalDate.of(2026, 11, 6).atStartOfDay();
        when(reportRepository.revenuePerDay(List.of(1L), start, until)).thenReturn(List.of());
        when(reportRepository.topDishes(List.of(1L), start, until)).thenReturn(List.of());
        when(reportRepository.busiestHours(List.of(1L), start, until)).thenReturn(List.of());
        when(reportRepository.deliveryTimes(List.of(1L), start, until)).thenReturn(times(0, null, null));

        SalesReport report = service.ownerReport("owner@example.com", null, null, null);

        assertThat(report.from()).isEqualTo(LocalDate.of(2026, 10, 7));
        assertThat(report.to()).isEqualTo(LocalDate.of(2026, 11, 5));
        assertThat(report.revenuePerDay()).hasSize(30);
    }

    @Test
    void rejectsAnInvertedDateRange() {
        ownerHasRestaurants(1L);

        assertThatThrownBy(() -> service.ownerReport("owner@example.com", null, TO, FROM))
            .isInstanceOf(BadRequestException.class);
        verify(reportRepository, never()).revenuePerDay(any(), any(), any());
    }

    @Test
    void rejectsARangeLongerThanOneYear() {
        ownerHasRestaurants(1L);

        assertThatThrownBy(() -> service.ownerReport("owner@example.com", null, FROM, FROM.plusDays(366)))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("366");
    }

    @Test
    void acceptsARangeOfExactlyOneYear() {
        ownerHasRestaurants();

        SalesReport report = service.ownerReport("owner@example.com", null, FROM, FROM.plusDays(365));

        assertThat(report.revenuePerDay()).hasSize(366);
    }

    @Test
    void adminReportCoversEveryRestaurantWhenNoneIsChosen() {
        List<Long> all = List.of(1L, 2L, 3L);
        when(restaurantRepository.findAllIds()).thenReturn(all);
        when(reportRepository.revenuePerDay(all, START, UNTIL)).thenReturn(List.of(day("2026-03-11", "40.00", 1)));
        when(reportRepository.topDishes(all, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.busiestHours(all, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.deliveryTimes(all, START, UNTIL)).thenReturn(times(0, null, null));

        SalesReport report = service.adminReport(null, FROM, TO);

        assertThat(report.totalRevenue()).isEqualByComparingTo("40.00");
        verifyNoInteractions(userService);
    }

    @Test
    void adminAskingForAnUnknownRestaurantGetsNotFound() {
        when(restaurantRepository.existsById(404L)).thenReturn(false);

        assertThatThrownBy(() -> service.adminReport(404L, FROM, TO)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(reportRepository);
    }

    @Test
    void adminCanNarrowTheReportToOneRestaurant() {
        List<Long> one = List.of(5L);
        when(restaurantRepository.existsById(5L)).thenReturn(true);
        when(reportRepository.revenuePerDay(one, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.topDishes(one, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.busiestHours(one, START, UNTIL)).thenReturn(List.of());
        when(reportRepository.deliveryTimes(one, START, UNTIL)).thenReturn(times(0, null, null));

        assertThat(service.adminReport(5L, FROM, TO).restaurantId()).isEqualTo(5L);
    }
}
