package com.stackup.assessment_service.media.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.UUID;

@Validated
@ConfigurationProperties(prefix = "app.media")
public record MediaProperties(
        @NotBlank String storageDir,
        @NotBlank String publicUrlPrefix,
        @NotNull DataSize maxFileSize,
        @Min(1) int maxImageWidth,
        @Min(1) int maxImageHeight,
        @Min(1) long maxImagePixels,
        @NotNull Duration orphanGracePeriod,
        @NotBlank String cleanupCron,
        boolean strayFileCleanupDryRun
) {

    @ConstructorBinding
    public MediaProperties {
    }

    public MediaProperties(
            String storageDir,
            String publicUrlPrefix,
            DataSize maxFileSize,
            int maxImageWidth,
            int maxImageHeight,
            long maxImagePixels,
            Duration orphanGracePeriod,
            String cleanupCron) {
        this(
                storageDir,
                publicUrlPrefix,
                maxFileSize,
                maxImageWidth,
                maxImageHeight,
                maxImagePixels,
                orphanGracePeriod,
                cleanupCron,
                true);
    }

    public String buildPublicUrl(UUID fileId) {
        String prefix = publicUrlPrefix.endsWith("/")
                ? publicUrlPrefix.substring(0, publicUrlPrefix.length() - 1)
                : publicUrlPrefix;
        return prefix + "/" + fileId;
    }
}
