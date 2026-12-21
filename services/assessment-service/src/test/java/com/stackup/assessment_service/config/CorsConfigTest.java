package com.stackup.assessment_service.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CorsConfigTest {

    @Test
    void corsConfigurationParsesTrimmedCommaSeparatedValuesAndEnablesCredentials() {
        CorsConfig config = new CorsConfig();
        ReflectionTestUtils.setField(
                config, "allowedOrigins", " http://localhost:5173 , https://app.example.com ");
        ReflectionTestUtils.setField(config, "allowedMethods", "GET, POST, OPTIONS");
        ReflectionTestUtils.setField(config, "allowedHeaders", "Authorization, Content-Type");

        CorsConfigurationSource source = config.corsConfigurationSource();
        CorsConfiguration cors = source.getCorsConfiguration(new MockHttpServletRequest("GET", "/auth/me"));

        assertThat(cors).isNotNull();
        assertThat(cors.getAllowedOrigins())
                .containsExactly("http://localhost:5173", "https://app.example.com");
        assertThat(cors.getAllowedMethods()).containsExactly("GET", "POST", "OPTIONS");
        assertThat(cors.getAllowedHeaders()).containsExactly("Authorization", "Content-Type");
        assertThat(cors.getAllowCredentials()).isTrue();
    }

    @Test
    void corsConfigurationRejectsBlankOrEmptyElements() {
        CorsConfig blankConfig = new CorsConfig();
        ReflectionTestUtils.setField(blankConfig, "allowedOrigins", "   ");
        ReflectionTestUtils.setField(blankConfig, "allowedMethods", "GET");
        ReflectionTestUtils.setField(blankConfig, "allowedHeaders", "Content-Type");

        assertThatThrownBy(blankConfig::corsConfigurationSource)
                .isInstanceOf(IllegalArgumentException.class);

        CorsConfig trailingComma = new CorsConfig();
        ReflectionTestUtils.setField(trailingComma, "allowedOrigins", "http://localhost:5173,");
        ReflectionTestUtils.setField(trailingComma, "allowedMethods", "GET");
        ReflectionTestUtils.setField(trailingComma, "allowedHeaders", "Content-Type");

        assertThatThrownBy(trailingComma::corsConfigurationSource)
                .isInstanceOf(IllegalArgumentException.class);
    }
}
