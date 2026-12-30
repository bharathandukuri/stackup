package com.stackup.assessment_service.assessment.service;

import com.stackup.assessment_service.assessment.repository.AssessmentQuestionRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.mcq.service.McqUsageGuard;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.UUID;

@Service
public class AssessmentMcqUsageGuard implements McqUsageGuard {

    private final AssessmentQuestionRepository assessmentQuestionRepository;
    private final AssessmentQuestionSnapshotRepository snapshotRepository;

    public AssessmentMcqUsageGuard(
            AssessmentQuestionRepository assessmentQuestionRepository,
            AssessmentQuestionSnapshotRepository snapshotRepository) {
        this.assessmentQuestionRepository = assessmentQuestionRepository;
        this.snapshotRepository = snapshotRepository;
    }

    @Override
    public boolean isUsedInPublishedAssessment(UUID mcqId) {
        return snapshotRepository.existsPublishedBySourceMcqId(mcqId);
    }

    @Override
    public boolean isUsedInAnyAssessment(UUID mcqId) {
        return assessmentQuestionRepository.existsByMcqId(mcqId)
                || snapshotRepository.existsBySourceMcqId(mcqId);
    }

    @Override
    public boolean isAnyUsedInAssessment(Collection<UUID> mcqIds) {
        if (mcqIds == null || mcqIds.isEmpty()) {
            return false;
        }
        return assessmentQuestionRepository.existsByMcqIdIn(mcqIds)
                || snapshotRepository.existsBySourceMcqIdIn(mcqIds);
    }
}
