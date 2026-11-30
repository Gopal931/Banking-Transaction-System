package com.newgen.banking.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private static final String DEFAULT_ORIGIN = "http://localhost:5173";

    private final String[] allowedOrigins;

    public CorsConfig(
            @Value("${app.cors.allowed-origins:" + DEFAULT_ORIGIN + "}") String allowedOriginsProperty) {
        String[] parsed = Arrays.stream(allowedOriginsProperty.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toArray(String[]::new);

        for (String origin : parsed) {
            if ("*".equals(origin)) {
                throw new IllegalArgumentException(
                        "Wildcard CORS origin '*' is not permitted when allowCredentials is true");
            }
        }

        this.allowedOrigins = parsed.length > 0 ? parsed : new String[]{DEFAULT_ORIGIN};
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH")
                .allowedHeaders("*")
                .allowCredentials(true);
    }

    String[] getAllowedOrigins() {
        return allowedOrigins.clone();
    }
}
