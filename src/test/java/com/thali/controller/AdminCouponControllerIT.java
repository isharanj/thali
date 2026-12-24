package com.thali.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.DiscountType;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.support.AbstractApiIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

@AutoConfigureMockMvc
@Transactional
class AdminCouponControllerIT extends AbstractApiIT {

    private static final String BASE = "/api/admin/coupons";

    private User admin;

    @BeforeEach
    void setUp() {
        admin = createUser("admin@example.com", Role.ADMIN);
    }

    private static String coupon(String code, String type, String value, String extra) {
        return """
            {"code":"%s","type":"%s",%s"validFrom":"2026-11-01T00:00:00","validUntil":"2026-12-31T23:59:59"%s}
            """.formatted(code, type, value == null ? "" : "\"discountValue\":" + value + ",", extra == null ? "" : "," + extra);
    }

    // ---- who may manage coupons ----

    @Test
    void anonymousIs401AndOtherRolesAre403() throws Exception {
        String body = coupon("SAVE10", "PERCENTAGE", "10", null);

        doGet(BASE, null).andExpect(status().isUnauthorized());
        for (User wrongRole : new User[] {createUser("c@example.com", Role.CUSTOMER), createUser("o@example.com", Role.RESTAURANT_OWNER),
            createUser("r@example.com", Role.DELIVERY_PARTNER)}) {
            doGet(BASE, wrongRole).andExpect(status().isForbidden());
            doPost(BASE, wrongRole, body).andExpect(status().isForbidden());
        }
        doGet(BASE, admin).andExpect(jsonPath("$", hasSize(0))); // nothing was created
    }

    // ---- creating ----

    @Test
    void adminCreatesAPercentageCouponWithCapAndLimits() throws Exception {
        doPost(BASE, admin, coupon("save10", "PERCENTAGE", "10", "\"maxDiscount\":100,\"minOrderAmount\":200,\"usageLimit\":50,\"perUserLimit\":2"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.code").value("SAVE10"))               // stored upper-case
            .andExpect(jsonPath("$.type").value("PERCENTAGE"))
            .andExpect(jsonPath("$.discountValue").value(10.0))
            .andExpect(jsonPath("$.maxDiscount").value(100.0))
            .andExpect(jsonPath("$.minOrderAmount").value(200.0))
            .andExpect(jsonPath("$.usageLimit").value(50))
            .andExpect(jsonPath("$.perUserLimit").value(2))
            .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void adminCreatesFlatAndFreeDeliveryCoupons() throws Exception {
        doPost(BASE, admin, coupon("FLAT50", "FLAT", "50", null))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.discountValue").value(50.0));
        doPost(BASE, admin, coupon("SHIPFREE", "FREE_DELIVERY", null, "\"minOrderAmount\":150"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.type").value("FREE_DELIVERY"))
            .andExpect(jsonPath("$.discountValue").value(0.0));
        doGet(BASE, admin).andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void duplicateCodeIgnoringCaseIs409() throws Exception {
        doPost(BASE, admin, coupon("SAVE10", "PERCENTAGE", "10", null)).andExpect(status().isCreated());

        doPost(BASE, admin, coupon("save10", "FLAT", "5", null)).andExpect(status().isConflict());
    }

    // ---- validation ----

    @Test
    void basicFieldsAreValidated() throws Exception {
        doPost(BASE, admin, "{}")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("code: must not be blank")))
            .andExpect(jsonPath("$.details", hasItem("type: must not be null")))
            .andExpect(jsonPath("$.details", hasItem("validFrom: must not be null")))
            .andExpect(jsonPath("$.details", hasItem("validUntil: must not be null")));
        doPost(BASE, admin, coupon("A!", "FLAT", "5", null)).andExpect(status().isBadRequest());                     // bad characters, too short
        doPost(BASE, admin, coupon("NEGATIVE", "FLAT", "-5", null)).andExpect(status().isBadRequest());
        doPost(BASE, admin, coupon("ZEROLIMIT", "FLAT", "5", "\"usageLimit\":0")).andExpect(status().isBadRequest());
        doPost(BASE, admin, coupon("BADTYPE", "BUY_ONE_GET_ONE", "5", null)).andExpect(status().isBadRequest());
    }

    @Test
    void typeSpecificRulesAreEnforced() throws Exception {
        doPost(BASE, admin, coupon("PCT", "PERCENTAGE", null, null)).andExpect(status().isBadRequest());           // needs a percent
        doPost(BASE, admin, coupon("PCT101", "PERCENTAGE", "101", null)).andExpect(status().isBadRequest());       // over 100
        doPost(BASE, admin, coupon("FLATMAX", "FLAT", "50", "\"maxDiscount\":10")).andExpect(status().isBadRequest());
        doPost(BASE, admin, coupon("SHIPVAL", "FREE_DELIVERY", "30", null)).andExpect(status().isBadRequest());    // takes no value
        doPost(BASE, admin, coupon("SHIPMAX", "FREE_DELIVERY", null, "\"maxDiscount\":30")).andExpect(status().isBadRequest());
        doGet(BASE, admin).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void validityWindowMustEndAfterItStarts() throws Exception {
        doPost(BASE, admin, """
            {"code":"BACKWARDS","type":"FLAT","discountValue":5,"validFrom":"2026-12-31T00:00:00","validUntil":"2026-11-01T00:00:00"}
            """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("validUntil must be after validFrom"));
    }

    // ---- deactivating ----

    @Test
    void deactivateSwitchesTheCouponOff() throws Exception {
        var coupon = createCoupon("OLDDEAL", DiscountType.FLAT, "20");

        doPost(BASE + "/" + coupon.getId() + "/deactivate", admin, "")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void deactivatingUnknownOrMalformedIdsFails() throws Exception {
        doPost(BASE + "/999999/deactivate", admin, "").andExpect(status().isNotFound());
        doPost(BASE + "/abc/deactivate", admin, "").andExpect(status().isBadRequest());
    }
}
