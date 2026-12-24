package com.thali.service;

import com.thali.dto.UserResponse;
import com.thali.exception.ResourceNotFoundException;
import com.thali.mapper.UserMapper;
import com.thali.model.User;
import com.thali.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** For other services (never controllers): loads the entity of the logged-in user, whose email comes from the JWT. */
    @Transactional(readOnly = true)
    public User requireUser(String email) {
        return userRepository.findByEmail(email)
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    @Transactional(readOnly = true)
    public UserResponse getByEmail(String email) {
        return userRepository.findByEmail(email)
            .map(UserMapper::toResponse)
            .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }
}
