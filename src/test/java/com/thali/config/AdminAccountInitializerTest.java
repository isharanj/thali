package com.thali.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AdminAccountInitializerTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;

    private AdminAccountInitializer initializer(String email, String password) {
        return new AdminAccountInitializer(userRepository, passwordEncoder, email, password);
    }

    @Test
    void doesNothingWhenNotConfigured() {
        initializer("", "").run(null);

        verify(userRepository, never()).save(any());
    }

    @Test
    void createsAdminWithHashedPasswordAndLowercaseEmail() {
        when(userRepository.existsByEmail("boss@example.com")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass1")).thenReturn("HASHED");

        initializer(" Boss@Example.com ", "StrongPass1").run(null);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("boss@example.com");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("HASHED");
        assertThat(saved.getValue().getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void neverTouchesAnExistingAccount() {
        when(userRepository.existsByEmail("boss@example.com")).thenReturn(true);

        initializer("boss@example.com", "StrongPass1").run(null);

        verify(userRepository, never()).save(any());
    }

    @Test
    void refusesToStartWithAWeakPassword() {
        assertThatThrownBy(() -> initializer("boss@example.com", "short").run(null))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("8 characters");
    }
}
