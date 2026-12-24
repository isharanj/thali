package com.thali.controller;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thali.support.AbstractApiIT;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;

/** The API description is public (it lists endpoints, it does not run them) and names the JWT login scheme. */
@AutoConfigureMockMvc
class OpenApiIT extends AbstractApiIT {

    @Test
    void apiDocsArePublicAndDescribeTheApi() throws Exception {
        doGet("/v3/api-docs", null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.info.title").value("Thali API"))
            .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
            .andExpect(jsonPath("$.paths['/api/restaurants']").exists());
    }

    @Test
    void swaggerUiIsReachableWithoutLogin() throws Exception {
        doGet("/swagger-ui/index.html", null)
            .andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("swagger")));
    }

    @Test
    void protectedEndpointsStillNeedAToken() throws Exception {
        doGet("/api/orders", null).andExpect(status().isUnauthorized());
    }
}
