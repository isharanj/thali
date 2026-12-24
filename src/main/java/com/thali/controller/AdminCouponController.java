package com.thali.controller;

import com.thali.dto.CouponRequest;
import com.thali.dto.CouponResponse;
import com.thali.service.CouponAdminService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Admins manage coupons. SecurityConfig restricts /api/admin/** to ADMIN. */
@RestController
@RequestMapping("/api/admin/coupons")
public class AdminCouponController {

    private final CouponAdminService couponAdminService;

    public AdminCouponController(CouponAdminService couponAdminService) {
        this.couponAdminService = couponAdminService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CouponResponse create(@Valid @RequestBody CouponRequest request) {
        return couponAdminService.create(request);
    }

    @GetMapping
    public List<CouponResponse> list() {
        return couponAdminService.list();
    }

    @PostMapping("/{couponId}/deactivate")
    public CouponResponse deactivate(@PathVariable Long couponId) {
        return couponAdminService.deactivate(couponId);
    }
}
