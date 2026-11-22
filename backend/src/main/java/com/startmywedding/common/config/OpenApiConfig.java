package com.startmywedding.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;

@Configuration
public class OpenApiConfig {

    // Name used by @SecurityRequirement on protected endpoints.
    public static final String BEARER_AUTH = "bearerAuth";

    @Bean
    public OpenAPI startMyWeddingOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Start My Wedding API")
                        .version("v1")
                        .description("REST API for the Start My Wedding planning platform."))
                // Not applied globally; secured endpoints opt in (SMW-52).
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }
}
