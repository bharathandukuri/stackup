package com.stackup.assessment_service.topic.service;

import java.util.UUID;

/**
 * Extension point implemented by question/assessment modules to prevent deleting
 * topics that still have dependent MCQs.
 */
public interface TopicUsageGuard {

    boolean isTopicInUse(UUID topicId);
}
