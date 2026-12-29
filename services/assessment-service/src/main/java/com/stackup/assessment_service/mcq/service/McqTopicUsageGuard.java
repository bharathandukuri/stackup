package com.stackup.assessment_service.mcq.service;

import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.topic.service.TopicUsageGuard;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class McqTopicUsageGuard implements TopicUsageGuard {

    private final McqRepository mcqRepository;

    public McqTopicUsageGuard(McqRepository mcqRepository) {
        this.mcqRepository = mcqRepository;
    }

    @Override
    public boolean isTopicInUse(UUID topicId) {
        return mcqRepository.existsByTopicId(topicId);
    }
}
