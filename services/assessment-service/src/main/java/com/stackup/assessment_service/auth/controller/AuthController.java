package com.stackup.assessment_service.auth.controller;

import com.stackup.assessment_service.auth.dto.AuthResponse;
import com.stackup.assessment_service.auth.dto.LoginRequest;
import com.stackup.assessment_service.auth.dto.RegisterRequest;
import com.stackup.assessment_service.auth.service.AuthService;
import com.stackup.assessment_service.auth.service.RefreshCookieService;
import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.IpKeyResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.NormalizedLoginEmailKeyResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.security.UserPrincipal;
import com.stackup.assessment_service.user.dto.UserResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.temporal.ChronoUnit;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;
    private final RefreshCookieService refreshCookieService;

    public AuthController(AuthService authService, RefreshCookieService refreshCookieService) {
        this.authService = authService;
        this.refreshCookieService = refreshCookieService;
    }

    @PostMapping("/register")
    @RateLimit(
            name = "auth-register",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 5,
            window = 15,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthService.AuthResult result = authService.register(request);
        ResponseCookie cookie = refreshCookieService.buildRefreshCookie(result.refreshToken());
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(result.response());
    }

    @PostMapping("/login")
    @RateLimit(
            name = "auth-login-email",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 5,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = NormalizedLoginEmailKeyResolver.class)
    @RateLimit(
            name = "auth-login-ip",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 10,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthService.AuthResult result = authService.login(request);
        ResponseCookie cookie = refreshCookieService.buildRefreshCookie(result.refreshToken());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(result.response());
    }

    @PostMapping("/refresh")
    @RateLimit(
            name = "auth-refresh",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 15,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 15,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<AuthResponse> refresh(HttpServletRequest request) {
        String rawRefreshToken = extractRefreshCookie(request);
        AuthService.AuthResult result = authService.refresh(rawRefreshToken);
        ResponseCookie cookie = refreshCookieService.buildRefreshCookie(result.refreshToken());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(result.response());
    }

    @PostMapping("/logout")
    @RateLimit(
            name = "auth-logout",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 10,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 10,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        String rawRefreshToken = extractRefreshCookie(request);
        authService.logout(rawRefreshToken);
        ResponseCookie clearCookie = refreshCookieService.buildClearCookie();
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, clearCookie.toString())
                .build();
    }

    @GetMapping("/me")
    @RateLimit(
            name = "auth-me",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<UserResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(authService.getCurrentUser(principal.getId()));
    }

    private String extractRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String cookieName = refreshCookieService.cookieName();
        for (Cookie cookie : cookies) {
            if (cookieName.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
