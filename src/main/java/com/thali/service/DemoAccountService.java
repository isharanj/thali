package com.thali.service;

import com.thali.config.DemoDataSeeder;
import com.thali.dto.DemoAccountResponse;
import com.thali.model.Role;
import java.util.List;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

/**
 * Tells the login page which demo accounts it can offer as one-click logins. They only exist when the "demo" profile is active
 * (see {@link DemoDataSeeder}); anywhere else the list is empty, so a real site never shows the buttons.
 */
@Service
public class DemoAccountService {

    private final Environment environment;

    public DemoAccountService(Environment environment) {
        this.environment = environment;
    }

    public List<DemoAccountResponse> list() {
        if (!environment.acceptsProfiles(Profiles.of("demo"))) {
            return List.of();
        }
        return List.of(
            new DemoAccountResponse(Role.CUSTOMER, DemoDataSeeder.CUSTOMER_EMAIL, DemoDataSeeder.DEMO_PASSWORD),
            new DemoAccountResponse(Role.RESTAURANT_OWNER, DemoDataSeeder.OWNER_EMAIL, DemoDataSeeder.DEMO_PASSWORD),
            new DemoAccountResponse(Role.DELIVERY_PARTNER, DemoDataSeeder.PARTNER_EMAIL, DemoDataSeeder.DEMO_PASSWORD));
    }
}
