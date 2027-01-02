package com.stackup.assessment_service.attempt.controller;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentResponse;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.dto.UpdateAssessmentRequest;
import com.stackup.assessment_service.assessment.model.ResultReleasePolicy;
import com.stackup.assessment_service.assessment.service.AssessmentService;
import com.stackup.assessment_service.attempt.dto.AttemptSessionResponse;
import com.stackup.assessment_service.attempt.dto.RemoveCandidateRequest;
import com.stackup.assessment_service.attempt.dto.SaveAnswerRequest;
import com.stackup.assessment_service.attempt.dto.StartAttemptRequest;
import com.stackup.assessment_service.attempt.dto.SubmitAttemptRequest;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.attempt.service.AssessmentInvitationService;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class AttemptAndAdminApiIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private AssessmentService assessmentService;

    @Autowired
    private AssessmentInvitationService invitationService;

    @Autowired
    private McqRepository mcqRepository;

    @Test
    void enforcesAuthRoleGuardsAnd404ForMissingOrOtherCandidatesAttempt() throws Exception {
        User admin = createUser("api-guard-admin@example.com", Role.ADMIN);
        User cand1 = createUser("api-guard-c1@example.com", Role.CANDIDATE);
        User cand2 = createUser("api-guard-c2@example.com", Role.CANDIDATE);

        String adminToken = jwtService.generateAccessToken(admin);
        String cand1Token = jwtService.generateAccessToken(cand1);
        String cand2Token = jwtService.generateAccessToken(cand2);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        AssessmentResponse quiz = createAndPublish(
                admin.getId(), "API Guard Quiz", 30,
                now.minusSeconds(60), now.plusSeconds(3600));
        invitationService.inviteCandidates(quiz.id(), List.of(cand1.getEmail(), cand2.getEmail()), admin.getId());

        UUID randomAttemptId = UUID.randomUUID();
        UUID randomQId = UUID.randomUUID();

        // Unauthenticated -> 401 on candidate & admin endpoints
        mockMvc.perform(post("/attempts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(quiz.id()))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/assessments/{id}/attempts", quiz.id()))
                .andExpect(status().isUnauthorized());

        // ADMIN -> 403 on candidate endpoints
        mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(quiz.id()))))
                .andExpect(status().isForbidden());

        // CANDIDATE -> 403 on admin endpoints
        mockMvc.perform(get("/assessments/{id}/attempts", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/assessments/{id}/stop", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(quiz.lockVersion()))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/assessments/{id}/attempts/{aid}/remove", quiz.id(), randomAttemptId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RemoveCandidateRequest("Reason"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/assessments/{id}/attempts/{aid}/reset", quiz.id(), randomAttemptId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isForbidden());

        // Candidate 1 starts attempt
        MvcResult startRes = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(quiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse session1 = objectMapper.readValue(
                startRes.getResponse().getContentAsString(), AttemptSessionResponse.class);
        UUID q1Id = session1.paper().questions().getFirst().questionSnapshotId();

        // Missing attempt -> 404; Candidate 2 accessing Candidate 1's attempt -> ALSO 404
        for (UUID targetId : List.of(randomAttemptId, session1.attemptId())) {
            mockMvc.perform(get("/attempts/{id}", targetId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/attempts/{id}/resume", targetId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token))
                    .andExpect(status().isNotFound());
            mockMvc.perform(put("/attempts/{id}/answers/{q}", targetId, q1Id)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new SaveAnswerRequest(
                                    session1.sessionId(), 1L, QuestionType.MCQ,
                                    objectMapper.readTree("{\"selectedOptionIds\":[]}")))))
                    .andExpect(status().isNotFound());
            mockMvc.perform(post("/attempts/{id}/submit", targetId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new SubmitAttemptRequest(session1.sessionId()))))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/attempts/{id}/review", targetId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token))
                    .andExpect(status().isNotFound());
        }

        // Validation check on remove reason
        mockMvc.perform(post("/assessments/{id}/attempts/{aid}/remove", quiz.id(), randomAttemptId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void candidateLifecycleRestoresSavedSelectionsOnResumeNeverLeaksAnswersBeforeReleaseAndBlocksTerminatedAndResetReview()
            throws Exception {
        User admin = createUser("api-life-admin@example.com", Role.ADMIN);
        User cand1 = createUser("api-life-c1@example.com", Role.CANDIDATE);
        User cand2 = createUser("api-life-c2@example.com", Role.CANDIDATE);

        String adminToken = jwtService.generateAccessToken(admin);
        String cand1Token = jwtService.generateAccessToken(cand1);
        String cand2Token = jwtService.generateAccessToken(cand2);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        AssessmentResponse quiz = createAndPublish(
                admin.getId(), "API Lifecycle Quiz", 30,
                now.minusSeconds(60), now.plusSeconds(3600));
        invitationService.inviteCandidates(quiz.id(), List.of(cand1.getEmail(), cand2.getEmail()), admin.getId());

        // 1. Start attempt -> inspect raw JSON for no score/correct/explanation and presence of serverTime
        MvcResult startRes = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(quiz.id()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serverTime").isNotEmpty())
                .andReturn();
        String startJson = startRes.getResponse().getContentAsString();
        assertNoPreReleaseSecrets(startJson);
        AttemptSessionResponse s1 = objectMapper.readValue(startJson, AttemptSessionResponse.class);
        UUID q1Id = s1.paper().questions().getFirst().questionSnapshotId();
        UUID correctOptId = s1.paper().questions().getFirst().options().getFirst().optionSnapshotId();

        // 2. Save answer -> inspect raw JSON
        MvcResult saveRes = mockMvc.perform(put("/attempts/{id}/answers/{q}", s1.attemptId(), q1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SaveAnswerRequest(
                                s1.sessionId(), 7L, QuestionType.MCQ,
                                objectMapper.readTree("{\"selectedOptionIds\":[\"" + correctOptId + "\"]}")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientSeq").value(7))
                .andReturn();
        assertNoPreReleaseSecrets(saveRes.getResponse().getContentAsString());

        // 3. Resume -> must restore candidate's own saved selection and clientSeq, plus serverTime, without secrets
        MvcResult resumeRes = mockMvc.perform(post("/attempts/{id}/resume", s1.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serverTime").isNotEmpty())
                .andExpect(jsonPath("$.answers[0].questionSnapshotId").value(q1Id.toString()))
                .andExpect(jsonPath("$.answers[0].clientSeq").value(7))
                .andExpect(jsonPath("$.answers[0].answerPayload.selectedOptionIds[0]").value(correctOptId.toString()))
                .andReturn();
        String resumeJson = resumeRes.getResponse().getContentAsString();
        assertNoPreReleaseSecrets(resumeJson);
        AttemptSessionResponse s2 = objectMapper.readValue(resumeJson, AttemptSessionResponse.class);

        // 4. Submit -> inspect raw JSON (no score before release)
        MvcResult submitRes = mockMvc.perform(post("/attempts/{id}/submit", s2.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubmitAttemptRequest(s2.sessionId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andReturn();
        assertNoPreReleaseSecrets(submitRes.getResponse().getContentAsString());

        // 5. GET /attempts/{id} before release -> no score/answers/explanations
        MvcResult statusRes = mockMvc.perform(get("/attempts/{id}", s2.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultsReleased").value(false))
                .andReturn();
        assertNoPreReleaseSecrets(statusRes.getResponse().getContentAsString());

        // 6. GET /attempts/{id}/review before release -> 409 ASSESSMENT_NOT_LIVE
        mockMvc.perform(get("/attempts/{id}/review", s2.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_NOT_LIVE"));

        // 7. Candidate 2 starts, is removed (TERMINATED), then admin resets -> review blocked for both TERMINATED & RESET
        MvcResult c2Start = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(quiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse c2Sess = objectMapper.readValue(
                c2Start.getResponse().getContentAsString(), AttemptSessionResponse.class);

        mockMvc.perform(post("/assessments/{id}/attempts/{aid}/remove", quiz.id(), c2Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RemoveCandidateRequest("Cheating"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TERMINATED"));

        mockMvc.perform(post("/assessments/{id}/attempts/{aid}/reset", quiz.id(), c2Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESET"));

        // Admin lists attempts
        mockMvc.perform(get("/assessments/{id}/attempts", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("status", "SUBMITTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].attemptId").value(s2.attemptId().toString()));

        // Candidate 2 starts a fresh attempt #2
        MvcResult c2Restart = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(quiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse c2NewSess = objectMapper.readValue(
                c2Restart.getResponse().getContentAsString(), AttemptSessionResponse.class);
        assertThat(c2NewSess.attemptId()).isNotEqualTo(c2Sess.attemptId());

        // 8. Admin stops assessment -> releases results!
        mockMvc.perform(post("/assessments/{id}/stop", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(quiz.lockVersion()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stoppedAttemptCount").value(1));

        // Reset attempt review MUST remain blocked even after release!
        mockMvc.perform(get("/attempts/{id}/review", c2Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ATTEMPT_ALREADY_FINALIZED"));

        // Candidate 1's submitted attempt review now succeeds with score, correctness & explanation
        mockMvc.perform(get("/attempts/{id}/review", s2.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(2.00))
                .andExpect(jsonPath("$.maxScore").value(2.00))
                .andExpect(jsonPath("$.questions[0].explanationMarkdown").value("SECRET_EXPLANATION"))
                .andExpect(jsonPath("$.questions[0].options[0].correct").value(true));
    }

    @Test
    void listAndPreflightReturnRealAttemptIdStatusAndCanStartCanResumeFlags() throws Exception {
        User admin = createUser("api-preflight-admin@example.com", Role.ADMIN);
        User cand = createUser("api-preflight-cand@example.com", Role.CANDIDATE);
        String adminToken = jwtService.generateAccessToken(admin);
        String candToken = jwtService.generateAccessToken(cand);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        AssessmentResponse quiz = createAndPublish(
                admin.getId(), "Preflight State Quiz", 30,
                now.minusSeconds(60), now.plusSeconds(3600));
        invitationService.inviteCandidates(quiz.id(), List.of(cand.getEmail()), admin.getId());

        // 1. Before start: attemptId=null, attemptStatus=null, canStart=true, canResume=false
        mockMvc.perform(get("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].attemptId").isEmpty())
                .andExpect(jsonPath("$.items[0].attemptStatus").isEmpty())
                .andExpect(jsonPath("$.items[0].canStart").value(true))
                .andExpect(jsonPath("$.items[0].canResume").value(false));

        mockMvc.perform(get("/attempts/assessments/{id}/preflight", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attemptId").isEmpty())
                .andExpect(jsonPath("$.attemptStatus").isEmpty())
                .andExpect(jsonPath("$.canStart").value(true))
                .andExpect(jsonPath("$.canResume").value(false));

        // 2. While IN_PROGRESS: attemptId populated, attemptStatus=IN_PROGRESS, canStart=false, canResume=true
        MvcResult startRes = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(quiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse sess = objectMapper.readValue(
                startRes.getResponse().getContentAsString(), AttemptSessionResponse.class);

        mockMvc.perform(get("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].attemptId").value(sess.attemptId().toString()))
                .andExpect(jsonPath("$.items[0].attemptStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.items[0].canStart").value(false))
                .andExpect(jsonPath("$.items[0].canResume").value(true));

        mockMvc.perform(get("/attempts/assessments/{id}/preflight", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attemptId").value(sess.attemptId().toString()))
                .andExpect(jsonPath("$.attemptStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.canStart").value(false))
                .andExpect(jsonPath("$.canResume").value(true));

        // 3. After RESET: treated as no active attempt -> attemptId=null, canStart=true, canResume=false
        mockMvc.perform(post("/assessments/{id}/attempts/{aid}/reset", quiz.id(), sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/attempts/assessments/{id}/preflight", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attemptId").isEmpty())
                .andExpect(jsonPath("$.attemptStatus").isEmpty())
                .andExpect(jsonPath("$.canStart").value(true))
                .andExpect(jsonPath("$.canResume").value(false));

        // 4. Restart + submit -> attemptStatus=SUBMITTED, canStart=false, canResume=false
        MvcResult restartRes = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(quiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse sess2 = objectMapper.readValue(
                restartRes.getResponse().getContentAsString(), AttemptSessionResponse.class);

        mockMvc.perform(post("/attempts/{id}/submit", sess2.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubmitAttemptRequest(sess2.sessionId()))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/attempts/assessments/{id}/preflight", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attemptId").value(sess2.attemptId().toString()))
                .andExpect(jsonPath("$.attemptStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.canStart").value(false))
                .andExpect(jsonPath("$.canResume").value(false));
    }

    @Test
    void adminMonitoringIncludesNotStartedDetailViewCsvFormulaEscapingAndBlocksResetAfterWindowEnds()
            throws Exception {
        User admin = createUser("mon-admin@example.com", Role.ADMIN);
        User cand1 = createUser("mon-c1@example.com", Role.CANDIDATE);
        User candNotStarted = createUser("mon-notstarted@example.com", Role.CANDIDATE);
        candNotStarted.setFullName("=CMD('calc')");
        userRepository.saveAndFlush(candNotStarted);

        String adminToken = jwtService.generateAccessToken(admin);
        String candToken = jwtService.generateAccessToken(cand1);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        AssessmentResponse quiz = createAndPublish(
                admin.getId(), "Monitoring Quiz", 30,
                now.minusSeconds(60), now.plusSeconds(3600));
        invitationService.inviteCandidates(
                quiz.id(), List.of(cand1.getEmail(), candNotStarted.getEmail()), admin.getId());

        // cand1 starts and submits
        MvcResult startRes = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(quiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse sess = objectMapper.readValue(
                startRes.getResponse().getContentAsString(), AttemptSessionResponse.class);
        UUID q1Id = sess.paper().questions().getFirst().questionSnapshotId();
        UUID optId = sess.paper().questions().getFirst().options().getFirst().optionSnapshotId();

        mockMvc.perform(put("/attempts/{id}/answers/{q}", sess.attemptId(), q1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SaveAnswerRequest(
                                sess.sessionId(), 1L, QuestionType.MCQ,
                                objectMapper.readTree("{\"selectedOptionIds\":[\"" + optId + "\"]}")))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/attempts/{id}/submit", sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubmitAttemptRequest(sess.sessionId()))))
                .andExpect(status().isOk());

        // Admin-only checks on detail and CSV export
        mockMvc.perform(get("/assessments/{id}/attempts/{aid}", quiz.id(), sess.attemptId()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/assessments/{id}/attempts/{aid}", quiz.id(), sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/assessments/{id}/attempts/export", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isForbidden());

        // List includes both SUBMITTED and NOT_STARTED with counts
        mockMvc.perform(get("/assessments/{id}/attempts", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.submittedCount").value(1))
                .andExpect(jsonPath("$.notStartedCount").value(1));

        // Filter by NOT_STARTED includes candidate name
        mockMvc.perform(get("/assessments/{id}/attempts", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("status", "NOT_STARTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].candidateEmail").value(candNotStarted.getEmail()))
                .andExpect(jsonPath("$.items[0].candidateName").value("=CMD('calc')"))
                .andExpect(jsonPath("$.items[0].status").value("NOT_STARTED"));

        // Admin views candidate answers
        mockMvc.perform(get("/assessments/{id}/attempts/{aid}", quiz.id(), sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidateEmail").value(cand1.getEmail()))
                .andExpect(jsonPath("$.score").value(2.00))
                .andExpect(jsonPath("$.questions[0].explanationMarkdown").value("SECRET_EXPLANATION"));

        // CSV export includes NOT_STARTED and escapes formula prefixes (=CMD -> '=CMD)
        MvcResult csvRes = mockMvc.perform(get("/assessments/{id}/attempts/export", quiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        String csv = csvRes.getResponse().getContentAsString();
        assertThat(csv).contains("Candidate Email,Candidate Name,Attempt #,Status");
        assertThat(csv).contains("NOT_STARTED");
        assertThat(csv).contains("\"'=CMD('calc')\"");

        // Once assessment window ends, reset is blocked with 409 ASSESSMENT_NOT_LIVE
        jdbcTemplate.update(
                "UPDATE assessments SET ends_at = NOW() - INTERVAL '1 minute' WHERE id = ?",
                quiz.id());
        mockMvc.perform(post("/assessments/{id}/attempts/{aid}/reset", quiz.id(), sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_NOT_LIVE"));
    }

    @Test
    void resultReleasePolicyControlsImmediateAndScheduledCandidateReviewAccess() throws Exception {
        User admin = createUser("api-release-admin@example.com", Role.ADMIN);
        User cand1 = createUser("api-release-c1@example.com", Role.CANDIDATE);
        User cand2 = createUser("api-release-c2@example.com", Role.CANDIDATE);
        User cand3 = createUser("api-release-c3@example.com", Role.CANDIDATE);

        String adminToken = jwtService.generateAccessToken(admin);
        String cand1Token = jwtService.generateAccessToken(cand1);
        String cand2Token = jwtService.generateAccessToken(cand2);
        String cand3Token = jwtService.generateAccessToken(cand3);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        // 1. IMMEDIATELY_ON_SUBMIT assessment
        AssessmentResponse immediateQuiz = createAndPublishWithPolicy(
                admin.getId(),
                "Immediate Feedback Quiz",
                30,
                now.minusSeconds(60),
                now.plusSeconds(3600),
                ResultReleasePolicy.IMMEDIATELY_ON_SUBMIT,
                null);
        invitationService.inviteCandidates(
                immediateQuiz.id(),
                List.of(cand1.getEmail(), cand2.getEmail(), cand3.getEmail()),
                admin.getId());

        // Candidate 1 starts -> while IN_PROGRESS, resultsReleased=false and /review -> 409
        MvcResult c1Start = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(immediateQuiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse c1Sess = objectMapper.readValue(
                c1Start.getResponse().getContentAsString(), AttemptSessionResponse.class);
        UUID q1Id = c1Sess.paper().questions().getFirst().questionSnapshotId();
        UUID correctOptId = c1Sess.paper().questions().getFirst().options().getFirst().optionSnapshotId();

        MvcResult c1StatusInProgress = mockMvc.perform(get("/attempts/{id}", c1Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultsReleased").value(false))
                .andReturn();
        assertNoPreReleaseSecrets(c1StatusInProgress.getResponse().getContentAsString());

        mockMvc.perform(get("/attempts/{id}/review", c1Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isConflict());

        // Save answer and submit -> resultsReleased=true immediately and /review -> 200
        mockMvc.perform(put("/attempts/{id}/answers/{q}", c1Sess.attemptId(), q1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SaveAnswerRequest(
                                c1Sess.sessionId(), 1L, QuestionType.MCQ,
                                objectMapper.readTree("{\"selectedOptionIds\":[\"" + correctOptId + "\"]}")))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/attempts/{id}/submit", c1Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubmitAttemptRequest(c1Sess.sessionId()))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/attempts/{id}", c1Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultsReleased").value(true));

        mockMvc.perform(get("/attempts/{id}/review", c1Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(2.00))
                .andExpect(jsonPath("$.questions[0].explanationMarkdown").value("SECRET_EXPLANATION"));

        // Candidate 2 is TERMINATED, Candidate 3 is RESET -> both stay blocked even under IMMEDIATELY_ON_SUBMIT
        MvcResult c2Start = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(immediateQuiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse c2Sess = objectMapper.readValue(
                c2Start.getResponse().getContentAsString(), AttemptSessionResponse.class);
        mockMvc.perform(post("/assessments/{id}/attempts/{aid}/remove", immediateQuiz.id(), c2Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RemoveCandidateRequest("Violation"))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/attempts/{id}/review", c2Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ATTEMPT_TERMINATED"));

        MvcResult c3Start = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand3Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(immediateQuiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse c3Sess = objectMapper.readValue(
                c3Start.getResponse().getContentAsString(), AttemptSessionResponse.class);
        mockMvc.perform(post("/assessments/{id}/attempts/{aid}/reset", immediateQuiz.id(), c3Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/attempts/{id}/review", c3Sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand3Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ATTEMPT_ALREADY_FINALIZED"));

        // 2. SCHEDULED_AT assessment: remains withheld after endsAt until resultsReleaseAt is reached
        Instant schedEnd = now.plusSeconds(1800);
        Instant schedRelease = schedEnd.plusSeconds(3600);
        AssessmentResponse scheduledQuiz = createAndPublishWithPolicy(
                admin.getId(),
                "Scheduled Feedback Quiz",
                15,
                now.minusSeconds(60),
                schedEnd,
                ResultReleasePolicy.SCHEDULED_AT,
                schedRelease);
        invitationService.inviteCandidates(scheduledQuiz.id(), List.of(cand1.getEmail()), admin.getId());

        MvcResult schedStart = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(scheduledQuiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse schedSess = objectMapper.readValue(
                schedStart.getResponse().getContentAsString(), AttemptSessionResponse.class);
        mockMvc.perform(post("/attempts/{id}/submit", schedSess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubmitAttemptRequest(schedSess.sessionId()))))
                .andExpect(status().isOk());

        // Window ends (ends_at < NOW), but results_release_at is still in the future -> still withheld!
        jdbcTemplate.update(
                "UPDATE assessments SET starts_at = NOW() - INTERVAL '2 hours', ends_at = NOW() - INTERVAL '10 minutes' WHERE id = ?",
                scheduledQuiz.id());
        mockMvc.perform(get("/attempts/{id}", schedSess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultsReleased").value(false))
                .andExpect(jsonPath("$.resultReleaseAt").value(schedRelease.toString()));
        mockMvc.perform(get("/attempts/{id}/review", schedSess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isConflict());

        // Once results_release_at passes -> unlocked!
        jdbcTemplate.update(
                "UPDATE assessments SET results_release_at = NOW() - INTERVAL '1 minute' WHERE id = ?",
                scheduledQuiz.id());
        mockMvc.perform(get("/attempts/{id}", schedSess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultsReleased").value(true));
        mockMvc.perform(get("/attempts/{id}/review", schedSess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxScore").value(2.00));
    }

    @Test
    void releaseResultsNowGatesStatesUnlocksEndedScheduledAssessmentAndClearsOnUnpublish() throws Exception {
        User admin = createUser("api-manual-rel-admin@example.com", Role.ADMIN);
        User cand = createUser("api-manual-rel-cand@example.com", Role.CANDIDATE);
        String adminToken = jwtService.generateAccessToken(admin);
        String candToken = jwtService.generateAccessToken(cand);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant start = now.minusSeconds(60);
        Instant end = now.plusSeconds(1800);
        Instant futureRelease = end.plusSeconds(7200);

        // 1. DRAFT rejects release-results with 409
        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest(
                        "Manual Release Draft", "Desc", "Rules", 15, start, end,
                        ResultReleasePolicy.SCHEDULED_AT, futureRelease),
                admin.getId());
        mockMvc.perform(post("/assessments/{id}/release-results", draft.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(draft.lockVersion()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_INVALID_STATE"));

        // 1b. UPCOMING published assessment rejects release-results with 409
        AssessmentResponse upcomingQuiz = createAndPublishWithPolicy(
                admin.getId(),
                "Manual Release Upcoming",
                15,
                now.plusSeconds(600),
                now.plusSeconds(3600),
                ResultReleasePolicy.SCHEDULED_AT,
                now.plusSeconds(7200));
        mockMvc.perform(post("/assessments/{id}/release-results", upcomingQuiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(upcomingQuiz.lockVersion()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_INVALID_STATE"));

        // Publish scheduled assessment
        AssessmentResponse publishedLive = createAndPublishWithPolicy(
                admin.getId(),
                "Manual Release Quiz",
                15,
                start,
                end,
                ResultReleasePolicy.SCHEDULED_AT,
                futureRelease);
        invitationService.inviteCandidates(publishedLive.id(), List.of(cand.getEmail()), admin.getId());

        // Candidate cannot call release-results -> 403
        mockMvc.perform(post("/assessments/{id}/release-results", publishedLive.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(publishedLive.lockVersion()))))
                .andExpect(status().isForbidden());

        // 2. LIVE assessment rejects release-results with 409
        mockMvc.perform(post("/assessments/{id}/release-results", publishedLive.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(publishedLive.lockVersion()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_INVALID_STATE"));

        // Candidate starts and submits attempt while LIVE
        MvcResult startRes = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(publishedLive.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse sess = objectMapper.readValue(
                startRes.getResponse().getContentAsString(), AttemptSessionResponse.class);
        mockMvc.perform(post("/attempts/{id}/submit", sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubmitAttemptRequest(sess.sessionId()))))
                .andExpect(status().isOk());

        // Move window to ENDED (results_release_at still in future)
        jdbcTemplate.update(
                "UPDATE assessments SET starts_at = NOW() - INTERVAL '2 hours', ends_at = NOW() - INTERVAL '10 minutes' WHERE id = ?",
                publishedLive.id());

        // 3. Stale lockVersion -> 409 OPTIMISTIC_LOCK_CONFLICT
        mockMvc.perform(post("/assessments/{id}/release-results", publishedLive.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(publishedLive.lockVersion() + 99))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        // 4. Valid release-results on ENDED assessment -> 200 and unlocks candidate review
        MvcResult releaseRes = mockMvc.perform(post("/assessments/{id}/release-results", publishedLive.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(publishedLive.lockVersion()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultsReleasedAt").isNotEmpty())
                .andReturn();
        long afterReleaseVersion = objectMapper.readTree(releaseRes.getResponse().getContentAsString())
                .get("lockVersion").asLong();

        // Candidate now sees resultsReleased=true and can fetch /review
        mockMvc.perform(get("/attempts/{id}", sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultsReleased").value(true));
        mockMvc.perform(get("/attempts/{id}/review", sess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxScore").value(2.00));

        // 5. Repeating release-results on already-released assessment -> 409
        mockMvc.perform(post("/assessments/{id}/release-results", publishedLive.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(afterReleaseVersion))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_INVALID_STATE"));

        // 6. Zero-attempt ENDED assessment: release-results on ARCHIVED works, and Unpublish on PUBLISHED clears resultsReleasedAt
        AssessmentResponse zeroAttemptQuiz = createAndPublishWithPolicy(
                admin.getId(),
                "Zero Attempt Release Quiz",
                15,
                start,
                end,
                ResultReleasePolicy.SCHEDULED_AT,
                futureRelease);
        jdbcTemplate.update(
                "UPDATE assessments SET starts_at = NOW() - INTERVAL '2 hours', ends_at = NOW() - INTERVAL '10 minutes' WHERE id = ?",
                zeroAttemptQuiz.id());

        MvcResult zeroReleaseRes = mockMvc.perform(post("/assessments/{id}/release-results", zeroAttemptQuiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(zeroAttemptQuiz.lockVersion()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultsReleasedAt").isNotEmpty())
                .andReturn();
        long zeroVersion = objectMapper.readTree(zeroReleaseRes.getResponse().getContentAsString())
                .get("lockVersion").asLong();

        mockMvc.perform(post("/assessments/{id}/unpublish", zeroAttemptQuiz.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(zeroVersion))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.resultsReleasedAt").isEmpty());

        // Also verify ARCHIVED ended assessment can be manually released
        AssessmentResponse archivedReleaseQuiz = createAndPublishWithPolicy(
                admin.getId(),
                "Archived Release Quiz",
                15,
                start,
                end,
                ResultReleasePolicy.SCHEDULED_AT,
                futureRelease);
        AssessmentResponse archived = assessmentService.archiveAssessment(
                archivedReleaseQuiz.id(), new AssessmentActionRequest(archivedReleaseQuiz.lockVersion()));
        jdbcTemplate.update(
                "UPDATE assessments SET starts_at = NOW() - INTERVAL '2 hours', ends_at = NOW() - INTERVAL '10 minutes' WHERE id = ?",
                archived.id());
        mockMvc.perform(post("/assessments/{id}/release-results", archived.id())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(archived.lockVersion()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"))
                .andExpect(jsonPath("$.resultsReleasedAt").isNotEmpty());
    }

    @Test
    void attemptStatusReportsNonLeakingAnsweredCountAndCandidateListReportsReleaseFlags() throws Exception {
        User admin = createUser("api-summary-admin@example.com", Role.ADMIN);
        User cand = createUser("api-summary-cand@example.com", Role.CANDIDATE);
        String candToken = jwtService.generateAccessToken(cand);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant start = now.minusSeconds(60);
        Instant end = now.plusSeconds(3600);

        // Two-question AFTER_WINDOW_ENDS quiz
        Topic topic = new Topic();
        topic.setName("Summary Topic");
        topic.setSlug(UUID.randomUUID().toString());
        UUID topicId = topicRepository.saveAndFlush(topic).getId();
        UUID mcq1 = savePublishedMcq(topicId, "Q1 prompt");
        UUID mcq2 = savePublishedMcq(topicId, "Q2 prompt");

        AssessmentResponse pendingDraft = assessmentService.createAssessment(
                new CreateAssessmentRequest(
                        "Pending Summary Quiz", "Desc", "Rules", 30, start, end,
                        ResultReleasePolicy.AFTER_WINDOW_ENDS, null),
                admin.getId());
        AssessmentResponse pendingWithQ = assessmentService.replaceQuestions(
                pendingDraft.id(),
                new ReplaceAssessmentQuestionsRequest(
                        pendingDraft.lockVersion(),
                        List.of(
                                new AssessmentQuestionItemRequest(mcq1, BigDecimal.ONE, BigDecimal.ZERO),
                                new AssessmentQuestionItemRequest(mcq2, BigDecimal.ONE, BigDecimal.ZERO))));
        AssessmentResponse pendingQuiz = assessmentService.publishAssessment(
                pendingWithQ.id(), new AssessmentActionRequest(pendingWithQ.lockVersion()));

        // One-question IMMEDIATELY_ON_SUBMIT quiz
        AssessmentResponse immediateQuiz = createAndPublishWithPolicy(
                admin.getId(),
                "Immediate Summary Quiz",
                15,
                start,
                end,
                ResultReleasePolicy.IMMEDIATELY_ON_SUBMIT,
                null);

        invitationService.inviteCandidates(pendingQuiz.id(), List.of(cand.getEmail()), admin.getId());
        invitationService.inviteCandidates(immediateQuiz.id(), List.of(cand.getEmail()), admin.getId());

        // Start pendingQuiz: answer Q1, answer Q2, then clear Q2 -> answeredCount should be 1 out of 2
        MvcResult pendingStart = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(pendingQuiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse pendingSess = objectMapper.readValue(
                pendingStart.getResponse().getContentAsString(), AttemptSessionResponse.class);
        UUID pQ1 = pendingSess.paper().questions().get(0).questionSnapshotId();
        UUID pQ1Opt = pendingSess.paper().questions().get(0).options().getFirst().optionSnapshotId();
        UUID pQ2 = pendingSess.paper().questions().get(1).questionSnapshotId();
        UUID pQ2Opt = pendingSess.paper().questions().get(1).options().getFirst().optionSnapshotId();

        mockMvc.perform(put("/attempts/{id}/answers/{q}", pendingSess.attemptId(), pQ1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SaveAnswerRequest(
                                pendingSess.sessionId(), 1L, QuestionType.MCQ,
                                objectMapper.readTree("{\"selectedOptionIds\":[\"" + pQ1Opt + "\"]}")))))
                .andExpect(status().isOk());
        mockMvc.perform(put("/attempts/{id}/answers/{q}", pendingSess.attemptId(), pQ2)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SaveAnswerRequest(
                                pendingSess.sessionId(), 2L, QuestionType.MCQ,
                                objectMapper.readTree("{\"selectedOptionIds\":[\"" + pQ2Opt + "\"]}")))))
                .andExpect(status().isOk());
        mockMvc.perform(put("/attempts/{id}/answers/{q}", pendingSess.attemptId(), pQ2)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SaveAnswerRequest(
                                pendingSess.sessionId(), 3L, QuestionType.MCQ,
                                objectMapper.readTree("{\"selectedOptionIds\":[]}")))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/attempts/{id}/submit", pendingSess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubmitAttemptRequest(pendingSess.sessionId()))))
                .andExpect(status().isOk());

        // Check /attempts/{id} -> answeredCount=1, questionCount=2, no pre-release leaks
        MvcResult pendingStatusRes = mockMvc.perform(get("/attempts/{id}", pendingSess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answeredCount").value(1))
                .andExpect(jsonPath("$.questionCount").value(2))
                .andExpect(jsonPath("$.resultReleasePolicy").value("AFTER_WINDOW_ENDS"))
                .andExpect(jsonPath("$.resultsReleased").value(false))
                .andReturn();
        assertNoPreReleaseSecrets(pendingStatusRes.getResponse().getContentAsString());

        // Start & submit immediateQuiz
        MvcResult immStart = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(immediateQuiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse immSess = objectMapper.readValue(
                immStart.getResponse().getContentAsString(), AttemptSessionResponse.class);
        mockMvc.perform(post("/attempts/{id}/submit", immSess.attemptId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubmitAttemptRequest(immSess.sessionId()))))
                .andExpect(status().isOk());

        // /attempts list exposes resultsReleased=false for pendingQuiz and resultsReleased=true for immediateQuiz
        MvcResult listRes = mockMvc.perform(get("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn();
        var items = objectMapper.readTree(listRes.getResponse().getContentAsString()).get("items");
        for (var item : items) {
            UUID aid = UUID.fromString(item.get("assessmentId").asString());
            if (aid.equals(pendingQuiz.id())) {
                assertThat(item.get("resultsReleased").asBoolean()).isFalse();
                assertThat(item.get("resultReleaseAt").asString()).isEqualTo(end.toString());
            } else {
                assertThat(aid).isEqualTo(immediateQuiz.id());
                assertThat(item.get("resultsReleased").asBoolean()).isTrue();
                assertThat(item.get("resultReleaseAt").isNull()).isFalse();
            }
        }
    }

    private UUID savePublishedMcq(UUID topicId, String prompt) {
        Mcq mcq = new Mcq();
        mcq.setTopicId(topicId);
        mcq.setPromptMarkdown(prompt);
        mcq.setExplanationMarkdown("SECRET_EXPLANATION");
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
        return mcqRepository.saveAndFlush(mcq).getId();
    }

    private static void assertNoPreReleaseSecrets(String rawJson) {
        assertThat(rawJson)
                .doesNotContain("\"score\"")
                .doesNotContain("\"maxScore\"")
                .doesNotContain("\"correct\"")
                .doesNotContain("\"isCorrect\"")
                .doesNotContain("\"marksAwarded\"")
                .doesNotContain("\"explanationMarkdown\"")
                .doesNotContain("SECRET_EXPLANATION");
    }

    private User createUser(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setFullName("API Test User");
        user.setPasswordHash("hashed");
        user.setRole(role);
        user.setEmailVerified(true);
        user.setEnabled(true);
        return userRepository.saveAndFlush(user);
    }

    private AssessmentResponse createAndPublish(
            UUID adminId, String title, int durationMinutes, Instant startsAt, Instant endsAt) {
        return createAndPublishWithPolicy(
                adminId,
                title,
                durationMinutes,
                startsAt,
                endsAt,
                ResultReleasePolicy.AFTER_WINDOW_ENDS,
                null);
    }

    private AssessmentResponse createAndPublishWithPolicy(
            UUID adminId,
            String title,
            int durationMinutes,
            Instant startsAt,
            Instant endsAt,
            ResultReleasePolicy policy,
            Instant resultsReleaseAt) {
        Topic topic = new Topic();
        topic.setName(title + " Topic");
        topic.setSlug(UUID.randomUUID().toString());
        UUID topicId = topicRepository.saveAndFlush(topic).getId();

        Mcq mcq = new Mcq();
        mcq.setTopicId(topicId);
        mcq.setPromptMarkdown("Pick true");
        mcq.setExplanationMarkdown("SECRET_EXPLANATION");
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

        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest(
                        title, "Desc", "Rules", durationMinutes, startsAt, endsAt, policy, resultsReleaseAt),
                adminId);
        AssessmentResponse withQ = assessmentService.replaceQuestions(
                draft.id(),
                new ReplaceAssessmentQuestionsRequest(
                        draft.lockVersion(),
                        List.of(new AssessmentQuestionItemRequest(
                                mcqId, new BigDecimal("2.00"), new BigDecimal("0.50")))));
        return assessmentService.publishAssessment(
                withQ.id(), new AssessmentActionRequest(withQ.lockVersion()));
    }
}
