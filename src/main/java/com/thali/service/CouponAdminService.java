package com.thali.service;

import com.thali.dto.CouponRequest;
import com.thali.dto.CouponResponse;
import com.thali.exception.BadRequestException;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Coupon;
import com.thali.model.DiscountType;
import com.thali.repository.CouponRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coupon management for admins. */
@Service
public class CouponAdminService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final CouponRepository couponRepository;

    public CouponAdminService(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    @Transactional
    public CouponResponse create(CouponRequest request) {
        validateTypeRules(request);
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        if (couponRepository.existsByCodeIgnoreCase(code)) {
            throw new BusinessRuleException("A coupon with code " + code + " already exists");
        }

        BigDecimal value = request.type() == DiscountType.FREE_DELIVERY ? BigDecimal.ZERO : request.discountValue();
        Coupon coupon = new Coupon(code, request.type(), value, request.validFrom(), request.validUntil());
        coupon.setDescription(request.description());
        coupon.setMinOrderAmount(request.minOrderAmount() == null ? BigDecimal.ZERO : request.minOrderAmount());
        coupon.setMaxDiscount(request.maxDiscount());
        coupon.setUsageLimit(request.usageLimit());
        coupon.setPerUserLimit(request.perUserLimit());
        coupon.setPublicOffer(Boolean.TRUE.equals(request.publicOffer()));
        return toResponse(couponRepository.save(coupon));
    }

    @Transactional(readOnly = true)
    public List<CouponResponse> list() {
        return couponRepository.findAll().stream().map(CouponAdminService::toResponse).toList();
    }

    @Transactional
    public CouponResponse deactivate(Long couponId) {
        Coupon coupon = couponRepository.findById(couponId).orElseThrow(() -> new ResourceNotFoundException("Coupon not found"));
        coupon.setActive(false);
        return toResponse(coupon);
    }

    private static void validateTypeRules(CouponRequest request) {
        if (!request.validUntil().isAfter(request.validFrom())) {
            throw new BadRequestException("validUntil must be after validFrom");
        }
        switch (request.type()) {
            case PERCENTAGE -> {
                if (request.discountValue() == null || request.discountValue().compareTo(HUNDRED) > 0) {
                    throw new BadRequestException("A PERCENTAGE coupon needs a discountValue between 0 and 100");
                }
            }
            case FLAT -> {
                if (request.discountValue() == null) {
                    throw new BadRequestException("A FLAT coupon needs a discountValue");
                }
                if (request.maxDiscount() != null) {
                    throw new BadRequestException("maxDiscount only applies to PERCENTAGE coupons");
                }
            }
            case FREE_DELIVERY -> {
                if (request.discountValue() != null || request.maxDiscount() != null) {
                    throw new BadRequestException("A FREE_DELIVERY coupon takes no discountValue or maxDiscount");
                }
            }
        }
    }

    private static CouponResponse toResponse(Coupon coupon) {
        return new CouponResponse(coupon.getId(), coupon.getCode(), coupon.getDescription(), coupon.getDiscountType(),
            coupon.getDiscountValue(), coupon.getMinOrderAmount(), coupon.getMaxDiscount(), coupon.getValidFrom(),
            coupon.getValidUntil(), coupon.getUsageLimit(), coupon.getPerUserLimit(), coupon.isActive(), coupon.isPublicOffer());
    }
}
