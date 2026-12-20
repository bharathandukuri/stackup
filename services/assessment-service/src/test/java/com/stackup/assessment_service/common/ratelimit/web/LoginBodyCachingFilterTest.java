package com.stackup.assessment_service.common.ratelimit.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class LoginBodyCachingFilterTest {

    private final LoginBodyCachingFilter cachingFilter = new LoginBodyCachingFilter();

    @Test
    void cachesLoginBodiesUpTo4KbAndSkipsKnownOversizedContentLength() throws Exception {
        MockHttpServletRequest smallReq = new MockHttpServletRequest("POST", "/auth/login");
        smallReq.setServletPath("/auth/login");
        byte[] smallBytes = "{\"email\":\"a@b.com\",\"password\":\"12345678\"}".getBytes(StandardCharsets.UTF_8);
        smallReq.setContent(smallBytes);

        byte[][] replayed = new byte[1][];
        cachingFilter.doFilter(smallReq, new MockHttpServletResponse(), (req, res) -> {
            replayed[0] = req.getInputStream().readAllBytes();
        });
        assertThat(smallReq.getAttribute(LoginBodyCachingFilter.CACHED_BODY_ATTR)).isEqualTo(smallBytes);
        assertThat(replayed[0]).isEqualTo(smallBytes);

        MockHttpServletRequest knownBigReq = new MockHttpServletRequest("POST", "/auth/login");
        knownBigReq.setServletPath("/auth/login");
        byte[] bigBytes = ("{\"email\":\"a@b.com\",\"pad\":\"" + "x".repeat(5000) + "\"}")
                .getBytes(StandardCharsets.UTF_8);
        knownBigReq.setContent(bigBytes);

        byte[][] knownBigReplayed = new byte[1][];
        cachingFilter.doFilter(knownBigReq, new MockHttpServletResponse(), (req, res) -> {
            knownBigReplayed[0] = req.getInputStream().readAllBytes();
        });
        assertThat(knownBigReq.getAttribute(LoginBodyCachingFilter.BODY_TOO_LARGE_ATTR)).isEqualTo(Boolean.TRUE);
        assertThat(knownBigReq.getAttribute(LoginBodyCachingFilter.CACHED_BODY_ATTR)).isNull();
        assertThat(knownBigReplayed[0]).isEqualTo(bigBytes);
    }

    @Test
    void replaysUnknownLengthOversizedChunkedStreamWithoutTruncating() throws Exception {
        byte[] chunkedBytes = ("{\"email\":\"a@b.com\",\"pad\":\"" + "y".repeat(5000) + "\"}")
                .getBytes(StandardCharsets.UTF_8);

        MockHttpServletRequest chunkedReq = new MockHttpServletRequest("POST", "/auth/login") {
            @Override
            public long getContentLengthLong() {
                return -1L;
            }
        };
        chunkedReq.setServletPath("/auth/login");
        chunkedReq.setContent(chunkedBytes);

        byte[][] chunkedReplayed = new byte[1][];
        boolean[] finishedAtBoundary = new boolean[1];
        boolean[] finishedAtEnd = new boolean[1];

        cachingFilter.doFilter(chunkedReq, new MockHttpServletResponse(), (req, res) -> {
            ServletInputStream in = req.getInputStream();
            byte[] firstChunk = in.readNBytes(LoginBodyCachingFilter.MAX_CACHED_BYTES + 1);
            finishedAtBoundary[0] = in.isFinished();
            byte[] rest = in.readAllBytes();
            finishedAtEnd[0] = in.isFinished();
            chunkedReplayed[0] = new byte[firstChunk.length + rest.length];
            System.arraycopy(firstChunk, 0, chunkedReplayed[0], 0, firstChunk.length);
            System.arraycopy(rest, 0, chunkedReplayed[0], firstChunk.length, rest.length);
        });

        assertThat(chunkedReq.getAttribute(LoginBodyCachingFilter.BODY_TOO_LARGE_ATTR)).isEqualTo(Boolean.TRUE);
        assertThat(chunkedReq.getAttribute(LoginBodyCachingFilter.CACHED_BODY_ATTR)).isNull();
        assertThat(finishedAtBoundary[0]).isFalse();
        assertThat(finishedAtEnd[0]).isTrue();
        assertThat(chunkedReplayed[0]).isEqualTo(chunkedBytes);
    }

    @Test
    void cachesForgotPasswordAndResendVerificationBodiesToo() throws Exception {
        for (String path : new String[]{"/auth/forgot-password", "/auth/resend-verification"}) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", path);
            req.setServletPath(path);
            byte[] body = "{\"email\":\"user@example.com\"}".getBytes(StandardCharsets.UTF_8);
            req.setContent(body);

            cachingFilter.doFilter(req, new MockHttpServletResponse(), (r, res) -> {});
            assertThat(req.getAttribute(LoginBodyCachingFilter.CACHED_BODY_ATTR)).isEqualTo(body);
        }
    }
}
