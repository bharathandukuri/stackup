package com.stackup.assessment_service.media.service;

import com.stackup.assessment_service.media.config.MediaProperties;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageValidationServiceTest {

    private final MediaProperties properties = new MediaProperties(
            "./.data/media-test",
            "/api/media",
            DataSize.ofMegabytes(5),
            4096,
            4096,
            10_000_000L,
            Duration.ofHours(1),
            "0 0 * * * *");

    private final ImageValidationService service = new ImageValidationService(properties);

    @Test
    void validatesPngJpegGifAndAllWebpVariants() {
        ValidatedImage png = service.validate(validPng(320, 240), "../../evil/path/chart.png", "image/png");
        assertThat(png.contentType()).isEqualTo("image/png");
        assertThat(png.extension()).isEqualTo("png");
        assertThat(png.width()).isEqualTo(320);
        assertThat(png.height()).isEqualTo(240);
        assertThat(png.originalFilename()).isEqualTo("chart.png");
        assertThat(png.sha256Hash()).hasSize(64);

        ValidatedImage jpeg = service.validate(validJpeg(640, 480), "photo.jpg", "image/jpeg");
        assertThat(jpeg.contentType()).isEqualTo("image/jpeg");
        assertThat(jpeg.extension()).isEqualTo("jpg");
        assertThat(jpeg.width()).isEqualTo(640);
        assertThat(jpeg.height()).isEqualTo(480);

        ValidatedImage gif = service.validate(validGif(120, 90), "anim.gif", "image/gif");
        assertThat(gif.contentType()).isEqualTo("image/gif");
        assertThat(gif.extension()).isEqualTo("gif");
        assertThat(gif.width()).isEqualTo(120);
        assertThat(gif.height()).isEqualTo(90);

        ValidatedImage webpVp8 = service.validate(validWebpVp8(800, 600), "lossy.webp", "image/webp");
        assertThat(webpVp8.contentType()).isEqualTo("image/webp");
        assertThat(webpVp8.extension()).isEqualTo("webp");
        assertThat(webpVp8.width()).isEqualTo(800);
        assertThat(webpVp8.height()).isEqualTo(600);

        ValidatedImage webpVp8L = service.validate(validWebpVp8L(512, 256), "lossless.webp", null);
        assertThat(webpVp8L.contentType()).isEqualTo("image/webp");
        assertThat(webpVp8L.width()).isEqualTo(512);
        assertThat(webpVp8L.height()).isEqualTo(256);

        ValidatedImage webpVp8X = service.validate(validWebpVp8X(1024, 768), "extended.webp", "application/octet-stream");
        assertThat(webpVp8X.contentType()).isEqualTo("image/webp");
        assertThat(webpVp8X.width()).isEqualTo(1024);
        assertThat(webpVp8X.height()).isEqualTo(768);
    }

    @Test
    void rejectsSvgHtmlOversizedDimensionsTruncatedDataAndSpoofedContentType() {
        byte[] svgBytes = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"
                .getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> service.validate(new byte[0], "empty.png", "image/png"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("empty");

        assertThatThrownBy(() -> service.validate(svgBytes, "xss.svg", "image/svg+xml"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported image content type");

        assertThatThrownBy(() -> service.validate(svgBytes, "xss.png", "application/octet-stream"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported or invalid image format");

        assertThatThrownBy(() -> service.validate(validPng(5000, 100), "wide.png", "image/png"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dimensions exceed");

        // 4000 x 3000 = 12,000,000 pixels > maxImagePixels (10,000,000), though each dimension <= 4096
        assertThatThrownBy(() -> service.validate(validPng(4000, 3000), "bomb.png", "image/png"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("pixel count exceeds");

        // Content type mismatch
        assertThatThrownBy(() -> service.validate(validJpeg(10, 10), "fake.png", "image/png"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not match declared content type");

        // Oversized payload
        ImageValidationService tinyLimitService = new ImageValidationService(new MediaProperties(
                "./.data/media-test",
                "/api/media",
                DataSize.ofBytes(16),
                4096,
                4096,
                10_000_000L,
                Duration.ofHours(1),
                "0 0 * * * *"));
        assertThatThrownBy(() -> tinyLimitService.validate(validPng(10, 10), "big.png", "image/png"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds maximum allowed size");

        // Corrupted WebP chunk
        byte[] corruptWebp = validWebpVp8X(100, 100);
        corruptWebp[16] = 0x7F; // overflow chunkSize beyond array length
        assertThatThrownBy(() -> service.validate(corruptWebp, "bad.webp", "image/webp"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static byte[] validPng(int width, int height) {
        return new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D,
                'I', 'H', 'D', 'R',
                (byte) (width >>> 24), (byte) (width >>> 16), (byte) (width >>> 8), (byte) width,
                (byte) (height >>> 24), (byte) (height >>> 16), (byte) (height >>> 8), (byte) height,
                8, 2, 0, 0, 0
        };
    }

    static byte[] validJpeg(int width, int height) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF);
        out.write(0xD8);
        // SOF0 marker
        out.write(0xFF);
        out.write(0xC0);
        out.write(0x00);
        out.write(0x0B);
        out.write(0x08);
        out.write((height >>> 8) & 0xFF);
        out.write(height & 0xFF);
        out.write((width >>> 8) & 0xFF);
        out.write(width & 0xFF);
        out.write(0x01);
        out.write(0x01);
        out.write(0x11);
        out.write(0x00);
        out.write(0xFF);
        out.write(0xD9);
        return out.toByteArray();
    }

    static byte[] validGif(int width, int height) {
        return new byte[]{
                'G', 'I', 'F', '8', '9', 'a',
                (byte) (width & 0xFF), (byte) ((width >>> 8) & 0xFF),
                (byte) (height & 0xFF), (byte) ((height >>> 8) & 0xFF),
                0x00, 0x00, 0x00
        };
    }

    static byte[] validWebpVp8(int width, int height) {
        return new byte[]{
                'R', 'I', 'F', 'F', 22, 0, 0, 0, 'W', 'E', 'B', 'P',
                'V', 'P', '8', ' ', 10, 0, 0, 0,
                0x00, 0x00, 0x00,
                (byte) 0x9D, 0x01, 0x2A,
                (byte) (width & 0xFF), (byte) ((width >>> 8) & 0x3F),
                (byte) (height & 0xFF), (byte) ((height >>> 8) & 0x3F)
        };
    }

    static byte[] validWebpVp8L(int width, int height) {
        int packed = ((width - 1) & 0x3FFF) | (((height - 1) & 0x3FFF) << 14);
        return new byte[]{
                'R', 'I', 'F', 'F', 18, 0, 0, 0, 'W', 'E', 'B', 'P',
                'V', 'P', '8', 'L', 5, 0, 0, 0,
                0x2F,
                (byte) (packed & 0xFF),
                (byte) ((packed >>> 8) & 0xFF),
                (byte) ((packed >>> 16) & 0xFF),
                (byte) ((packed >>> 24) & 0xFF),
                0x00 // RIFF padding byte for odd chunk size 5
        };
    }

    static byte[] validWebpVp8X(int width, int height) {
        int wMinus1 = width - 1;
        int hMinus1 = height - 1;
        return new byte[]{
                'R', 'I', 'F', 'F', 22, 0, 0, 0, 'W', 'E', 'B', 'P',
                'V', 'P', '8', 'X', 10, 0, 0, 0,
                0x00, 0x00, 0x00, 0x00,
                (byte) (wMinus1 & 0xFF), (byte) ((wMinus1 >>> 8) & 0xFF), (byte) ((wMinus1 >>> 16) & 0xFF),
                (byte) (hMinus1 & 0xFF), (byte) ((hMinus1 >>> 8) & 0xFF), (byte) ((hMinus1 >>> 16) & 0xFF)
        };
    }
}
