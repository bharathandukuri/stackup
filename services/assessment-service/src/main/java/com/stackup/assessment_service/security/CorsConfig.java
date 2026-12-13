
package com.stackup.assessment_service.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
public class CorsConfig {

    @Value("${app.cors.allowed-origins}")
    private String allowedOrigins;

    @Value("${app.cors.allowed-methods}")
    private String allowedMethods;

    @Value("${app.cors.allowed-headers}")
    private String allowedHeaders;

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(parseValues(allowedOrigins));
        configuration.setAllowedMethods(parseValues(allowedMethods));
        configuration.setAllowedHeaders(parseValues(allowedHeaders));

        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        return source;
    }

    private List<String> parseValues(String values) {
        if (values == null || values.isBlank()) {
            throw new IllegalArgumentException(
                    "CORS configuration values cannot be null or empty");
        }

        List<String> parsedValues = Arrays.stream(values.split(",", -1))
                .map(String::trim)
                .toList();

        if (parsedValues.stream().anyMatch(String::isEmpty)) {
            throw new IllegalArgumentException(
                    "CORS configuration contains empty values: " + values);
        }

        return parsedValues;
    }
}
