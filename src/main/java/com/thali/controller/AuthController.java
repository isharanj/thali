package com.thali.controller;

import com.thali.dto.AuthResponse;
import com.thali.dto.DemoAccountResponse;
import com.thali.dto.LoginRequest;
import com.thali.dto.RegisterRequest;
import com.thali.service.AuthService;
import com.thali.service.DemoAccountService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final DemoAccountService demoAccountService;

    public AuthController(AuthService authService, DemoAccountService demoAccountService) {
        this.authService = authService;
        this.demoAccountService = demoAccountService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    /** The logins behind the login page's demo buttons. Empty unless the demo profile is active. */
    @GetMapping("/demo-accounts")
    public List<DemoAccountResponse> demoAccounts() {
        return demoAccountService.list();
    }
}
