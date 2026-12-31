package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.attempt.repository.AttemptRepository;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.UUID;

@Service
public class InvitationAttemptLookupImpl implements InvitationAttemptLookup {

    private final AttemptRepository attemptRepository;
    private final AssessmentRepository assessmentRepository;

    public InvitationAttemptLookupImpl(
            AttemptRepository attemptRepository,
            AssessmentRepository assessmentRepository) {
        this.attemptRepository = attemptRepository;
        this.assessmentRepository = assessmentRepository;
    }

    @Override
    public boolean hasAttempt(UUID assessmentId, String email) {
        if (email == null) {
            return false;
        }
        return attemptRepository.existsNonResetByAssessmentIdAndLowerEmail(
                assessmentId,
                email.trim().toLowerCase(Locale.ROOT));
    }

    @Override
    public boolean isStopped(UUID assessmentId) {
        return assessmentRepository.existsByIdAndStoppedAtIsNotNull(assessmentId);
    }
}
