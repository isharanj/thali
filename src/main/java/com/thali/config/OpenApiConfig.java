package com.thali.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Describes the API for Swagger UI. The "Authorize" button there takes the JWT from POST /api/auth/login
 * and sends it as "Authorization: Bearer ..." on every request, so protected endpoints can be tried from the browser.
 */
@Configuration
public class OpenApiConfig {

    private static final String BEARER = "bearerAuth";

    @Bean
    OpenAPI thaliOpenApi() {
        return new OpenAPI()
            .info(new Info().title("Thali API").version("1.0")
                .description("Food delivery backend: restaurants, cart, orders, payments, delivery. Log in via /api/auth/login, then use Authorize."))
            .components(new Components().addSecuritySchemes(BEARER,
                new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
            .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
