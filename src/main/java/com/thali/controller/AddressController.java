package com.thali.controller;

import com.thali.dto.AddressRequest;
import com.thali.dto.AddressResponse;
import com.thali.service.AddressService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The customer's saved delivery addresses. SecurityConfig restricts /api/addresses/** to CUSTOMER. */
@RestController
@RequestMapping("/api/addresses")
public class AddressController {

    private final AddressService addressService;

    public AddressController(AddressService addressService) {
        this.addressService = addressService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AddressResponse create(Authentication auth, @Valid @RequestBody AddressRequest request) {
        return addressService.create(auth.getName(), request);
    }

    @GetMapping
    public List<AddressResponse> list(Authentication auth) {
        return addressService.listOwn(auth.getName());
    }
}
