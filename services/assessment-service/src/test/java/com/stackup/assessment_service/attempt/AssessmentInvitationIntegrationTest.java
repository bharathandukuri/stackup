package com.stackup.assessment_service.attempt;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.service.AssessmentService;
import com.stackup.assessment_service.attempt.model.AssessmentInvitation;
import com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus;
import com.stackup.assessment_service.attempt.model.InvitationEmailOutbox;
import com.stackup.assessment_service.attempt.model.OutboxStatus;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.InvitationEmailOutboxRepository;
import com.stackup.assessment_service.attempt.service.InvitationAttemptLookup;
import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqOption;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.model.Topic;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssessmentInvitationIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AssessmentService assessmentService;

    @Autowired
    private McqRepository mcqRepository;

    @Autowired
    private AssessmentInvitationRepository invitationRepository;

    @Autowired
    private InvitationEmailOutboxRepository outboxRepository;

    @MockitoBean
    private InvitationAttemptLookup attemptLookup;

    @BeforeEach
    void resetAttemptLookupDefaults() {
        when(attemptLookup.hasAttempt(any(), anyString())).thenReturn(false);
        when(attemptLookup.isStopped(any())).thenReturn(false);
    }

    @Test
    void enforcesRoleAndEmailVerificationBoundariesAcrossAdminAndAttemptEndpoints() throws Exception {
        User admin = createUser("inv-sec-admin@example.com", "Admin", Role.ADMIN, true);
        User verifiedCand = createUser("inv-sec-cand@example.com", "Candidate", Role.CANDIDATE, true);
        User unverifiedCand = createUser("inv-sec-unverified@example.com", "Unverified", Role.CANDIDATE, false);

        String adminJwt = jwtService.generateAccessToken(admin);
        String candJwt = jwtService.generateAccessToken(verifiedCand);
        String unverifiedJwt = jwtService.generateAccessToken(unverifiedCand);

        UUID assessmentId = createAndPublishAssessment(admin.getId(), "Security Boundary Quiz");

        // Unauthenticated -> 401
        mockMvc.perform(get("/assessments/{id}/invitations", assessmentId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/attempts"))
                .andExpect(status().isUnauthorized());

        // Candidate cannot access admin invitation endpoints -> 403
        mockMvc.perform(get("/assessments/{id}/invitations", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // ADMIN cannot access /attempts endpoints -> 403
        mockMvc.perform(get("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(get("/attempts/assessments/{id}/preflight", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Unverified candidate cannot authenticate via JWT filter -> 401 AUTHENTICATION_REQUIRED
        mockMvc.perform(get("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + unverifiedJwt))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        // Verified but uninvited candidate -> empty list and 403 on preflight
        mockMvc.perform(get("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/attempts/assessments/{id}/preflight", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void supportsBatchInviteAdminRejectionDedupeResendRevokeAndPreflightWithoutMutatingAttempts() throws Exception {
        User admin = createUser("inv-admin@example.com", "Admin User", Role.ADMIN, true);
        User otherAdmin = createUser("second-admin@example.com", "Second Admin", Role.ADMIN, true);
        User candidate = createUser("candidate@example.com", "Candidate One", Role.CANDIDATE, true);

        String adminJwt = jwtService.generateAccessToken(admin);
        String candJwt = jwtService.generateAccessToken(candidate);

        UUID assessmentId = createAndPublishAssessment(admin.getId(), "Backend Screening");

        // Batch invite with case variants, duplicates, and an ADMIN email
        String invitePayload = objectMapper.writeValueAsString(Map.of(
                "emails", List.of(
                        "Candidate@Example.com",
                        "candidate@example.com",
                        otherAdmin.getEmail(),
                        "newbie@example.com")));

        MvcResult batchRes = mockMvc.perform(post("/assessments/{id}/invitations", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invitePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invitedCount").value(2))
                .andExpect(jsonPath("$.rejectedCount").value(1))
                .andExpect(jsonPath("$.rejected[0].email").value("second-admin@example.com"))
                .andReturn();

        JsonNode batchJson = objectMapper.readTree(batchRes.getResponse().getContentAsString());
        UUID candidateInvitationId = null;
        for (JsonNode item : batchJson.get("invitations")) {
            if ("candidate@example.com".equals(item.get("email").asString())) {
                candidateInvitationId = UUID.fromString(item.get("id").asString());
            }
        }
        assertThat(candidateInvitationId).isNotNull();

        // Outbox rows were written in the same transaction; lastSentAt is still null
        List<InvitationEmailOutbox> outboxRows = outboxRepository.findByAssessmentIdOrderByCreatedAtAsc(assessmentId);
        assertThat(outboxRows).hasSize(2);
        assertThat(outboxRows).allSatisfy(row -> assertThat(row.getStatus()).isEqualTo(OutboxStatus.PENDING));

        mockMvc.perform(get("/assessments/{id}/invitations", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.activeCount").value(2))
                .andExpect(jsonPath("$.pendingCount").value(2));

        // Re-inviting already active email counts as alreadyInvited
        mockMvc.perform(post("/assessments/{id}/invitations", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("emails", List.of("candidate@example.com")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.invitedCount").value(0))
                .andExpect(jsonPath("$.alreadyInvitedCount").value(1));

        // Candidate sees invited assessment in /attempts and can load read-only preflight
        mockMvc.perform(get("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].assessmentId").value(assessmentId.toString()))
                .andExpect(jsonPath("$.items[0].canStart").value(true))
                .andExpect(jsonPath("$.items[0].attemptId").isEmpty());

        mockMvc.perform(get("/attempts/assessments/{id}/preflight", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Backend Screening"))
                .andExpect(jsonPath("$.instructionsMarkdown").value("Read carefully"))
                .andExpect(jsonPath("$.questionCount").value(1))
                .andExpect(jsonPath("$.canStart").value(true));

        // Manual resend supersedes older pending outbox row and keeps lastSentAt null until sent
        mockMvc.perform(post("/assessments/{id}/invitations/{invId}/resend", assessmentId, candidateInvitationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryStatus").value("PENDING"))
                .andExpect(jsonPath("$.lastSentAt").isEmpty());

        // Revoking after attempt started returns 409 INVITATION_IN_USE
        when(attemptLookup.hasAttempt(assessmentId, "candidate@example.com")).thenReturn(true);
        mockMvc.perform(delete("/assessments/{id}/invitations/{invId}", assessmentId, candidateInvitationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVITATION_IN_USE"));

        // Revoking before attempt starts succeeds and blocks candidate preflight
        when(attemptLookup.hasAttempt(assessmentId, "candidate@example.com")).thenReturn(false);
        mockMvc.perform(delete("/assessments/{id}/invitations/{invId}", assessmentId, candidateInvitationId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/attempts/assessments/{id}/preflight", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Re-inviting a revoked email reactivates it
        mockMvc.perform(post("/assessments/{id}/invitations", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("emails", List.of("candidate@example.com")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reactivatedCount").value(1));
    }

    @Test
    void unpublishingKeepsInvitationsHidesFromCandidatesAndBlocksNewInvitesUntilRepublished() throws Exception {
        User admin = createUser("unpub-admin@example.com", "Admin", Role.ADMIN, true);
        User candidate = createUser("unpub-cand@example.com", "Cand", Role.CANDIDATE, true);

        String adminJwt = jwtService.generateAccessToken(admin);
        String candJwt = jwtService.generateAccessToken(candidate);

        UUID assessmentId = createAndPublishAssessment(admin.getId(), "Toggle Publish Assessment");

        mockMvc.perform(post("/assessments/{id}/invitations", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("emails", List.of("unpub-cand@example.com")))))
                .andExpect(status().isCreated());

        // Fetch lockVersion then unpublish
        MvcResult detailRes = mockMvc.perform(get("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeInvitationCount").value(1))
                .andReturn();
        long lockVersion = objectMapper.readTree(detailRes.getResponse().getContentAsString())
                .get("lockVersion").asLong();

        mockMvc.perform(post("/assessments/{id}/unpublish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("lockVersion", lockVersion))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.activeInvitationCount").value(1));

        // Invitations remain stored in DB for admin as NOT_SENT, while queued email was cancelled
        assertThat(invitationRepository.countByAssessmentIdAndRevokedAtIsNull(assessmentId)).isEqualTo(1);
        AssessmentInvitation unpubInvitation = invitationRepository.findAll().getFirst();
        assertThat(unpubInvitation.getDeliveryStatus()).isEqualTo(InvitationDeliveryStatus.NOT_SENT);
        assertThat(unpubInvitation.getLastSentAt()).isNull();
        assertThat(outboxRepository.findByAssessmentIdOrderByCreatedAtAsc(assessmentId))
                .allSatisfy(row -> assertThat(row.getStatus()).isEqualTo(OutboxStatus.SKIPPED));

        // Hidden from candidate while DRAFT
        mockMvc.perform(get("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/attempts/assessments/{id}/preflight", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candJwt))
                .andExpect(status().isNotFound());

        // Invite/resend/resend-unsent blocked while DRAFT -> 409
        mockMvc.perform(post("/assessments/{id}/invitations", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("emails", List.of("another@example.com")))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_INVALID_STATE"));

        mockMvc.perform(post("/assessments/{id}/invitations/resend-unsent", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_INVALID_STATE"));
    }

    @Test
    void resendAllUnsentQueuesOnlyNotSentAndFailedAndPreventsDuplicateEmailsOnDoubleClick() throws Exception {
        User admin = createUser("resend-unsent-admin@example.com", "Admin", Role.ADMIN, true);
        String adminJwt = jwtService.generateAccessToken(admin);
        UUID assessmentId = createAndPublishAssessment(admin.getId(), "Bulk Resend Unsent");

        mockMvc.perform(post("/assessments/{id}/invitations", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "emails", List.of(
                                        "sent@example.com",
                                        "notsent@example.com",
                                        "failed@example.com",
                                        "revoked@example.com")))))
                .andExpect(status().isCreated());

        // Prepare states: 1 SENT, 1 NOT_SENT (from unpublish), 1 FAILED, 1 REVOKED (NOT_SENT)
        List<AssessmentInvitation> all = invitationRepository.findAll();
        outboxRepository.deleteAll();
        for (AssessmentInvitation inv : all) {
            switch (inv.getEmail()) {
                case "sent@example.com" -> {
                    inv.setDeliveryStatus(InvitationDeliveryStatus.SENT);
                    inv.setLastSentAt(Instant.now().minusSeconds(60));
                }
                case "notsent@example.com" -> {
                    inv.setDeliveryStatus(InvitationDeliveryStatus.NOT_SENT);
                    inv.setLastDeliveryError("Assessment unpublished before send");
                }
                case "failed@example.com" -> {
                    inv.setDeliveryStatus(InvitationDeliveryStatus.FAILED);
                    inv.setLastDeliveryError("SMTP 550");
                }
                case "revoked@example.com" -> {
                    inv.setDeliveryStatus(InvitationDeliveryStatus.NOT_SENT);
                    inv.setRevokedAt(Instant.now().minusSeconds(30));
                }
                default -> throw new IllegalStateException("Unexpected email: " + inv.getEmail());
            }
        }
        invitationRepository.saveAllAndFlush(all);

        mockMvc.perform(get("/assessments/{id}/invitations", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sentCount").value(1))
                .andExpect(jsonPath("$.notSentCount").value(1))
                .andExpect(jsonPath("$.failedCount").value(1))
                .andExpect(jsonPath("$.pendingCount").value(0));

        // First click queues only notsent@ + failed@ (2 emails)
        mockMvc.perform(post("/assessments/{id}/invitations/resend-unsent", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queuedCount").value(2))
                .andExpect(jsonPath("$.alreadyPendingCount").value(0));

        // Immediate second click does NOT queue duplicate emails
        mockMvc.perform(post("/assessments/{id}/invitations/resend-unsent", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queuedCount").value(0))
                .andExpect(jsonPath("$.alreadyPendingCount").value(2));

        List<InvitationEmailOutbox> queued = outboxRepository.findByAssessmentIdOrderByCreatedAtAsc(assessmentId);
        assertThat(queued).hasSize(2);
        assertThat(queued).extracting(InvitationEmailOutbox::getRecipientEmail)
                .containsExactlyInAnyOrder("notsent@example.com", "failed@example.com");
    }

    private User createUser(String email, String fullName, Role role, boolean verified) {
        User user = new User();
        user.setEmail(email);
        user.setFullName(fullName);
        user.setPasswordHash(passwordEncoder.encode("SecretPass123!"));
        user.setRole(role);
        user.setEmailVerified(verified);
        user.setEnabled(true);
        return userRepository.saveAndFlush(user);
    }

    private UUID createAndPublishAssessment(UUID adminId, String title) {
        Topic topic = new Topic();
        topic.setName(title + " Topic");
        topic.setSlug(UUID.randomUUID().toString());
        UUID topicId = topicRepository.saveAndFlush(topic).getId();

        Mcq mcq = new Mcq();
        mcq.setTopicId(topicId);
        mcq.setPromptMarkdown("Pick true");
        mcq.setDifficulty(McqDifficulty.EASY);
        mcq.setSelectionMode(McqSelectionMode.SINGLE);
        mcq.setStatus(McqStatus.PUBLISHED);
        McqOption o1 = new McqOption();
        o1.setOptionOrder(0);
        o1.setLabelMarkdown("True");
        o1.setCorrect(true);
        McqOption o2 = new McqOption();
        o2.setOptionOrder(1);
        o2.setLabelMarkdown("False");
        o2.setCorrect(false);
        mcq.replaceOptions(List.of(o1, o2));
        UUID mcqId = mcqRepository.saveAndFlush(mcq).getId();

        Instant now = Instant.now();
        var created = assessmentService.createAssessment(
                new CreateAssessmentRequest(
                        title,
                        "Summary",
                        "Read carefully",
                        45,
                        now.minus(1, ChronoUnit.HOURS),
                        now.plus(3, ChronoUnit.HOURS)),
                adminId);
        var withQuestions = assessmentService.replaceQuestions(
                created.id(),
                new ReplaceAssessmentQuestionsRequest(
                        created.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(mcqId, BigDecimal.ONE, BigDecimal.ZERO))));
        return assessmentService.publishAssessment(
                withQuestions.id(),
                new AssessmentActionRequest(withQuestions.lockVersion())).id();
    }
}
