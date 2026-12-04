package com.shadowbase.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;

/**
 * OpenAPI 3.0 / Swagger configuration for ShadowBase REST APIs.
 * Exposes API documentation at http://localhost:8080/swagger-ui.html
 */
@Configuration
public class OpenApiConfig {

    /** Name of the login-token scheme shown by Swagger's "Authorize" button. */
    private static final String BEARER = "bearerAuth";

    @Bean
    public OpenAPI shadowBaseOpenAPI() {
        return new OpenAPI()
                // The API needs a login token (POST /api/auth/login). This adds the
                // "Authorize" button in Swagger UI: paste the token there to try endpoints.
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER))
                .info(new Info()
                        .title("ShadowBase REST API")
                        .description("Zero-Downtime Schema Migration Sandbox REST API. " +
                                "Provides endpoints for sandbox management, schema imports, " +
                                "data seeding, SQL execution, AST migration risk analysis, " +
                                "and CDC replay metrics.")
                        .version("0.0.1-SNAPSHOT")
                        .contact(new Contact()
                                .name("ShadowBase Team")
                                .url("https://github.com/Rajan3103/ShadowBase"))
                        .license(new License()
                                .name("Apache 2.0")
                                .url("https://www.apache.org/licenses/LICENSE-2.0")));
    }
}
