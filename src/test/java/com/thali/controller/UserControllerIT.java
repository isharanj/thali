package com.thali.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.thali.model.Role;
import com.thali.security.JwtService;
import com.thali.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@AutoConfigureMockMvc
@Transactional
class UserControllerIT extends AbstractIntegrationTest {

    @Autowired MockMvc mockMvc;

    private String registerAndGetToken() throws Exception {
        String body = mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"email":"asha@example.com","password":"Secret123!","fullName":"Asha Rao"}
                    """))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    @Test
    void meWithoutTokenIs401WithJsonBody() throws Exception {
        mockMvc.perform(get("/api/users/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void meWithGarbageTokenIs401() throws Exception {
        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer not-a-real-token"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void meWithWrongAuthSchemeIs401() throws Exception {
        String token = registerAndGetToken();

        mockMvc.perform(get("/api/users/me").header("Authorization", "Token " + token))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void meWithExpiredTokenIs401() throws Exception {
        registerAndGetToken();
        String expired = new JwtService(TEST_JWT_SECRET, -1).generateToken("asha@example.com", Role.CUSTOMER);

        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + expired))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void meWithValidTokenReturnsOwnProfile() throws Exception {
        String token = registerAndGetToken();

        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("asha@example.com"))
            .andExpect(jsonPath("$.fullName").value("Asha Rao"))
            .andExpect(jsonPath("$.role").value("CUSTOMER"))
            .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void validTokenForDeletedUserIs404() throws Exception {
        String token = new JwtService(TEST_JWT_SECRET, 60).generateToken("ghost@example.com", Role.CUSTOMER);

        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
            .andExpect(status().isNotFound());
    }
}
