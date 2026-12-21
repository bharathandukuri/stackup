package com.stackup.assessment_service.security;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private FilterChain filterChain;

    @InjectMocks
    private JwtAuthenticationFilter filter;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void skipsWhenAuthorizationHeaderMissingOrNotBearer() throws Exception {
        MockHttpServletRequest missing = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(missing, response, filterChain);

        MockHttpServletRequest basic = new MockHttpServletRequest();
        basic.addHeader(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz");
        filter.doFilter(basic, response, filterChain);

        MockHttpServletRequest blankBearer = new MockHttpServletRequest();
        blankBearer.addHeader(HttpHeaders.AUTHORIZATION, "Bearer   ");
        filter.doFilter(blankBearer, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verifyNoInteractions(jwtService, userRepository);
    }

    @Test
    void authenticatesEnabledUserWhenTokenValid() throws Exception {
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setEmail("alice@example.com");
        user.setFullName("Alice");
        user.setPasswordHash("hash");
        user.setRole(Role.ADMIN);
        user.setEnabled(true);
        user.setEmailVerified(true);

        when(jwtService.parseAccessToken("valid.jwt.token"))
                .thenReturn(new JwtService.JwtClaims(userId, "alice@example.com", Role.ADMIN));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer valid.jwt.token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        var authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getPrincipal()).isInstanceOf(UserPrincipal.class);
        assertThat(authentication.getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_ADMIN");
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void leavesUnauthenticatedWhenUserDisabledOrUnverified() throws Exception {
        UUID userId = UUID.randomUUID();
        User disabledUser = new User();
        disabledUser.setId(userId);
        disabledUser.setEmail("disabled@example.com");
        disabledUser.setRole(Role.CANDIDATE);
        disabledUser.setEnabled(false);
        disabledUser.setEmailVerified(true);

        when(jwtService.parseAccessToken("valid.jwt"))
                .thenReturn(new JwtService.JwtClaims(userId, "disabled@example.com", Role.CANDIDATE));
        when(userRepository.findById(userId)).thenReturn(Optional.of(disabledUser));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer valid.jwt");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        disabledUser.setEnabled(true);
        disabledUser.setEmailVerified(false);
        filter.doFilter(request, response, filterChain);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain, org.mockito.Mockito.times(2)).doFilter(request, response);
    }

    @Test
    void clearsContextAndContinuesWhenJwtInvalid() throws Exception {
        when(jwtService.parseAccessToken("tampered.jwt"))
                .thenThrow(new JwtException("invalid signature"));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer tampered.jwt");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void skipsWhenAuthenticationAlreadyPresent() throws Exception {
        var existingAuth = new UsernamePasswordAuthenticationToken("existing", null, List.of());
        SecurityContextHolder.getContext().setAuthentication(existingAuth);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer ignored.jwt");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(existingAuth);
        verifyNoInteractions(jwtService, userRepository);
    }
}
