package com.thali.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.model.User;
import com.thali.repository.UserRepository;
import com.thali.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@AutoConfigureMockMvc
@Transactional
class AuthControllerIT extends AbstractIntegrationTest {

    private static final String REGISTER_BODY = """
        {"email":"asha@example.com","password":"Secret123!","fullName":"Asha Rao","phone":"+91 98765 43210"}
        """;

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;

    private ResultActions postJson(String url, String body) throws Exception {
        return mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    // ---- register ----

    @Test
    void registerCreatesCustomerAndReturnsToken() throws Exception {
        postJson("/api/auth/register", REGISTER_BODY)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.token", not(emptyString())))
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.user.email").value("asha@example.com"))
            .andExpect(jsonPath("$.user.role").value("CUSTOMER"))
            .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
            .andExpect(jsonPath("$.passwordHash").doesNotExist());

        User stored = userRepository.findByEmail("asha@example.com").orElseThrow();
        assertThat(stored.getPasswordHash()).isNotEqualTo("Secret123!").startsWith("$2"); // BCrypt hash
    }

    @Test
    void demoAccountsArePublicAndEmptyWithoutTheDemoProfile() throws Exception {
        mockMvc.perform(get("/api/auth/demo-accounts"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", empty()));
    }

    @Test
    void registerRejectsDuplicateEmailIgnoringCase() throws Exception {
        postJson("/api/auth/register", REGISTER_BODY).andExpect(status().isCreated());

        postJson("/api/auth/register", REGISTER_BODY.replace("asha@example.com", "ASHA@Example.com"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("An account with this email already exists"));
    }

    @Test
    void registerValidatesInput() throws Exception {
        postJson("/api/auth/register", """
            {"email":"not-an-email","password":"short","fullName":""}
            """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details", hasItem("email: must be a well-formed email address")))
            .andExpect(jsonPath("$.details", hasItem("password: size must be between 8 and 72")))
            .andExpect(jsonPath("$.details", hasItem("fullName: must not be blank")));
    }

    @Test
    void registerCannotCreateAdmin() throws Exception {
        postJson("/api/auth/register", REGISTER_BODY.replace("}", ",\"role\":\"ADMIN\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void registerRejectsUnknownRole() throws Exception {
        postJson("/api/auth/register", REGISTER_BODY.replace("}", ",\"role\":\"SUPERUSER\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Malformed JSON request body"));
    }

    @Test
    void registerAllowsRestaurantOwnerRole() throws Exception {
        postJson("/api/auth/register", REGISTER_BODY.replace("}", ",\"role\":\"RESTAURANT_OWNER\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.user.role").value("RESTAURANT_OWNER"));
    }

    // ---- login ----

    @Test
    void loginWithCorrectCredentialsReturnsToken() throws Exception {
        postJson("/api/auth/register", REGISTER_BODY).andExpect(status().isCreated());

        postJson("/api/auth/login", """
            {"email":"Asha@example.com","password":"Secret123!"}
            """)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token", not(emptyString())))
            .andExpect(jsonPath("$.user.fullName").value("Asha Rao"));
    }

    @Test
    void loginWithWrongPasswordIs401() throws Exception {
        postJson("/api/auth/register", REGISTER_BODY).andExpect(status().isCreated());

        postJson("/api/auth/login", """
            {"email":"asha@example.com","password":"WrongPassword1"}
            """)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void loginWithUnknownEmailIs401WithSameMessage() throws Exception {
        postJson("/api/auth/login", """
            {"email":"nobody@example.com","password":"Secret123!"}
            """)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void loginIsRefusedForDeactivatedUser() throws Exception {
        postJson("/api/auth/register", REGISTER_BODY).andExpect(status().isCreated());
        User user = userRepository.findByEmail("asha@example.com").orElseThrow();
        user.setActive(false);
        userRepository.saveAndFlush(user);

        postJson("/api/auth/login", """
            {"email":"asha@example.com","password":"Secret123!"}
            """)
            .andExpect(status().isUnauthorized());
    }

    @Test
    void loginValidatesInput() throws Exception {
        postJson("/api/auth/login", """
            {"email":"","password":""}
            """)
            .andExpect(status().isBadRequest());
    }
}
