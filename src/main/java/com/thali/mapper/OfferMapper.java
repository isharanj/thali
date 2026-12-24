package com.thali.mapper;

import com.thali.dto.OfferResponse;
import com.thali.model.Coupon;

public final class OfferMapper {

    private OfferMapper() {
    }

    public static OfferResponse toResponse(Coupon coupon) {
        return new OfferResponse(coupon.getCode(), coupon.getDescription(), coupon.getDiscountType(), coupon.getDiscountValue(),
            coupon.getMaxDiscount(), coupon.getMinOrderAmount(), coupon.getValidUntil());
    }
}
