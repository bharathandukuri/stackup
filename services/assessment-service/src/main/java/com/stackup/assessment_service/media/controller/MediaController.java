package com.stackup.assessment_service.media.controller;

import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.IpKeyResolver;
import com.stackup.assessment_service.media.model.StoredFile;
import com.stackup.assessment_service.media.service.MediaStorageService;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@RestController
@RequestMapping("/media")
public class MediaController {

    private static final CacheControl IMMUTABLE_CACHE =
            CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable();

    private final MediaStorageService mediaStorageService;

    public MediaController(MediaStorageService mediaStorageService) {
        this.mediaStorageService = mediaStorageService;
    }

    @GetMapping("/{id}")
    @RateLimit(
            name = "media-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 120,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 120,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = IpKeyResolver.class)
    public ResponseEntity<Resource> getMedia(
            @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        StoredFile storedFile = mediaStorageService.getStoredFileOrThrow(id);
        String quotedETag = "\"" + storedFile.getSha256Hash() + "\"";

        if (matchesETag(ifNoneMatch, quotedETag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .cacheControl(IMMUTABLE_CACHE)
                    .eTag(quotedETag)
                    .header("X-Content-Type-Options", "nosniff")
                    .build();
        }

        Resource resource = mediaStorageService.loadResourceOrThrow(storedFile);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(storedFile.getContentType()))
                .contentLength(storedFile.getByteSize())
                .cacheControl(IMMUTABLE_CACHE)
                .eTag(quotedETag)
                .header("X-Content-Type-Options", "nosniff")
                .body(resource);
    }

    private static boolean matchesETag(String ifNoneMatch, String quotedETag) {
        if (ifNoneMatch == null || ifNoneMatch.isBlank()) {
            return false;
        }
        String trimmed = ifNoneMatch.trim();
        if ("*".equals(trimmed)) {
            return true;
        }
        for (String candidate : trimmed.split(",")) {
            String token = candidate.trim();
            if (token.startsWith("W/")) {
                token = token.substring(2).trim();
            }
            if (quotedETag.equals(token)) {
                return true;
            }
        }
        return false;
    }
}
