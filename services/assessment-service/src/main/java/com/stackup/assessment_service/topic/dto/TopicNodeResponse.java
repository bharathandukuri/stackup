package com.stackup.assessment_service.topic.dto;

import com.stackup.assessment_service.topic.model.Topic;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TopicNodeResponse(
        UUID id,
        String name,
        String slug,
        String description,
        UUID parentId,
        int depth,
        int displayOrder,
        long lockVersion,
        UUID createdBy,
        Instant createdAt,
        Instant updatedAt,
        List<TopicNodeResponse> children
) {
    public static TopicNodeResponse from(Topic topic, List<TopicNodeResponse> children) {
        return new TopicNodeResponse(
                topic.getId(),
                topic.getName(),
                topic.getSlug(),
                topic.getDescription(),
                topic.getParentId(),
                topic.getDepth(),
                topic.getDisplayOrder(),
                topic.getLockVersion(),
                topic.getCreatedBy(),
                topic.getCreatedAt(),
                topic.getUpdatedAt(),
                children != null ? List.copyOf(children) : List.of());
    }

    public static TopicNodeResponse leaf(Topic topic) {
        return from(topic, List.of());
    }
}
