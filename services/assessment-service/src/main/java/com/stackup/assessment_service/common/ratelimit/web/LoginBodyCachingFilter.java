package com.stackup.assessment_service.common.ratelimit.web;

import com.stackup.assessment_service.common.ratelimit.resolver.NormalizedLoginEmailKeyResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.SequenceInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Caches up to {@value #MAX_CACHED_BYTES} bytes of auth JSON bodies
 * ({@code /auth/login}, {@code /auth/forgot-password}, {@code /auth/resend-verification})
 * so {@link NormalizedLoginEmailKeyResolver} can inspect the normalized email before
 * controller deserialization without risking unbounded memory allocation.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class LoginBodyCachingFilter extends OncePerRequestFilter {

    public static final int MAX_CACHED_BYTES = 4096;
    public static final String CACHED_BODY_ATTR = LoginBodyCachingFilter.class.getName() + ".CACHED_BODY";
    public static final String BODY_TOO_LARGE_ATTR = LoginBodyCachingFilter.class.getName() + ".BODY_TOO_LARGE";
    private static final Set<String> CACHED_PATHS = Set.of(
            "/auth/login",
            "/auth/forgot-password",
            "/auth/resend-verification");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String servletPath = request.getServletPath();
        String uri = request.getRequestURI();
        if (CACHED_PATHS.contains(servletPath)) {
            return false;
        }
        return uri == null || CACHED_PATHS.stream().noneMatch(uri::endsWith);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        long declaredLength = request.getContentLengthLong();
        if (declaredLength > MAX_CACHED_BYTES) {
            request.setAttribute(BODY_TOO_LARGE_ATTR, Boolean.TRUE);
            filterChain.doFilter(request, response);
            return;
        }

        byte[] probe = readUpToLimit(request.getInputStream(), MAX_CACHED_BYTES + 1);
        if (probe.length > MAX_CACHED_BYTES) {
            request.setAttribute(BODY_TOO_LARGE_ATTR, Boolean.TRUE);
            HttpServletRequest passthrough = new PrefixReplayRequestWrapper(request, probe);
            filterChain.doFilter(passthrough, response);
            return;
        }

        request.setAttribute(CACHED_BODY_ATTR, probe);
        HttpServletRequest cachedRequest = new CachedBodyRequestWrapper(request, probe);
        filterChain.doFilter(cachedRequest, response);
    }

    private byte[] readUpToLimit(InputStream inputStream, int maxBytes) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(Math.min(maxBytes, 512));
        byte[] chunk = new byte[1024];
        int remaining = maxBytes;
        while (remaining > 0) {
            int read = inputStream.read(chunk, 0, Math.min(chunk.length, remaining));
            if (read == -1) {
                break;
            }
            buffer.write(chunk, 0, read);
            remaining -= read;
        }
        return buffer.toByteArray();
    }

    private static Charset resolveCharset(HttpServletRequest request) {
        String encoding = request.getCharacterEncoding();
        if (encoding == null || encoding.isBlank()) {
            return StandardCharsets.UTF_8;
        }
        try {
            return Charset.forName(encoding);
        } catch (IllegalArgumentException ex) {
            return StandardCharsets.UTF_8;
        }
    }

    private static final class CachedBodyRequestWrapper extends HttpServletRequestWrapper {

        private final byte[] body;

        private CachedBodyRequestWrapper(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            return new DelegatingServletInputStream(new ByteArrayInputStream(body));
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), resolveCharset(this)));
        }
    }

    private static final class PrefixReplayRequestWrapper extends HttpServletRequestWrapper {

        private final byte[] prefix;
        private boolean streamOpened;

        private PrefixReplayRequestWrapper(HttpServletRequest request, byte[] prefix) {
            super(request);
            this.prefix = prefix;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (streamOpened) {
                throw new IllegalStateException("Oversized request stream cannot be read multiple times");
            }
            streamOpened = true;
            InputStream combined = new SequenceInputStream(
                    new ByteArrayInputStream(prefix),
                    super.getInputStream());
            return new DelegatingServletInputStream(combined);
        }

        @Override
        public BufferedReader getReader() throws IOException {
            return new BufferedReader(new InputStreamReader(getInputStream(), resolveCharset(this)));
        }
    }

    private static final class DelegatingServletInputStream extends ServletInputStream {

        private final InputStream delegate;
        private boolean finished;

        private DelegatingServletInputStream(InputStream delegate) {
            this.delegate = delegate;
        }

        @Override
        public int read() throws IOException {
            int b = delegate.read();
            if (b == -1) {
                finished = true;
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int read = delegate.read(b, off, len);
            if (read == -1) {
                finished = true;
            }
            return read;
        }

        @Override
        public boolean isFinished() {
            return finished;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            throw new UnsupportedOperationException("Async read listener is not supported");
        }
    }
}
