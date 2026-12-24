package com.thali.service;

import com.thali.dto.HealthResponse;
import org.springframework.stereotype.Service;

@Service
public class HealthService {

    public HealthResponse check() {
        return new HealthResponse("UP", "thali");
    }
}
