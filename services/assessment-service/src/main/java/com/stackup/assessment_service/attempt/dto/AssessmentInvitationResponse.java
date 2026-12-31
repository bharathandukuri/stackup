package com.stackup.assessment_service.attempt.dto;

import com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus;

import java.time.Instant;
import java.util.UUID;

public record AssessmentInvitationResponse(
        UUID id,
        UUID assessmentId,
        String email,
        UUID userId,
        String userFullName,
        Boolean userEmailVerified,
        InvitationDeliveryStatus deliveryStatus,
        String lastDeliveryError,
        Instant invitedAt,
        Instant lastSentAt,
        Instant revokedAt,
        boolean revoked,
        boolean canRevoke,
        String attemptStatus) {
}
