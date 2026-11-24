package com.arshat.livescore.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI liveScoreOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Live Sports Score Service")
                        .description("REST API for creating matches, publishing match events through "
                                + "Kafka, and reading the resulting live score and event feed.")
                        .version("1.0.0")
                        .contact(new Contact().name("Arshat").url("https://github.com/kaipbergen/live-sports-score-service"))
                        .license(new License().name("MIT").url("https://opensource.org/licenses/MIT")));
    }
}
