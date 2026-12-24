package com.thali.security;

import com.thali.model.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Creates and checks signed JWTs. The token carries the user's email (subject) and role. */
@Service
public class JwtService {

    private static final String ROLE_CLAIM = "role";

    /** The identity read back from a valid token. */
    public record ParsedToken(String email, Role role) {
    }

    private final SecretKey key;
    private final Duration lifetime;

    public JwtService(@Value("${thali.jwt.secret}") String secret,
                      @Value("${thali.jwt.expiration-minutes}") long expirationMinutes) {
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException("thali.jwt.secret (JWT_SECRET) must be at least 32 characters");
        }
        this.key = Keys.hmacShaKeyFor(secretBytes);
        this.lifetime = Duration.ofMinutes(expirationMinutes);
    }

    public String generateToken(String email, Role role) {
        Date now = new Date();
        return Jwts.builder()
            .subject(email)
            .claim(ROLE_CLAIM, role.name())
            .issuedAt(now)
            .expiration(new Date(now.getTime() + lifetime.toMillis()))
            .signWith(key)
            .compact();
    }

    public long getExpirationSeconds() {
        return lifetime.toSeconds();
    }

    /** Returns the identity if the token is genuine and not expired; empty for anything else. */
    public Optional<ParsedToken> parse(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            String roleName = claims.get(ROLE_CLAIM, String.class);
            if (claims.getSubject() == null || roleName == null) {
                return Optional.empty();
            }
            return Optional.of(new ParsedToken(claims.getSubject(), Role.valueOf(roleName)));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
