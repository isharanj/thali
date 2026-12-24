package com.thali.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;

/**
 * Base class for integration tests: boots the full app against a throwaway MySQL 8.4 container,
 * so Flyway migrations run for real. One container is shared by all test classes.
 */
@SpringBootTest
public abstract class AbstractIntegrationTest {

    public static final String TEST_JWT_SECRET = "test-secret-test-secret-test-secret-123456";
    public static final String TEST_RAZORPAY_KEY_ID = "rzp_test_thalikey";
    public static final String TEST_RAZORPAY_KEY_SECRET = "test_key_secret_for_hmac";
    public static final String TEST_RAZORPAY_WEBHOOK_SECRET = "test_webhook_secret_for_hmac";

    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    static {
        MYSQL.start();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("thali.jwt.secret", () -> TEST_JWT_SECRET);
        registry.add("thali.razorpay.key-id", () -> TEST_RAZORPAY_KEY_ID);
        registry.add("thali.razorpay.key-secret", () -> TEST_RAZORPAY_KEY_SECRET);
        registry.add("thali.razorpay.webhook-secret", () -> TEST_RAZORPAY_WEBHOOK_SECRET);
    }
}
