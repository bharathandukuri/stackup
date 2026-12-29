package com.stackup.assessment_service.media.service;

import com.stackup.assessment_service.media.config.MediaProperties;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class ImageValidationService {

    private static final byte[] PNG_MAGIC = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private final MediaProperties mediaProperties;

    public ImageValidationService(MediaProperties mediaProperties) {
        this.mediaProperties = mediaProperties;
    }

    public ValidatedImage validate(byte[] bytes, String originalFilename, String declaredContentType) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Image file cannot be empty");
        }
        long maxBytes = mediaProperties.maxFileSize().toBytes();
        if (bytes.length > maxBytes) {
            throw new IllegalArgumentException(
                    "Image file exceeds maximum allowed size of " + maxBytes + " bytes");
        }

        validateDeclaredContentType(declaredContentType);

        DetectedImage detected = detectFormatAndDimensions(bytes);
        validateMatchesDeclaredContentType(detected.contentType(), declaredContentType);
        validateDimensions(detected.width(), detected.height());

        String sha256 = sha256Hex(bytes);
        String sanitizedFilename = sanitizeFilename(originalFilename);

        return new ValidatedImage(
                bytes,
                sha256,
                detected.contentType(),
                detected.extension(),
                bytes.length,
                sanitizedFilename,
                detected.width(),
                detected.height());
    }

    private void validateDeclaredContentType(String declaredContentType) {
        if (declaredContentType == null || declaredContentType.isBlank()) {
            return;
        }
        String normalized = normalizeMime(declaredContentType);
        if ("application/octet-stream".equals(normalized)) {
            return;
        }
        if (!normalized.startsWith("image/") || normalized.contains("svg")) {
            throw new IllegalArgumentException("Unsupported image content type: " + declaredContentType);
        }
    }

    private void validateMatchesDeclaredContentType(String detectedContentType, String declaredContentType) {
        if (declaredContentType == null || declaredContentType.isBlank()) {
            return;
        }
        String normalized = normalizeMime(declaredContentType);
        if ("application/octet-stream".equals(normalized)) {
            return;
        }
        if ("image/jpg".equals(normalized)) {
            normalized = "image/jpeg";
        }
        if (!detectedContentType.equals(normalized)) {
            throw new IllegalArgumentException(
                    "Image content does not match declared content type: " + declaredContentType);
        }
    }

    private void validateDimensions(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Image dimensions must be positive");
        }
        if (width > mediaProperties.maxImageWidth() || height > mediaProperties.maxImageHeight()) {
            throw new IllegalArgumentException(
                    "Image dimensions exceed maximum allowed "
                            + mediaProperties.maxImageWidth() + "x" + mediaProperties.maxImageHeight());
        }
        long pixels = (long) width * (long) height;
        if (pixels > mediaProperties.maxImagePixels()) {
            throw new IllegalArgumentException(
                    "Image pixel count exceeds maximum allowed " + mediaProperties.maxImagePixels());
        }
    }

    private DetectedImage detectFormatAndDimensions(byte[] bytes) {
        if (startsWith(bytes, PNG_MAGIC)) {
            return parsePng(bytes);
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) {
            return parseJpeg(bytes);
        }
        if (isGif(bytes)) {
            return parseGif(bytes);
        }
        if (isWebP(bytes)) {
            return parseWebP(bytes);
        }
        throw new IllegalArgumentException("Unsupported or invalid image format. Allowed: PNG, JPEG, GIF, WebP");
    }

    private DetectedImage parsePng(byte[] bytes) {
        if (bytes.length < 24) {
            throw new IllegalArgumentException("Invalid or truncated PNG image");
        }
        int ihdrLength = be32(bytes, 8);
        String chunkType = ascii(bytes, 12, 4);
        if (ihdrLength != 13 || !"IHDR".equals(chunkType)) {
            throw new IllegalArgumentException("Invalid PNG header");
        }
        int width = be32(bytes, 16);
        int height = be32(bytes, 20);
        return new DetectedImage("image/png", "png", width, height);
    }

    private DetectedImage parseGif(byte[] bytes) {
        if (bytes.length < 10) {
            throw new IllegalArgumentException("Invalid or truncated GIF image");
        }
        int width = le16(bytes, 6);
        int height = le16(bytes, 8);
        return new DetectedImage("image/gif", "gif", width, height);
    }

    private DetectedImage parseJpeg(byte[] bytes) {
        int pos = 2;
        while (pos < bytes.length) {
            while (pos < bytes.length && (bytes[pos] & 0xFF) != 0xFF) {
                pos++;
            }
            while (pos < bytes.length && (bytes[pos] & 0xFF) == 0xFF) {
                pos++;
            }
            if (pos >= bytes.length) {
                break;
            }
            int marker = bytes[pos] & 0xFF;
            pos++;

            if (marker == 0x00 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD8)) {
                continue;
            }
            if (marker == 0xD9 || marker == 0xDA) {
                break;
            }
            if (pos + 2 > bytes.length) {
                break;
            }
            int segmentLength = be16(bytes, pos);
            if (segmentLength < 2 || pos + segmentLength > bytes.length) {
                throw new IllegalArgumentException("Invalid or truncated JPEG segment");
            }
            if (isJpegSofMarker(marker)) {
                if (segmentLength < 7) {
                    throw new IllegalArgumentException("Invalid JPEG frame header");
                }
                int height = be16(bytes, pos + 3);
                int width = be16(bytes, pos + 5);
                return new DetectedImage("image/jpeg", "jpg", width, height);
            }
            pos += segmentLength;
        }
        throw new IllegalArgumentException("Invalid JPEG image: missing frame header");
    }

    private DetectedImage parseWebP(byte[] bytes) {
        if (bytes.length < 20) {
            throw new IllegalArgumentException("Invalid or truncated WebP image");
        }
        int pos = 12;
        while (pos + 8 <= bytes.length) {
            String fourCc = ascii(bytes, pos, 4);
            long chunkSize = Integer.toUnsignedLong(le32(bytes, pos + 4));
            int dataOffset = pos + 8;
            if (chunkSize > bytes.length - dataOffset) {
                throw new IllegalArgumentException("Invalid or truncated WebP chunk");
            }

            if ("VP8 ".equals(fourCc)) {
                if (chunkSize < 10) {
                    throw new IllegalArgumentException("Invalid VP8 WebP chunk");
                }
                if ((bytes[dataOffset + 3] & 0xFF) != 0x9D
                        || (bytes[dataOffset + 4] & 0xFF) != 0x01
                        || (bytes[dataOffset + 5] & 0xFF) != 0x2A) {
                    throw new IllegalArgumentException("Invalid VP8 WebP frame signature");
                }
                int width = le16(bytes, dataOffset + 6) & 0x3FFF;
                int height = le16(bytes, dataOffset + 8) & 0x3FFF;
                return new DetectedImage("image/webp", "webp", width, height);
            }

            if ("VP8L".equals(fourCc)) {
                if (chunkSize < 5 || (bytes[dataOffset] & 0xFF) != 0x2F) {
                    throw new IllegalArgumentException("Invalid VP8L WebP header");
                }
                int packed = le32(bytes, dataOffset + 1);
                int width = (packed & 0x3FFF) + 1;
                int height = ((packed >>> 14) & 0x3FFF) + 1;
                return new DetectedImage("image/webp", "webp", width, height);
            }

            if ("VP8X".equals(fourCc)) {
                if (chunkSize < 10) {
                    throw new IllegalArgumentException("Invalid VP8X WebP header");
                }
                int width = le24(bytes, dataOffset + 4) + 1;
                int height = le24(bytes, dataOffset + 7) + 1;
                return new DetectedImage("image/webp", "webp", width, height);
            }

            long paddedSize = chunkSize + (chunkSize & 1L);
            if (paddedSize > bytes.length - dataOffset) {
                break;
            }
            pos = dataOffset + (int) paddedSize;
        }
        throw new IllegalArgumentException("Invalid WebP image: missing dimension header");
    }

    private static boolean isJpegSofMarker(int marker) {
        return marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC;
    }

    private static boolean isGif(byte[] bytes) {
        if (bytes.length < 6) {
            return false;
        }
        String header = ascii(bytes, 0, 6);
        return "GIF87a".equals(header) || "GIF89a".equals(header);
    }

    private static boolean isWebP(byte[] bytes) {
        if (bytes.length < 12) {
            return false;
        }
        return "RIFF".equals(ascii(bytes, 0, 4)) && "WEBP".equals(ascii(bytes, 8, 4));
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static String normalizeMime(String mime) {
        int semi = mime.indexOf(';');
        String base = semi >= 0 ? mime.substring(0, semi) : mime;
        return base.trim().toLowerCase(Locale.ROOT);
    }

    private static String sanitizeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return null;
        }
        String normalized = originalFilename.replace('\\', '/');
        int lastSlash = normalized.lastIndexOf('/');
        String base = lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized;
        String cleaned = base.replaceAll("[\\p{Cntrl}]", "").trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        return cleaned.length() <= 255 ? cleaned : cleaned.substring(0, 255);
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 digest unavailable", ex);
        }
    }

    private static String ascii(byte[] bytes, int offset, int length) {
        return new String(bytes, offset, length, StandardCharsets.US_ASCII);
    }

    private static int be16(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }

    private static int be32(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 24)
                | ((bytes[offset + 1] & 0xFF) << 16)
                | ((bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF);
    }

    private static int le16(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8);
    }

    private static int le24(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF)
                | ((bytes[offset + 1] & 0xFF) << 8)
                | ((bytes[offset + 2] & 0xFF) << 16);
    }

    private static int le32(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF)
                | ((bytes[offset + 1] & 0xFF) << 8)
                | ((bytes[offset + 2] & 0xFF) << 16)
                | ((bytes[offset + 3] & 0xFF) << 24);
    }

    private record DetectedImage(String contentType, String extension, int width, int height) {
    }
}
