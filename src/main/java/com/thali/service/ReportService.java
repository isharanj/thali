package com.thali.service;

import com.thali.dto.DailyRevenue;
import com.thali.dto.DeliveryTimeStats;
import com.thali.dto.HourlyOrders;
import com.thali.dto.SalesReport;
import com.thali.dto.TopDish;
import com.thali.exception.BadRequestException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Restaurant;
import com.thali.model.User;
import com.thali.repository.ReportRepository;
import com.thali.repository.ReportRepository.DeliveryTimeRow;
import com.thali.repository.RestaurantRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owner and admin reports. The SQL lives in {@link ReportRepository}; this class decides which restaurants the caller
 * may see (owners: their own, anything else is "not found"; admins: all), checks the date range and shapes the rows.
 */
@Service
public class ReportService {

    static final int DEFAULT_DAYS = 30;
    static final int MAX_DAYS = 366;

    private final ReportRepository reportRepository;
    private final RestaurantRepository restaurantRepository;
    private final UserService userService;
    private final Clock clock;

    public ReportService(ReportRepository reportRepository, RestaurantRepository restaurantRepository,
                         UserService userService, Clock clock) {
        this.reportRepository = reportRepository;
        this.restaurantRepository = restaurantRepository;
        this.userService = userService;
        this.clock = clock;
    }

    /** @param restaurantId optional: one of the owner's restaurants; null means all of them */
    @Transactional(readOnly = true)
    public SalesReport ownerReport(String ownerEmail, Long restaurantId, LocalDate from, LocalDate to) {
        User owner = userService.requireUser(ownerEmail);
        List<Long> owned = restaurantRepository.findByOwnerIdOrderByCreatedAtDesc(owner.getId()).stream()
            .map(Restaurant::getId).toList();
        if (restaurantId != null && !owned.contains(restaurantId)) {
            throw new ResourceNotFoundException("Restaurant not found");   // someone else's id looks the same as a missing one
        }
        return build(restaurantId == null ? owned : List.of(restaurantId), restaurantId, from, to);
    }

    /** @param restaurantId optional: one restaurant; null means every restaurant */
    @Transactional(readOnly = true)
    public SalesReport adminReport(Long restaurantId, LocalDate from, LocalDate to) {
        if (restaurantId != null && !restaurantRepository.existsById(restaurantId)) {
            throw new ResourceNotFoundException("Restaurant not found");
        }
        return build(restaurantId == null ? restaurantRepository.findAllIds() : List.of(restaurantId), restaurantId, from, to);
    }

    private SalesReport build(List<Long> restaurantIds, Long restaurantId, LocalDate fromParam, LocalDate toParam) {
        LocalDate to = toParam == null ? LocalDate.now(clock) : toParam;
        LocalDate from = fromParam == null ? to.minusDays(DEFAULT_DAYS - 1L) : fromParam;
        if (from.isAfter(to)) {
            throw new BadRequestException("'from' must not be after 'to'");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw new BadRequestException("A report can cover at most " + MAX_DAYS + " days");
        }
        if (restaurantIds.isEmpty()) {      // IN () is not valid SQL, and there is nothing to add up anyway
            return new SalesReport(from, to, restaurantId, BigDecimal.ZERO, 0, fillDays(from, to, Map.of()), List.of(), List.of(),
                new DeliveryTimeStats(0, null, null));
        }

        var start = from.atStartOfDay();
        var until = to.plusDays(1).atStartOfDay();    // half-open window: includes all of the last day

        Map<LocalDate, DailyRevenue> byDay = reportRepository.revenuePerDay(restaurantIds, start, until).stream()
            .map(row -> new DailyRevenue(LocalDate.parse(row.getDay()), row.getRevenue(), row.getOrderCount().longValue()))
            .collect(Collectors.toMap(DailyRevenue::date, Function.identity()));
        List<DailyRevenue> days = fillDays(from, to, byDay);

        List<TopDish> dishes = reportRepository.topDishes(restaurantIds, start, until).stream()
            .map(row -> new TopDish(row.getName(), row.getTotalQuantity().longValue(), row.getRevenue()))
            .toList();
        List<HourlyOrders> hours = reportRepository.busiestHours(restaurantIds, start, until).stream()
            .map(row -> new HourlyOrders(row.getHourOfDay().intValue(), row.getOrderCount().longValue()))
            .toList();

        BigDecimal total = days.stream().map(DailyRevenue::revenue).reduce(BigDecimal.ZERO, BigDecimal::add);
        long delivered = days.stream().mapToLong(DailyRevenue::orders).sum();
        return new SalesReport(from, to, restaurantId, total, delivered, days, dishes, hours,
            toStats(reportRepository.deliveryTimes(restaurantIds, start, until)));
    }

    /** One entry for every day in the range, so a chart has no gaps. */
    private static List<DailyRevenue> fillDays(LocalDate from, LocalDate to, Map<LocalDate, DailyRevenue> byDay) {
        List<DailyRevenue> days = new ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            days.add(byDay.getOrDefault(day, new DailyRevenue(day, BigDecimal.ZERO.setScale(2), 0)));
        }
        return days;
    }

    private static DeliveryTimeStats toStats(DeliveryTimeRow row) {
        return new DeliveryTimeStats(row.getDeliveries().longValue(), minutes(row.getAvgPlacedToDelivered()),
            minutes(row.getAvgPickedUpToDelivered()));
    }

    private static Double minutes(Number value) {
        return value == null ? null : BigDecimal.valueOf(value.doubleValue()).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }
}
