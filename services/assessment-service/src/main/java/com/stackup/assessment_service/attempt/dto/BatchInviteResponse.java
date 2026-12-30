package com.stackup.assessment_service.attempt.dto;

import java.util.List;

public record BatchInviteResponse(
        int invitedCount,
        int reactivatedCount,
        int alreadyInvitedCount,
        int rejectedCount,
        List<AssessmentInvitationResponse> invitations,
        List<RejectedInviteItem> rejected) {

    public record RejectedInviteItem(
            String email,
            String reason) {
    }
}
