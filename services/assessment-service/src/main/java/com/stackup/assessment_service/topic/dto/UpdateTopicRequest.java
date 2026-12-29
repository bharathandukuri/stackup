package com.stackup.assessment_service.topic.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record UpdateTopicRequest(
        @NotBlank(message = "Topic name is required")
        @Size(max = 100, message = "Topic name must be at most 100 characters")
        String name,

        @Size(max = 120, message = "Topic slug must be at most 120 characters")
        @Pattern(
                regexp = "^$|^[a-z0-9]+(?:-[a-z0-9]+)*$",
                message = "Slug may contain only lowercase letters, numbers, and hyphens")
        String slug,

        @Size(max = 500, message = "Description must be at most 500 characters")
        String description,

        UUID parentId,

        @Min(value = 0, message = "Display order must be zero or positive")
        Integer displayOrder,

        @NotNull(message = "Lock version is required")
        @Min(value = 0, message = "Lock version must be zero or positive")
        Long lockVersion
) {
}
