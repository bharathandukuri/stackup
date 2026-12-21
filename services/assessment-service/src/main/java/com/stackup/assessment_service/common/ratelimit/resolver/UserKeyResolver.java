package com.stackup.assessment_service.common.ratelimit.resolver;

import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

import java.util.Optional;

@Component
public class UserKeyResolver implements RateLimitKeyResolver {

    @Override
    public Optional<String> resolveKey(HttpServletRequest request, HandlerMethod handler, RateLimit rule) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal) {
            return Optional.of("user:" + principal.getId());
        }
        return Optional.empty();
    }
}
