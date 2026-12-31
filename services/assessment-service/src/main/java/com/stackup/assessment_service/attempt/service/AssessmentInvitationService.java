package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.attempt.dto.AssessmentInvitationPageResponse;
import com.stackup.assessment_service.attempt.dto.AssessmentInvitationResponse;
import com.stackup.assessment_service.attempt.dto.BatchInviteResponse;
import com.stackup.assessment_service.attempt.dto.BatchInviteResponse.RejectedInviteItem;
import com.stackup.assessment_service.attempt.dto.ResendUnsentResponse;
import com.stackup.assessment_service.attempt.model.AssessmentInvitation;
import com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus;
import com.stackup.assessment_service.attempt.model.InvitationEmailOutbox;
import com.stackup.assessment_service.attempt.model.OutboxStatus;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.AssessmentInvitationRow;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.InvitationActiveFilter;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.InvitationFilter;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.InvitationSummaryCounts;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepositoryCustom.UnsentInvitationTarget;
import com.stackup.assessment_service.attempt.repository.InvitationEmailOutboxRepository;
import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.common.mail.config.InvitationOutboxProperties;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.repository.UserRepository;
import com.stackup.assessment_service.user.repository.UserRepository.UserEmailRoleProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class AssessmentInvitationService {

    private static final int MAX_PAGE_SIZE = 100;

    private final AssessmentRepository assessmentRepository;
    private final AssessmentInvitationRepository invitationRepository;
    private final InvitationEmailOutboxRepository outboxRepository;
    private final UserRepository userRepository;
    private final InvitationAttemptLookup attemptLookup;
    private final InvitationOutboxProperties outboxProperties;

    public AssessmentInvitationService(
            AssessmentRepository assessmentRepository,
            AssessmentInvitationRepository invitationRepository,
            InvitationEmailOutboxRepository outboxRepository,
            UserRepository userRepository,
            InvitationAttemptLookup attemptLookup,
            InvitationOutboxProperties outboxProperties) {
        this.assessmentRepository = assessmentRepository;
        this.invitationRepository = invitationRepository;
        this.outboxRepository = outboxRepository;
        this.userRepository = userRepository;
        this.attemptLookup = attemptLookup;
        this.outboxProperties = outboxProperties;
    }

    @Transactional(readOnly = true)
    public AssessmentInvitationPageResponse listInvitations(
            UUID assessmentId,
            int page,
            int size,
            InvitationActiveFilter status,
            InvitationDeliveryStatus deliveryStatus,
            String search) {
        if (!assessmentRepository.existsById(assessmentId)) {
            throw new ResourceNotFoundException("Assessment not found");
        }

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        InvitationFilter filter = new InvitationFilter(
                status != null ? status : InvitationActiveFilter.ALL,
                deliveryStatus,
                search);

        Page<AssessmentInvitationRow> result = invitationRepository.findInvitationPage(
                assessmentId,
                filter,
                PageRequest.of(safePage, safeSize));
        InvitationSummaryCounts counts = invitationRepository.countSummaryByAssessmentId(assessmentId);

        List<AssessmentInvitationResponse> items = result.getContent().stream()
                .map(row -> {
                    boolean revoked = row.revokedAt() != null;
                    boolean hasAttempt = !revoked && attemptLookup.hasAttempt(assessmentId, row.email());
                    return new AssessmentInvitationResponse(
                            row.id(),
                            row.assessmentId(),
                            row.email(),
                            row.userId(),
                            row.userFullName(),
                            row.userEmailVerified(),
                            row.deliveryStatus(),
                            row.lastDeliveryError(),
                            row.invitedAt(),
                            row.lastSentAt(),
                            row.revokedAt(),
                            revoked,
                            !revoked && !hasAttempt,
                            null);
                })
                .toList();

        return new AssessmentInvitationPageResponse(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.hasNext(),
                result.hasPrevious(),
                counts.activeCount(),
                counts.revokedCount(),
                counts.pendingCount(),
                counts.sentCount(),
                counts.failedCount(),
                counts.notSentCount());
    }

    @Transactional
    public BatchInviteResponse inviteCandidates(UUID assessmentId, List<String> rawEmails, UUID adminUserId) {
        Assessment assessment = assessmentRepository.findByIdForUpdate(assessmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
        Instant now = Instant.now();
        ensurePublishedAndActive(assessment, now, "Invitations can only be sent for active published assessments");

        Set<String> normalizedEmails = new LinkedHashSet<>();
        for (String rawEmail : rawEmails) {
            normalizedEmails.add(normalizeEmail(rawEmail));
        }

        Map<String, Role> roleByEmail = new LinkedHashMap<>();
        if (!normalizedEmails.isEmpty()) {
            for (UserEmailRoleProjection proj : userRepository.findEmailAndRoleByLowerEmailIn(normalizedEmails)) {
                roleByEmail.put(proj.getEmail(), proj.getRole());
            }
        }

        Map<String, AssessmentInvitation> existingByEmail = new LinkedHashMap<>();
        if (!normalizedEmails.isEmpty()) {
            for (AssessmentInvitation existing : invitationRepository.findByAssessmentIdAndLowerEmailIn(
                    assessmentId, normalizedEmails)) {
                existingByEmail.put(existing.getEmail().toLowerCase(Locale.ROOT), existing);
            }
        }

        List<AssessmentInvitation> toSave = new ArrayList<>();
        List<RejectedInviteItem> rejected = new ArrayList<>();
        int invitedCount = 0;
        int reactivatedCount = 0;
        int alreadyInvitedCount = 0;

        for (String email : normalizedEmails) {
            Role role = roleByEmail.get(email);
            if (role == Role.ADMIN) {
                rejected.add(new RejectedInviteItem(email, "Administrator accounts cannot be invited"));
                continue;
            }

            AssessmentInvitation existing = existingByEmail.get(email);
            if (existing != null) {
                if (existing.getRevokedAt() == null) {
                    alreadyInvitedCount++;
                    continue;
                }
                if (attemptLookup.hasAttempt(assessmentId, email)) {
                    rejected.add(new RejectedInviteItem(email, "Candidate already has an attempt record"));
                    continue;
                }
                existing.setEmail(email);
                existing.setRevokedAt(null);
                existing.setRevokedBy(null);
                existing.setInvitedBy(adminUserId);
                existing.setInvitedAt(now);
                existing.setDeliveryStatus(InvitationDeliveryStatus.PENDING);
                existing.setLastDeliveryError(null);
                toSave.add(existing);
                reactivatedCount++;
            } else {
                AssessmentInvitation invitation = new AssessmentInvitation();
                invitation.setAssessmentId(assessmentId);
                invitation.setEmail(email);
                invitation.setInvitedBy(adminUserId);
                invitation.setInvitedAt(now);
                invitation.setDeliveryStatus(InvitationDeliveryStatus.PENDING);
                toSave.add(invitation);
                invitedCount++;
            }
        }

        List<AssessmentInvitation> savedInvitations = toSave.isEmpty()
                ? List.of()
                : invitationRepository.saveAllAndFlush(toSave);

        if (!savedInvitations.isEmpty()) {
            List<InvitationEmailOutbox> outboxEntries = new ArrayList<>(savedInvitations.size());
            int maxAttempts = Math.max(1, outboxProperties.getMaxAttempts());
            for (AssessmentInvitation invitation : savedInvitations) {
                InvitationEmailOutbox outbox = new InvitationEmailOutbox();
                outbox.setInvitationId(invitation.getId());
                outbox.setAssessmentId(assessmentId);
                outbox.setRecipientEmail(invitation.getEmail());
                outbox.setAssessmentPublishedAt(assessment.getPublishedAt());
                outbox.setStatus(OutboxStatus.PENDING);
                outbox.setAttemptCount(0);
                outbox.setMaxAttempts(maxAttempts);
                outbox.setNextAttemptAt(now);
                outboxEntries.add(outbox);
            }
            outboxRepository.saveAllAndFlush(outboxEntries);
        }

        List<AssessmentInvitationResponse> responseItems = savedInvitations.stream()
                .map(inv -> toBasicResponse(inv, assessmentId))
                .toList();

        return new BatchInviteResponse(
                invitedCount,
                reactivatedCount,
                alreadyInvitedCount,
                rejected.size(),
                responseItems,
                rejected);
    }

    @Transactional
    public AssessmentInvitationResponse resendInvitation(UUID assessmentId, UUID invitationId) {
        Assessment assessment = assessmentRepository.findByIdForUpdate(assessmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
        Instant now = Instant.now();
        ensurePublishedAndActive(assessment, now, "Invitations can only be resent for active published assessments");

        AssessmentInvitation invitation = invitationRepository.findByIdAndAssessmentId(invitationId, assessmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
        if (invitation.getRevokedAt() != null) {
            throw new ConflictException(
                    ErrorCode.ASSESSMENT_INVALID_STATE,
                    "Revoked invitations cannot be resent; invite the email again");
        }

        outboxRepository.skipPendingByInvitationId(invitationId, "Superseded by manual resend", now);

        invitation.setDeliveryStatus(InvitationDeliveryStatus.PENDING);
        invitation.setLastDeliveryError(null);
        AssessmentInvitation saved = invitationRepository.saveAndFlush(invitation);

        InvitationEmailOutbox outbox = new InvitationEmailOutbox();
        outbox.setInvitationId(saved.getId());
        outbox.setAssessmentId(assessmentId);
        outbox.setRecipientEmail(saved.getEmail());
        outbox.setAssessmentPublishedAt(assessment.getPublishedAt());
        outbox.setStatus(OutboxStatus.PENDING);
        outbox.setAttemptCount(0);
        outbox.setMaxAttempts(Math.max(1, outboxProperties.getMaxAttempts()));
        outbox.setNextAttemptAt(now);
        outboxRepository.saveAndFlush(outbox);

        return toBasicResponse(saved, assessmentId);
    }

    @Transactional
    public ResendUnsentResponse resendAllUnsent(UUID assessmentId) {
        Assessment assessment = assessmentRepository.findByIdForUpdate(assessmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
        Instant now = Instant.now();
        ensurePublishedAndActive(
                assessment,
                now,
                "Unsent invitations can only be resent for active published assessments");

        List<UnsentInvitationTarget> targets = invitationRepository
                .findUnsentActiveInvitationsWithoutActiveOutbox(assessmentId);
        long alreadyPending = invitationRepository.countSummaryByAssessmentId(assessmentId).pendingCount();

        if (targets.isEmpty()) {
            return new ResendUnsentResponse(0, (int) alreadyPending);
        }

        List<UUID> targetIds = targets.stream().map(UnsentInvitationTarget::id).toList();
        invitationRepository.markInvitationsPendingForResend(assessmentId, targetIds, now);

        int maxAttempts = Math.max(1, outboxProperties.getMaxAttempts());
        List<InvitationEmailOutbox> outboxEntries = new ArrayList<>(targets.size());
        for (UnsentInvitationTarget target : targets) {
            InvitationEmailOutbox outbox = new InvitationEmailOutbox();
            outbox.setInvitationId(target.id());
            outbox.setAssessmentId(assessmentId);
            outbox.setRecipientEmail(target.email());
            outbox.setAssessmentPublishedAt(assessment.getPublishedAt());
            outbox.setStatus(OutboxStatus.PENDING);
            outbox.setAttemptCount(0);
            outbox.setMaxAttempts(maxAttempts);
            outbox.setNextAttemptAt(now);
            outboxEntries.add(outbox);
        }
        outboxRepository.saveAllAndFlush(outboxEntries);

        return new ResendUnsentResponse(outboxEntries.size(), (int) alreadyPending);
    }

    @Transactional
    public void revokeInvitation(UUID assessmentId, UUID invitationId, UUID adminUserId) {
        Assessment assessment = assessmentRepository.findByIdForUpdate(assessmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Assessment not found"));
        if (assessment.getStatus() == AssessmentStatus.ARCHIVED) {
            throw new ConflictException(
                    ErrorCode.ASSESSMENT_INVALID_STATE,
                    "Cannot revoke invitations for an archived assessment");
        }

        AssessmentInvitation invitation = invitationRepository.findByIdAndAssessmentId(invitationId, assessmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));
        if (invitation.getRevokedAt() != null) {
            throw new ConflictException(
                    ErrorCode.ASSESSMENT_INVALID_STATE,
                    "Invitation is already revoked");
        }
        if (attemptLookup.hasAttempt(assessmentId, invitation.getEmail())) {
            throw new ConflictException(
                    ErrorCode.INVITATION_IN_USE,
                    "Cannot revoke invitation after candidate has started an attempt");
        }

        Instant now = Instant.now();
        invitation.setRevokedAt(now);
        invitation.setRevokedBy(adminUserId);
        invitationRepository.saveAndFlush(invitation);

        outboxRepository.skipPendingByInvitationId(invitationId, "Invitation revoked before send", now);
    }

    private void ensurePublishedAndActive(Assessment assessment, Instant now, String message) {
        if (assessment.getStatus() != AssessmentStatus.PUBLISHED) {
            throw new ConflictException(ErrorCode.ASSESSMENT_INVALID_STATE, message);
        }
        if (attemptLookup.isStopped(assessment.getId())) {
            throw new ConflictException(ErrorCode.ASSESSMENT_INVALID_STATE, "Assessment has been stopped");
        }
        if (assessment.getEndsAt() != null && !assessment.getEndsAt().isAfter(now)) {
            throw new ConflictException(ErrorCode.ASSESSMENT_INVALID_STATE, "Assessment window has already ended");
        }
    }

    private AssessmentInvitationResponse toBasicResponse(AssessmentInvitation inv, UUID assessmentId) {
        boolean revoked = inv.getRevokedAt() != null;
        boolean hasAttempt = !revoked && attemptLookup.hasAttempt(assessmentId, inv.getEmail());
        return new AssessmentInvitationResponse(
                inv.getId(),
                inv.getAssessmentId(),
                inv.getEmail(),
                null,
                null,
                null,
                inv.getDeliveryStatus(),
                inv.getLastDeliveryError(),
                inv.getInvitedAt(),
                inv.getLastSentAt(),
                inv.getRevokedAt(),
                revoked,
                !revoked && !hasAttempt,
                null);
    }

    private static String normalizeEmail(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT);
    }
}
