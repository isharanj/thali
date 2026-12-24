package com.thali.controller;

import com.thali.dto.OfferResponse;
import com.thali.service.OfferService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public: the coupons Thali advertises right now. What they are worth on a cart is at GET /api/cart/offers. */
@RestController
@RequestMapping("/api/offers")
public class OfferController {

    private final OfferService offerService;

    public OfferController(OfferService offerService) {
        this.offerService = offerService;
    }

    @GetMapping
    public List<OfferResponse> list() {
        return offerService.listCurrent();
    }
}
