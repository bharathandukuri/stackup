package com.stackup.assessment_service.common.ratelimit.resolver;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/**
 * Extracts and normalizes the client IP address from the servlet request.
 * Relies on Tomcat {@code RemoteIpValve} or Spring's forwarded-header handling
 * when running behind trusted reverse proxies.
 */
@Component
public class ClientIpResolver {

    public String resolve(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remoteAddr = request.getRemoteAddr();
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return "unknown";
        }
        String trimmed = remoteAddr.trim();
        if ("0:0:0:0:0:0:0:1".equals(trimmed) || "::1".equals(trimmed)) {
            return "127.0.0.1";
        }
        return trimmed;
    }
}
