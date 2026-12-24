package com.thali.controller;

import com.thali.dto.PaymentInfo;
import com.thali.dto.VerifyPaymentRequest;
import com.thali.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The customer's side of an online payment. SecurityConfig restricts /api/orders/** to CUSTOMER. */
@RestController
@RequestMapping("/api/orders/{orderId}/payment")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /**
     * Called by the browser after Razorpay Checkout succeeds, with the three values Razorpay returned.
     * The server verifies the signature; only then is the order marked paid.
     */
    @PostMapping("/verify")
    public PaymentInfo verify(Authentication auth, @PathVariable Long orderId, @Valid @RequestBody VerifyPaymentRequest request) {
        return paymentService.verifyCustomerPayment(auth.getName(), orderId, request);
    }
}
