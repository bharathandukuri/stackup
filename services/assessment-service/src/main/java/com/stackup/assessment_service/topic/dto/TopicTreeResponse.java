package com.stackup.assessment_service.topic.dto;

import java.util.List;

public record TopicTreeResponse(
        List<TopicNodeResponse> roots,
        List<TopicNodeResponse> flat
) {
}
