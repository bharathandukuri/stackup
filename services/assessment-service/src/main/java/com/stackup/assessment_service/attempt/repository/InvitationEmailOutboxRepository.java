package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.model.InvitationEmailOutbox;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface InvitationEmailOutboxRepository
        extends JpaRepository<InvitationEmailOutbox, UUID>, InvitationEmailOutboxRepositoryCustom {

    List<InvitationEmailOutbox> findByInvitationIdOrderByCreatedAtDesc(UUID invitationId);

    List<InvitationEmailOutbox> findByAssessmentIdOrderByCreatedAtAsc(UUID assessmentId);
}
