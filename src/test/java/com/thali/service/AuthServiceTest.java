package com.thali.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.dto.AuthResponse;
import com.thali.dto.LoginRequest;
import com.thali.dto.RegisterRequest;
import com.thali.exception.BadRequestException;
import com.thali.exception.BusinessRuleException;
import com.thali.exception.InvalidCredentialsException;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.UserRepository;
import com.thali.security.JwtService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtService jwtService;
    @InjectMocks AuthService authService;

    private static RegisterRequest registerRequest(Role role) {
        return new RegisterRequest("  Asha@Example.com ", "Secret123!", " Asha Rao ", "+91 98765 43210", role);
    }

    // ---- register ----

    @Test
    void registerStoresNormalizedEmailAndHashedPasswordAndReturnsToken() {
        when(userRepository.existsByEmail("asha@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret123!")).thenReturn("HASHED");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwtService.generateToken("asha@example.com", Role.CUSTOMER)).thenReturn("the-token");
        when(jwtService.getExpirationSeconds()).thenReturn(3600L);

        AuthResponse response = authService.register(registerRequest(null));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("asha@example.com");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("HASHED");
        assertThat(saved.getValue().getFullName()).isEqualTo("Asha Rao");
        assertThat(saved.getValue().getRole()).isEqualTo(Role.CUSTOMER);
        assertThat(saved.getValue().getPhone()).isEqualTo("+91 98765 43210");

        assertThat(response.token()).isEqualTo("the-token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresInSeconds()).isEqualTo(3600L);
        assertThat(response.user().email()).isEqualTo("asha@example.com");
    }

    @Test
    void registerKeepsRequestedNonAdminRole() {
        when(userRepository.existsByEmail("asha@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret123!")).thenReturn("HASHED");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwtService.generateToken("asha@example.com", Role.DELIVERY_PARTNER)).thenReturn("t");

        AuthResponse response = authService.register(registerRequest(Role.DELIVERY_PARTNER));

        assertThat(response.user().role()).isEqualTo(Role.DELIVERY_PARTNER);
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(userRepository.existsByEmail("asha@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(registerRequest(Role.CUSTOMER)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("already exists");
        verify(userRepository, never()).save(any());
    }

    @Test
    void registerRejectsAdminRole() {
        assertThatThrownBy(() -> authService.register(registerRequest(Role.ADMIN)))
            .isInstanceOf(BadRequestException.class);
        verify(userRepository, never()).save(any());
    }

    // ---- login ----

    private static User activeUser() {
        return new User("asha@example.com", "HASHED", "Asha Rao", Role.CUSTOMER);
    }

    @Test
    void loginReturnsTokenForCorrectPassword() {
        when(userRepository.findByEmail("asha@example.com")).thenReturn(Optional.of(activeUser()));
        when(passwordEncoder.matches("Secret123!", "HASHED")).thenReturn(true);
        when(jwtService.generateToken("asha@example.com", Role.CUSTOMER)).thenReturn("the-token");

        AuthResponse response = authService.login(new LoginRequest(" ASHA@example.com", "Secret123!"));

        assertThat(response.token()).isEqualTo("the-token");
        assertThat(response.user().fullName()).isEqualTo("Asha Rao");
    }

    @Test
    void loginRejectsWrongPassword() {
        when(userRepository.findByEmail("asha@example.com")).thenReturn(Optional.of(activeUser()));
        when(passwordEncoder.matches("wrong", "HASHED")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("asha@example.com", "wrong")))
            .isInstanceOf(InvalidCredentialsException.class);
        verify(jwtService, never()).generateToken(any(), any());
    }

    @Test
    void loginRejectsUnknownEmailWithSameError() {
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("nobody@example.com", "Secret123!")))
            .isInstanceOf(InvalidCredentialsException.class)
            .hasMessage("Invalid email or password");
    }

    @Test
    void loginRejectsDeactivatedUser() {
        User inactive = activeUser();
        inactive.setActive(false);
        when(userRepository.findByEmail("asha@example.com")).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> authService.login(new LoginRequest("asha@example.com", "Secret123!")))
            .isInstanceOf(InvalidCredentialsException.class);
        verify(passwordEncoder, never()).matches(any(), any());
    }
}
