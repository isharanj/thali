package com.thali.config;

import com.thali.security.JwtAuthenticationFilter;
import com.thali.security.JwtService;
import com.thali.security.RestSecurityErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/** Stateless JWT security: public static files, health check and /api/auth/**; everything else needs a valid token. */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, JwtService jwtService, RestSecurityErrorHandler errorHandler)
            throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable) // stateless JWT API, no cookies/sessions
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(handling -> handling
                .authenticationEntryPoint(errorHandler)
                .accessDeniedHandler(errorHandler))
            .authorizeHttpRequests(auth -> auth
                // The pages themselves are public; every API call they make is checked on its own.
                .requestMatchers(HttpMethod.GET, "/", "/*.html", "/favicon.ico", "/css/**", "/js/**", "/images/**").permitAll()
                .requestMatchers("/api/health", "/api/auth/**").permitAll()
                // API documentation (springdoc): describes the endpoints only; calling them still needs a token.
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
                // The WebSocket handshake carries no JWT (browsers cannot add headers); WebSocketAuthInterceptor checks the token inside STOMP.
                .requestMatchers("/ws", "/ws/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/restaurants", "/api/restaurants/*", "/api/offers", "/api/assistant/status").permitAll()
                // Razorpay's servers call this and have no JWT; the controller checks the request's HMAC signature instead.
                .requestMatchers(HttpMethod.POST, "/api/payments/razorpay/webhook").permitAll()
                // One URL prefix per role. A logged-in user with the wrong role gets 403, an anonymous one gets 401.
                .requestMatchers(HttpMethod.GET, "/api/restaurants/*/menu", "/api/restaurants/*/reviews").permitAll()
                .requestMatchers("/api/cart/**", "/api/orders/**", "/api/addresses/**", "/api/assistant/**").hasRole("CUSTOMER")
                .requestMatchers("/api/owner/**").hasRole("RESTAURANT_OWNER")
                .requestMatchers("/api/delivery/**").hasRole("DELIVERY_PARTNER")
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .anyRequest().authenticated())
            .addFilterBefore(new JwtAuthenticationFilter(jwtService), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
