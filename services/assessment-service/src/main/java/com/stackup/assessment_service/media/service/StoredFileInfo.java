package com.stackup.assessment_service.media.service;

import java.time.Instant;
import java.util.UUID;

public record StoredFileInfo(
        UUID id,
        String sha256Hash,
        String storageKey,
        String contentType,
        long byteSize,
        String originalFilename,
        Integer width,
        Integer height,
        Instant createdAt,
        Instant lastUsedAt,
        boolean deduplicated,
        String publicUrl
) {
}
