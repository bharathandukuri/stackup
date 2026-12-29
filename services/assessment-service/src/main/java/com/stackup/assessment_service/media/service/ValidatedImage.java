package com.stackup.assessment_service.media.service;

public record ValidatedImage(
        byte[] bytes,
        String sha256Hash,
        String contentType,
        String extension,
        long byteSize,
        String originalFilename,
        int width,
        int height
) {
}
