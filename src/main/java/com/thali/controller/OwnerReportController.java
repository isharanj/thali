package com.thali.controller;

import com.thali.dto.SalesReport;
import com.thali.service.ReportService;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sales reports for the logged-in restaurant owner: only their own restaurants are included.
 * Dates are ISO (2026-11-05); without them the report covers the last 30 days.
 */
@RestController
@RequestMapping("/api/owner/reports")
public class OwnerReportController {

    private final ReportService reportService;

    public OwnerReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping
    public SalesReport report(Authentication auth,
                              @RequestParam(required = false) Long restaurantId,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.ownerReport(auth.getName(), restaurantId, from, to);
    }
}
