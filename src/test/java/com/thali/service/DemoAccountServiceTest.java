package com.thali.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.thali.dto.DemoAccountResponse;
import com.thali.model.Role;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class DemoAccountServiceTest {

    private final MockEnvironment environment = new MockEnvironment();
    private final DemoAccountService service = new DemoAccountService(environment);

    @Test
    void offersEveryDemoLoginButNeverAnAdmin() {
        environment.setActiveProfiles("demo");

        assertThat(service.list()).extracting(DemoAccountResponse::role)
            .containsExactly(Role.CUSTOMER, Role.RESTAURANT_OWNER, Role.DELIVERY_PARTNER);
    }

    @Test
    void offersNothingWithoutTheDemoProfile() {
        assertThat(service.list()).isEmpty();
    }
}
