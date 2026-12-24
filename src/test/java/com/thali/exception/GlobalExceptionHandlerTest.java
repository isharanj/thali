package com.thali.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Unit test: wires the handler to a throwaway controller, no Spring context or database needed. */
class GlobalExceptionHandlerTest {

    record Body(@NotBlank String name) {
    }

    @RestController
    static class ThrowingController {
        @GetMapping("/missing")
        void missing() {
            throw new ResourceNotFoundException("Dish 7 not found");
        }

        @GetMapping("/conflict")
        void conflict() {
            throw new BusinessRuleException("Order already delivered");
        }

        @GetMapping("/bad")
        void bad() {
            throw new BadRequestException("Not allowed here");
        }

        @GetMapping("/cart-conflict")
        void cartConflict() {
            throw new CartRestaurantConflictException("Spice Hub", "Dosa Corner");
        }

        @GetMapping("/bad-transition")
        void badTransition() {
            throw new InvalidOrderTransitionException("Cannot cancel an order that is PREPARING.");
        }

        @GetMapping("/not-permitted")
        void notPermitted() {
            throw new ActionNotPermittedException("Only RESTAURANT_OWNER can accept an order.");
        }

        @GetMapping("/concurrent")
        void concurrent() {
            throw new ObjectOptimisticLockingFailureException(Object.class, 42L);
        }

        @GetMapping("/bad-signature")
        void badSignature() {
            throw new PaymentVerificationException("The payment signature is invalid", PaymentVerificationException.INVALID_PAYMENT_SIGNATURE);
        }

        @GetMapping("/gateway-down")
        void gatewayDown() {
            throw new PaymentGatewayException("401 from api.razorpay.com for key rzp_test_secretdetail", new RuntimeException("boom"));
        }

        @GetMapping("/no-keys")
        void noKeys() {
            throw new PaymentsNotConfiguredException();
        }

        @GetMapping("/bad-coupon")
        void badCoupon() {
            throw new InvalidCouponException("Coupon OLD has expired");
        }

        @GetMapping("/login")
        void login() {
            throw new InvalidCredentialsException();
        }

        @GetMapping("/duplicate")
        void duplicate() {
            throw new DataIntegrityViolationException("Duplicate entry 'x' for key 'uq_users_email'");
        }

        @GetMapping("/items/{id}")
        void item(@PathVariable Long id) {
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("secret internal detail");
        }

        @PostMapping("/validate")
        void validate(@Valid @RequestBody Body body) {
        }
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    }

    @Test
    void notFoundReturns404() throws Exception {
        mockMvc.perform(get("/missing"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.message").value("Dish 7 not found"))
            .andExpect(jsonPath("$.path").value("/missing"));
    }

    @Test
    void businessRuleReturns409() throws Exception {
        mockMvc.perform(get("/conflict"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Order already delivered"));
    }

    @Test
    void badRequestReturns400() throws Exception {
        mockMvc.perform(get("/bad"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Not allowed here"));
    }

    @Test
    void cartConflictReturns409WithMachineReadableCode() throws Exception {
        mockMvc.perform(get("/cart-conflict"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CART_RESTAURANT_CONFLICT"))
            .andExpect(jsonPath("$.message").value("Your cart already has items from 'Spice Hub'. Clear it to order from 'Dosa Corner' instead."));
    }

    @Test
    void invalidOrderTransitionReturns409WithItsCode() throws Exception {
        mockMvc.perform(get("/bad-transition"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_ORDER_TRANSITION"))
            .andExpect(jsonPath("$.message").value("Cannot cancel an order that is PREPARING."));
    }

    @Test
    void paymentVerificationFailureReturns400WithItsCode() throws Exception {
        mockMvc.perform(get("/bad-signature"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_PAYMENT_SIGNATURE"))
            .andExpect(jsonPath("$.message").value("The payment signature is invalid"));
    }

    @Test
    void gatewayFailureReturns502AndNeverShowsTheProvidersRawError() throws Exception {
        String body = mockMvc.perform(get("/gateway-down"))
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.code").value("PAYMENT_GATEWAY_ERROR"))
            .andExpect(jsonPath("$.message").value("The payment provider is not responding. Nothing was charged; please try again."))
            .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(body).doesNotContain("razorpay").doesNotContain("secretdetail").doesNotContain("boom");
    }

    @Test
    void missingPaymentKeysReturn503WithItsCode() throws Exception {
        mockMvc.perform(get("/no-keys"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("PAYMENTS_NOT_CONFIGURED"));
    }

    @Test
    void invalidCouponReturns409WithItsCodeAndReason() throws Exception {
        mockMvc.perform(get("/bad-coupon"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_COUPON"))
            .andExpect(jsonPath("$.message").value("Coupon OLD has expired"));
    }

    @Test
    void actionNotPermittedReturns403() throws Exception {
        mockMvc.perform(get("/not-permitted"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403))
            .andExpect(jsonPath("$.message").value("Only RESTAURANT_OWNER can accept an order."));
    }

    @Test
    void concurrentModificationReturns409TellingTheUserToReload() throws Exception {
        mockMvc.perform(get("/concurrent"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"))
            .andExpect(jsonPath("$.message").value("Someone else changed this at the same moment. Reload and try again."));
    }

    @Test
    void errorsWithoutACodeOmitTheCodeField() throws Exception {
        mockMvc.perform(get("/missing"))
            .andExpect(jsonPath("$.code").doesNotExist());
    }

    @Test
    void invalidCredentialsReturns401() throws Exception {
        mockMvc.perform(get("/login"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void databaseConstraintViolationReturns409WithoutLeakingSql() throws Exception {
        mockMvc.perform(get("/duplicate"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("The request conflicts with existing data"));
    }

    @Test
    void nonNumericPathValueReturns400NotServerError() throws Exception {
        mockMvc.perform(get("/items/abc"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.path").value("/items/abc"));
    }

    @Test
    void wrongHttpMethodReturns405NotServerError() throws Exception {
        mockMvc.perform(post("/missing"))
            .andExpect(status().isMethodNotAllowed())
            .andExpect(jsonPath("$.status").value(405))
            .andExpect(jsonPath("$.error").value("Method Not Allowed"));
    }

    @Test
    void validationReturns400WithFieldDetails() throws Exception {
        mockMvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details[0]").value("name: must not be blank"));
    }

    @Test
    void malformedJsonReturns400() throws Exception {
        mockMvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON).content("{not json"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Malformed JSON request body"));
    }

    @Test
    void unexpectedErrorReturns500WithoutLeakingDetails() throws Exception {
        mockMvc.perform(get("/boom"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.message").value("Something went wrong"));
    }
}
