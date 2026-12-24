package com.thali.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.thali.dto.UserResponse;
import com.thali.exception.ResourceNotFoundException;
import com.thali.model.Role;
import com.thali.model.User;
import com.thali.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock UserRepository userRepository;
    @InjectMocks UserService userService;

    @Test
    void getByEmailReturnsDtoWithoutPasswordHash() {
        User user = new User("asha@example.com", "HASHED", "Asha Rao", Role.CUSTOMER);
        when(userRepository.findByEmail("asha@example.com")).thenReturn(Optional.of(user));

        UserResponse response = userService.getByEmail("asha@example.com");

        assertThat(response.email()).isEqualTo("asha@example.com");
        assertThat(response.fullName()).isEqualTo("Asha Rao");
        assertThat(response.role()).isEqualTo(Role.CUSTOMER);
    }

    @Test
    void requireUserReturnsTheEntity() {
        User user = new User("asha@example.com", "HASHED", "Asha Rao", Role.CUSTOMER);
        when(userRepository.findByEmail("asha@example.com")).thenReturn(Optional.of(user));

        assertThat(userService.requireUser("asha@example.com")).isSameAs(user);
    }

    @Test
    void requireUserThrowsWhenMissing() {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.requireUser("ghost@example.com"))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getByEmailThrowsWhenMissing() {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getByEmail("ghost@example.com"))
            .isInstanceOf(ResourceNotFoundException.class);
    }
}
