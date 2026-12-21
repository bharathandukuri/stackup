package com.stackup.assessment_service.auth.controller;

import com.stackup.assessment_service.auth.dto.AuthResponse;
import com.stackup.assessment_service.auth.dto.ChangePasswordRequest;
import com.stackup.assessment_service.auth.dto.ForgotPasswordRequest;
import com.stackup.assessment_service.auth.dto.LoginRequest;
import com.stackup.assessment_service.auth.dto.MessageResponse;
import com.stackup.assessment_service.auth.dto.RegisterRequest;
import com.stackup.assessment_service.auth.dto.RegisterResponse;
import com.stackup.assessment_service.auth.dto.ResendVerificationRequest;
import com.stackup.assessment_service.auth.dto.ResetPasswordRequest;
import com.stackup.assessment_service.auth.dto.VerifyEmailRequest;
import com.stackup.assessment_service.auth.exception.EmailNotVerifiedException;
import com.stackup.assessment_service.auth.service.AuthService;
import com.stackup.assessment_service.auth.service.RefreshCookieService;
import com.stackup.assessment_service.common.captcha.annotation.VerifyCaptcha;
import com.stackup.assessment_service.common.captcha.service.AdaptiveLoginCaptchaService;
import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.ClientIpResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.IpKeyResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.NormalizedLoginEmailKeyResolver;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.security.UserPrincipal;
import com.stackup.assessment_service.user.dto.UserResponse;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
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
    private final ObjectProvider<AdaptiveLoginCaptchaService> adaptiveLoginCaptchaServiceProvider;
    private final ObjectProvider<ClientIpResolver> clientIpResolverProvider;

    public AuthController(AuthService authService, RefreshCookieService refreshCookieService) {
        this(authService, refreshCookieService, null, null);
    }

    @Autowired
    public AuthController(
            AuthService authService,
            RefreshCookieService refreshCookieService,
            ObjectProvider<AdaptiveLoginCaptchaService> adaptiveLoginCaptchaServiceProvider,
            ObjectProvider<ClientIpResolver> clientIpResolverProvider) {
        this.authService = authService;
        this.refreshCookieService = refreshCookieService;
        this.adaptiveLoginCaptchaServiceProvider = adaptiveLoginCaptchaServiceProvider;
        this.clientIpResolverProvider = clientIpResolverProvider;
    }

    @PostMapping("/register")
    @VerifyCaptcha(action = "register")
    @RateLimit(
            name = "auth-register",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 5,
            window = 15,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<RegisterResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    @VerifyCaptcha(action = "login", adaptive = true)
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
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        AdaptiveLoginCaptchaService adaptiveCaptcha = adaptiveLoginCaptchaServiceProvider != null
                ? adaptiveLoginCaptchaServiceProvider.getIfAvailable()
                : null;
        ClientIpResolver ipResolver = clientIpResolverProvider != null
                ? clientIpResolverProvider.getIfAvailable()
                : null;
        String clientIp = ipResolver != null ? ipResolver.resolve(httpRequest) : httpRequest.getRemoteAddr();

        try {
            AuthService.AuthResult result = authService.login(request);
            if (adaptiveCaptcha != null) {
                adaptiveCaptcha.clearEmailFailures(request.email());
            }
            ResponseCookie cookie = refreshCookieService.buildRefreshCookie(result.refreshToken());
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, cookie.toString())
                    .body(result.response());
        } catch (EmailNotVerifiedException ex) {
            if (adaptiveCaptcha != null) {
                adaptiveCaptcha.clearEmailFailures(request.email());
            }
            throw ex;
        } catch (AuthenticationException ex) {
            if (adaptiveCaptcha != null && adaptiveCaptcha.recordFailure(clientIp, request.email())) {
                httpRequest.setAttribute(AdaptiveLoginCaptchaService.CAPTCHA_REQUIRED_ATTR, Boolean.TRUE);
            }
            throw ex;
        }
    }

    @PostMapping("/verify-email")
    @RateLimit(
            name = "auth-verify-email",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 10,
            window = 15,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<Void> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        authService.verifyEmail(request.token());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/resend-verification")
    @VerifyCaptcha(action = "resend_verification")
    @RateLimit(
            name = "auth-resend-verification-email",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 3,
            window = 15,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = NormalizedLoginEmailKeyResolver.class)
    @RateLimit(
            name = "auth-resend-verification-ip",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 5,
            window = 15,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<MessageResponse> resendVerification(
            @Valid @RequestBody ResendVerificationRequest request) {
        authService.resendVerification(request.email());
        return ResponseEntity.accepted().body(new MessageResponse(
                "If an unverified account exists for that email, a verification link has been sent."));
    }

    @PostMapping("/forgot-password")
    @VerifyCaptcha(action = "forgot_password")
    @RateLimit(
            name = "auth-forgot-password-email",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 3,
            window = 15,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = NormalizedLoginEmailKeyResolver.class)
    @RateLimit(
            name = "auth-forgot-password-ip",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 5,
            window = 15,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<MessageResponse> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        if (request.website() == null || request.website().isBlank()) {
            authService.forgotPassword(request.email());
        }
        return ResponseEntity.accepted().body(new MessageResponse(
                "If an account exists for that email, password reset instructions have been sent."));
    }

    @PostMapping("/reset-password")
    @RateLimit(
            name = "auth-reset-password",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 10,
            window = 15,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/change-password")
    @RateLimit(
            name = "auth-change-password",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 10,
            window = 15,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<AuthResponse> changePassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request) {
        AuthService.AuthResult result = authService.changePassword(principal.getId(), request);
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
