package com.manjusah.wallet.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Swagger UI is served at /swagger-ui.html, the raw spec at /v3/api-docs. */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI walletOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Digital Wallet API")
                .version("1.0")
                .description("Create accounts, deposit, withdraw, transfer money and view statements."));
    }
}
