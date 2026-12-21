package com.stackup.assessment_service.common.ratelimit.resolver;

import com.stackup.assessment_service.common.ratelimit.web.LoginBodyCachingFilter;
import com.stackup.assessment_service.security.UserPrincipal;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitResolversTest {

    private final ClientIpResolver clientIpResolver = new ClientIpResolver();
    private final IpKeyResolver ipKeyResolver = new IpKeyResolver(clientIpResolver);
    private final UserKeyResolver userKeyResolver = new UserKeyResolver();
    private final UserOrIpKeyResolver userOrIpKeyResolver = new UserOrIpKeyResolver(userKeyResolver, ipKeyResolver);
    private final NormalizedLoginEmailKeyResolver emailKeyResolver =
            new NormalizedLoginEmailKeyResolver(JsonMapper.builder().build());

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void clientIpResolverNormalizesIpv6LoopbackAndBlankFallback() {
        MockHttpServletRequest ipv6 = new MockHttpServletRequest();
        ipv6.setRemoteAddr("0:0:0:0:0:0:0:1");
        assertThat(clientIpResolver.resolve(ipv6)).isEqualTo("127.0.0.1");

        MockHttpServletRequest shortIpv6 = new MockHttpServletRequest();
        shortIpv6.setRemoteAddr("::1");
        assertThat(clientIpResolver.resolve(shortIpv6)).isEqualTo("127.0.0.1");

        MockHttpServletRequest blank = new MockHttpServletRequest();
        blank.setRemoteAddr("  ");
        assertThat(clientIpResolver.resolve(blank)).isEqualTo("unknown");
    }

    @Test
    void userOrIpKeyResolverPrefersAuthenticatedUserThenFallsBackToIp() throws Exception {
        HandlerMethod handler = dummyHandler();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.10");

        assertThat(userKeyResolver.resolveKey(request, handler, null)).isEmpty();
        assertThat(userOrIpKeyResolver.resolveKey(request, handler, null)).contains("ip:203.0.113.10");

        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setEmail("alice@example.com");
        user.setPasswordHash("hash");
        user.setFullName("Alice");
        user.setRole(Role.CANDIDATE);
        user.setEnabled(true);
        UserPrincipal principal = new UserPrincipal(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        assertThat(userKeyResolver.resolveKey(request, handler, null)).contains("user:" + userId);
        assertThat(userOrIpKeyResolver.resolveKey(request, handler, null)).contains("user:" + userId);
    }

    @Test
    void normalizedLoginEmailResolverHashesNormalizedEmailAndSkipsMalformedOrOversized() throws Exception {
        HandlerMethod handler = dummyHandler();
        MockHttpServletRequest req1 = new MockHttpServletRequest();
        req1.setAttribute(
                LoginBodyCachingFilter.CACHED_BODY_ATTR,
                "{\"email\":\"  Alice@Example.COM \",\"password\":\"secret\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletRequest req2 = new MockHttpServletRequest();
        req2.setAttribute(
                LoginBodyCachingFilter.CACHED_BODY_ATTR,
                "{\"email\":\"alice@example.com\",\"password\":\"other\"}".getBytes(StandardCharsets.UTF_8));

        Optional<String> key1 = emailKeyResolver.resolveKey(req1, handler, null);
        Optional<String> key2 = emailKeyResolver.resolveKey(req2, handler, null);

        assertThat(key1).isPresent().isEqualTo(key2);
        assertThat(key1.get())
                .startsWith("email:")
                .hasSize("email:".length() + 64)
                .doesNotContain("alice")
                .doesNotContain("example.com");

        MockHttpServletRequest malformed = new MockHttpServletRequest();
        malformed.setAttribute(
                LoginBodyCachingFilter.CACHED_BODY_ATTR,
                "{bad-json".getBytes(StandardCharsets.UTF_8));
        assertThat(emailKeyResolver.resolveKey(malformed, handler, null)).isEmpty();

        MockHttpServletRequest oversized = new MockHttpServletRequest();
        oversized.setAttribute(LoginBodyCachingFilter.BODY_TOO_LARGE_ATTR, Boolean.TRUE);
        assertThat(emailKeyResolver.resolveKey(oversized, handler, null)).isEmpty();
    }

    private HandlerMethod dummyHandler() throws NoSuchMethodException {
        return new HandlerMethod(this, getClass().getDeclaredMethod("dummyTarget"));
    }

    @SuppressWarnings("unused")
    private void dummyTarget() {
    }
}
