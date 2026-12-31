package com.stackup.assessment_service.attempt.controller;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentResponse;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.service.AssessmentService;
import com.stackup.assessment_service.attempt.dto.AttemptSessionResponse;
import com.stackup.assessment_service.attempt.dto.SaveAnswerRequest;
import com.stackup.assessment_service.attempt.dto.StartAttemptRequest;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@TestPropertySource(properties = "app.rate-limit.enabled=true")
class AttemptPerUserRateLimitIntegrationTest extends AbstractIntegrationTest {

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
    void rateLimitsArePerUserNotPerIpAndAllowHighFrequencyAutosaves() throws Exception {
        User admin = createUser("rl-admin@example.com", Role.ADMIN);
        User cand1 = createUser("rl-c1@example.com", Role.CANDIDATE);
        User cand2 = createUser("rl-c2@example.com", Role.CANDIDATE);

        String cand1Token = jwtService.generateAccessToken(cand1);
        String cand2Token = jwtService.generateAccessToken(cand2);

        String sharedCampusIp = "203.0.113.42";

        // 1. Candidate 1 exhausts the 60/min attempts-read bucket from the shared campus IP
        for (int i = 0; i < 60; i++) {
            mockMvc.perform(get("/attempts")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                            .header("X-Forwarded-For", sharedCampusIp))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand1Token)
                        .header("X-Forwarded-For", sharedCampusIp))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));

        // Candidate 2 on the EXACT same campus IP is NOT blocked!
        mockMvc.perform(get("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token)
                        .header("X-Forwarded-For", sharedCampusIp))
                .andExpect(status().isOk());

        // 2. Autosave allows > 60 rapid saves in 1 minute (configured at 240/min)
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        AssessmentResponse quiz = createAndPublish(
                admin.getId(), "Autosave Burst Quiz", 30,
                now.minusSeconds(60), now.plusSeconds(3600));
        invitationService.inviteCandidates(quiz.id(), List.of(cand2.getEmail()), admin.getId());

        MvcResult startRes = mockMvc.perform(post("/attempts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token)
                        .header("X-Forwarded-For", sharedCampusIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StartAttemptRequest(quiz.id()))))
                .andExpect(status().isOk())
                .andReturn();
        AttemptSessionResponse session = objectMapper.readValue(
                startRes.getResponse().getContentAsString(), AttemptSessionResponse.class);
        UUID q1Id = session.paper().questions().getFirst().questionSnapshotId();
        UUID optId = session.paper().questions().getFirst().options().getFirst().optionSnapshotId();
        String payloadJson = "{\"selectedOptionIds\":[\"" + optId + "\"]}";

        for (int seq = 1; seq <= 75; seq++) {
            mockMvc.perform(put("/attempts/{id}/answers/{q}", session.attemptId(), q1Id)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + cand2Token)
                            .header("X-Forwarded-For", sharedCampusIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new SaveAnswerRequest(
                                    session.sessionId(), seq, QuestionType.MCQ,
                                    objectMapper.readTree(payloadJson)))))
                    .andExpect(status().isOk());
        }
    }

    private User createUser(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setFullName("RL User");
        user.setPasswordHash("hashed");
        user.setRole(role);
        user.setEmailVerified(true);
        user.setEnabled(true);
        return userRepository.saveAndFlush(user);
    }

    private AssessmentResponse createAndPublish(
            UUID adminId, String title, int durationMinutes, Instant startsAt, Instant endsAt) {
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

        AssessmentResponse draft = assessmentService.createAssessment(
                new CreateAssessmentRequest(title, "Desc", "Rules", durationMinutes, startsAt, endsAt),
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
