package com.stackup.assessment_service.common.captcha.web;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.common.captcha.config.CaptchaProperties;
import com.stackup.assessment_service.config.CorsConfig;
import com.stackup.assessment_service.config.SecurityConfig;
import com.stackup.assessment_service.security.JwtAuthenticationFilter;
import com.stackup.assessment_service.security.SecurityErrorHandler;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CaptchaController.class)
@Import({
    SecurityConfig.class,
    CorsConfig.class,
    SecurityErrorHandler.class,
    JwtAuthenticationFilter.class
})
@ActiveProfiles("test")
class CaptchaControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CaptchaProperties captchaProperties;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void configHidesSiteKeyWhenDisabledAndExposesItWhenEnabled() throws Exception {
        when(captchaProperties.isEnabled()).thenReturn(false);
        when(captchaProperties.getProvider()).thenReturn("turnstile");

        mockMvc.perform(get("/auth/captcha-config"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.provider").value("turnstile"))
                .andExpect(jsonPath("$.siteKey").value(nullValue()));

        when(captchaProperties.isEnabled()).thenReturn(true);
        when(captchaProperties.getSiteKey()).thenReturn("1x00000000000000000000AA");

        mockMvc.perform(get("/auth/captcha-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.provider").value("turnstile"))
                .andExpect(jsonPath("$.siteKey").value("1x00000000000000000000AA"));
    }
}
