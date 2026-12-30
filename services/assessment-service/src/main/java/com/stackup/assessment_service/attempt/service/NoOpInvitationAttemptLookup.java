package com.stackup.assessment_service.attempt.service;

import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class NoOpInvitationAttemptLookup implements InvitationAttemptLookup {

    @Override
    public boolean hasAttempt(UUID assessmentId, String email) {
        return false;
    }

    @Override
    public boolean isStopped(UUID assessmentId) {
        return false;
    }
}
