package com.stackup.assessment_service.common.ratelimit.resolver;

import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

import java.util.Optional;

@Component
public class IpKeyResolver implements RateLimitKeyResolver {

    private final ClientIpResolver clientIpResolver;

    public IpKeyResolver(ClientIpResolver clientIpResolver) {
        this.clientIpResolver = clientIpResolver;
    }

    @Override
    public Optional<String> resolveKey(HttpServletRequest request, HandlerMethod handler, RateLimit rule) {
        return Optional.of("ip:" + clientIpResolver.resolve(request));
    }
}
