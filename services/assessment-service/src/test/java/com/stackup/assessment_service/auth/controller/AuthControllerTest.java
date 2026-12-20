package com.stackup.assessment_service.auth.controller;

import com.stackup.assessment_service.auth.dto.AuthResponse;
import com.stackup.assessment_service.auth.dto.LoginRequest;
import com.stackup.assessment_service.auth.dto.RegisterRequest;
import com.stackup.assessment_service.auth.exception.InvalidRefreshTokenException;
import com.stackup.assessment_service.auth.service.AuthService;
import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.auth.service.RefreshCookieService;
import com.stackup.assessment_service.config.CorsConfig;
import com.stackup.assessment_service.config.SecurityConfig;
import com.stackup.assessment_service.security.JwtAuthenticationFilter;
import com.stackup.assessment_service.security.SecurityErrorHandler;
import com.stackup.assessment_service.user.dto.UserResponse;
import com.stackup.assessment_service.user.exception.EmailAlreadyExistsException;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AuthController.class)
@Import({
    SecurityConfig.class,
    CorsConfig.class,
    SecurityErrorHandler.class,
    JwtAuthenticationFilter.class
})
@ActiveProfiles("test")
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private RefreshCookieService refreshCookieService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @BeforeEach
    void setUpCookieDefaults() {
        when(refreshCookieService.cookieName()).thenReturn("stackup_refresh_token");
        when(refreshCookieService.buildRefreshCookie(any())).thenAnswer(inv -> ResponseCookie
                .from("stackup_refresh_token", inv.getArgument(0))
                .httpOnly(true)
                .sameSite("Lax")
                .path("/api/auth")
                .maxAge(604800)
                .build());
        when(refreshCookieService.buildClearCookie()).thenReturn(ResponseCookie
                .from("stackup_refresh_token", "")
                .httpOnly(true)
                .sameSite("Lax")
                .path("/api/auth")
                .maxAge(0)
                .build());
    }

    @Test
    void registerReturnsCreatedWithCookieAndBody() throws Exception {
        UUID userId = UUID.randomUUID();
        UserResponse user = new UserResponse(
                userId, "alice@example.com", "Alice", Role.CANDIDATE, true, Instant.now());
        AuthResponse auth = new AuthResponse("jwt-token", "Bearer", 900L, user);
        when(authService.register(any(RegisterRequest.class)))
                .thenReturn(new AuthService.AuthResult(auth, "refresh-123"));

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("alice@example.com", "StrongPass123!", "Alice"))))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("stackup_refresh_token=refresh-123")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("HttpOnly")))
                .andExpect(jsonPath("$.accessToken").value("jwt-token"))
                .andExpect(jsonPath("$.user.role").value("CANDIDATE"));
    }

    @Test
    void registerReturnsValidationErrorAndConflictCodes() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bad\",\"password\":\"short\",\"fullName\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.email").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.fullName").isNotEmpty());

        when(authService.register(any()))
                .thenThrow(new EmailAlreadyExistsException("An account with this email already exists"));

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("dup@example.com", "StrongPass123!", "Dup"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void registerRejectsMalformedJsonWithBadRequestCode() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void loginReturnsOkWithCookieAndBody() throws Exception {
        UUID userId = UUID.randomUUID();
        UserResponse user = new UserResponse(
                userId, "bob@example.com", "Bob", Role.CREATOR, true, Instant.now());
        when(authService.login(any(LoginRequest.class)))
                .thenReturn(new AuthService.AuthResult(
                        new AuthResponse("access-jwt", "Bearer", 900L, user), "refresh-abc"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("bob@example.com", "Pass1234!"))))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("stackup_refresh_token=refresh-abc")))
                .andExpect(jsonPath("$.accessToken").value("access-jwt"));
    }

    @Test
    void loginReturnsInvalidCredentialsErrorCode() throws Exception {
        when(authService.login(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("bob@example.com", "Wrong!"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void loginReturnsAccountDisabledErrorCode() throws Exception {
        when(authService.login(any())).thenThrow(new DisabledException("Disabled"));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("bob@example.com", "Pass1234!"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void refreshAndLogoutHandleCookiesAndErrors() throws Exception {
        UUID userId = UUID.randomUUID();
        UserResponse user = new UserResponse(
                userId, "alice@example.com", "Alice", Role.CANDIDATE, true, Instant.now());
        when(authService.refresh("cookie-val"))
                .thenReturn(new AuthService.AuthResult(
                        new AuthResponse("fresh-jwt", "Bearer", 900L, user), "next-refresh"));

        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("stackup_refresh_token", "cookie-val")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("stackup_refresh_token=next-refresh")))
                .andExpect(jsonPath("$.accessToken").value("fresh-jwt"));

        when(authService.refresh(null))
                .thenThrow(new InvalidRefreshTokenException("Refresh token is missing, invalid, or expired"));
        mockMvc.perform(post("/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        mockMvc.perform(post("/auth/logout")
                        .cookie(new Cookie("stackup_refresh_token", "next-refresh")))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
        verify(authService).logout("next-refresh");
    }

    @Test
    void meRequiresAuthenticationAndReturnsCurrentUserWhenAuthenticated() throws Exception {
        mockMvc.perform(get("/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        UUID userId = UUID.randomUUID();
        User entity = new User();
        entity.setId(userId);
        entity.setEmail("me@example.com");
        entity.setFullName("Me");
        entity.setPasswordHash("hash");
        entity.setRole(Role.CANDIDATE);
        entity.setEnabled(true);

        when(jwtService.parseAccessToken("good.jwt"))
                .thenReturn(new JwtService.JwtClaims(userId, "me@example.com", Role.CANDIDATE));
        when(userRepository.findById(userId)).thenReturn(Optional.of(entity));
        when(authService.getCurrentUser(userId)).thenReturn(UserResponse.from(entity));

        mockMvc.perform(get("/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer good.jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("me@example.com"))
                .andExpect(jsonPath("$.role").value("CANDIDATE"));
    }
}
