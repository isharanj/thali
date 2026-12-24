package com.thali.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thali.model.Role;
import com.thali.security.JwtService.ParsedToken;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret-1234";

    private final JwtService jwtService = new JwtService(SECRET, 60);

    @Test
    void tokenRoundTripKeepsEmailAndRole() {
        String token = jwtService.generateToken("asha@example.com", Role.RESTAURANT_OWNER);

        assertThat(jwtService.parse(token)).contains(new ParsedToken("asha@example.com", Role.RESTAURANT_OWNER));
    }

    @Test
    void expirationSecondsMatchesConfiguredMinutes() {
        assertThat(jwtService.getExpirationSeconds()).isEqualTo(3600);
    }

    @Test
    void expiredTokenIsRejected() {
        JwtService alreadyExpired = new JwtService(SECRET, -1);

        String token = alreadyExpired.generateToken("asha@example.com", Role.CUSTOMER);

        assertThat(jwtService.parse(token)).isEmpty();
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = jwtService.generateToken("asha@example.com", Role.CUSTOMER);
        String[] parts = token.split("\\.");
        // Change the first character of the signature: all 6 of its bits are significant, so the signature really differs.
        parts[2] = (parts[2].charAt(0) == 'A' ? "B" : "A") + parts[2].substring(1);
        String tampered = String.join(".", parts);

        assertThat(jwtService.parse(tampered)).isEmpty();
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        JwtService other = new JwtService("another-secret-another-secret-another-1", 60);

        String token = other.generateToken("asha@example.com", Role.ADMIN);

        assertThat(jwtService.parse(token)).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        assertThat(jwtService.parse("not-a-jwt")).isEmpty();
        assertThat(jwtService.parse("")).isEmpty();
    }

    @Test
    void shortSecretIsRefusedAtStartup() {
        assertThatThrownBy(() -> new JwtService("too-short", 60))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("at least 32");
    }
}
