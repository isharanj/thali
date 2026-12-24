package com.thali.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.thali.dto.HealthResponse;
import org.junit.jupiter.api.Test;

class HealthServiceTest {

    private final HealthService healthService = new HealthService();

    @Test
    void checkReportsUp() {
        HealthResponse response = healthService.check();

        assertThat(response.status()).isEqualTo("UP");
        assertThat(response.app()).isEqualTo("thali");
    }
}
