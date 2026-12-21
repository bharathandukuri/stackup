package com.stackup.assessment_service.common.ratelimit.resolver;

import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

import java.util.Optional;

@Component
public class UserOrIpKeyResolver implements RateLimitKeyResolver {

    private final UserKeyResolver userKeyResolver;
    private final IpKeyResolver ipKeyResolver;

    public UserOrIpKeyResolver(UserKeyResolver userKeyResolver, IpKeyResolver ipKeyResolver) {
        this.userKeyResolver = userKeyResolver;
        this.ipKeyResolver = ipKeyResolver;
    }

    @Override
    public Optional<String> resolveKey(HttpServletRequest request, HandlerMethod handler, RateLimit rule) {
        return userKeyResolver.resolveKey(request, handler, rule)
                .or(() -> ipKeyResolver.resolveKey(request, handler, rule));
    }
}
