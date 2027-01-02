package com.thali.controller;

import com.thali.dto.AssistantRequest;
import com.thali.dto.AssistantResponse;
import com.thali.service.AssistantService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The AI chat assistant. SecurityConfig restricts /api/assistant/** to CUSTOMER. */
@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final AssistantService assistantService;

    public AssistantController(AssistantService assistantService) {
        this.assistantService = assistantService;
    }

    /** Answers one message. Nothing is stored; send earlier lines in {@code history} to continue a conversation. */
    @PostMapping("/messages")
    public AssistantResponse ask(Authentication auth, @Valid @RequestBody AssistantRequest request) {
        return assistantService.ask(auth.getName(), request);
    }
}
