package com.stackup.assessment_service.assessment;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.dto.UpdateAssessmentRequest;
import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.mcq.dto.CreateMcqRequest;
import com.stackup.assessment_service.mcq.dto.McqOptionRequest;
import com.stackup.assessment_service.mcq.dto.UpdateMcqRequest;
import com.stackup.assessment_service.mcq.dto.UpdateMcqStatusRequest;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.dto.CreateTopicRequest;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssessmentIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Test
    void publishValidationRejectsEachInvalidCaseOneAtATimeWithExpectedStatusAndCode() throws Exception {
        String adminJwt = createUserAndJwt("assess-val-admin@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Validation Topic");
        JsonNode mcq = createMcq(adminJwt, topicId, "Valid Question", McqStatus.PUBLISHED, null, null);
        UUID mcqId = UUID.fromString(mcq.get("id").asString());
        long mcqLockVersion = mcq.get("lockVersion").asLong();

        // Create draft with questions first, and NO dates
        JsonNode draft = createAssessment(adminJwt, new CreateAssessmentRequest(
                "Validation Exam", "Desc", "Read carefully", 30, null, null));
        UUID assessmentId = UUID.fromString(draft.get("id").asString());
        JsonNode withQuestions = replaceQuestions(
                adminJwt,
                assessmentId,
                draft.get("lockVersion").asLong(),
                List.of(new AssessmentQuestionItemRequest(mcqId, new BigDecimal("2.00"), new BigDecimal("0.50"))));
        long version = withQuestions.get("lockVersion").asLong();

        // Case 1: no dates (has valid questions & valid duration, only missing startsAt/endsAt)
        mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(version))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // Case 2: endsAt in the past (window >= duration, valid published question)
        Instant pastEnd = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant pastStart = pastEnd.minus(2, ChronoUnit.HOURS);
        JsonNode pastWindow = updateAssessment(
                adminJwt,
                assessmentId,
                new UpdateAssessmentRequest("Validation Exam", "Desc", "Read carefully", 30, pastStart, pastEnd, version));
        version = pastWindow.get("lockVersion").asLong();

        mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(version))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // Case 3: window shorter than duration (45-min future window vs 60-min duration)
        Instant futureStart = Instant.now().plus(1, ChronoUnit.HOURS);
        Instant futureEnd = futureStart.plus(45, ChronoUnit.MINUTES);
        JsonNode validSchedule = updateAssessment(
                adminJwt,
                assessmentId,
                new UpdateAssessmentRequest("Validation Exam", "Desc", "Read carefully", 30, futureStart, futureEnd, version));
        version = validSchedule.get("lockVersion").asLong();

        mockMvc.perform(put("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAssessmentRequest("Validation Exam", "Desc", "Read carefully", 60, futureStart, futureEnd, version))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        Assessment shortWindowDraft = assessmentRepository.findById(assessmentId).orElseThrow();
        shortWindowDraft.setDurationMinutes(60);
        shortWindowDraft = assessmentRepository.saveAndFlush(shortWindowDraft);
        version = shortWindowDraft.getLockVersion();

        mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(version))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        JsonNode restoredDuration = updateAssessment(
                adminJwt,
                assessmentId,
                new UpdateAssessmentRequest("Validation Exam", "Desc", "Read carefully", 30, futureStart, futureEnd, version));
        version = restoredDuration.get("lockVersion").asLong();

        // Case 4: no questions (valid future dates >= duration, 0 questions)
        JsonNode cleared = replaceQuestions(adminJwt, assessmentId, version, List.of());
        version = cleared.get("lockVersion").asLong();

        mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(version))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // Case 5: non-published MCQ (re-add published question, then move MCQ to DRAFT -> 409 MCQ_NOT_PUBLISHED)
        JsonNode reAdded = replaceQuestions(
                adminJwt,
                assessmentId,
                version,
                List.of(new AssessmentQuestionItemRequest(mcqId, new BigDecimal("2.00"), new BigDecimal("0.50"))));
        version = reAdded.get("lockVersion").asLong();

        MvcResult draftStatusRes = mockMvc.perform(patch("/mcqs/{id}/status", mcqId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateMcqStatusRequest(McqStatus.DRAFT, mcqLockVersion))))
                .andExpect(status().isOk())
                .andReturn();
        mcqLockVersion = objectMapper.readTree(draftStatusRes.getResponse().getContentAsString()).get("lockVersion").asLong();

        mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(version))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MCQ_NOT_PUBLISHED"));

        // Restoring MCQ to PUBLISHED lets publish succeed
        MvcResult pubStatusRes = mockMvc.perform(patch("/mcqs/{id}/status", mcqId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateMcqStatusRequest(McqStatus.PUBLISHED, mcqLockVersion))))
                .andExpect(status().isOk())
                .andReturn();
        mcqLockVersion = objectMapper.readTree(pubStatusRes.getResponse().getContentAsString()).get("lockVersion").asLong();

        assertThat(mcqLockVersion).isGreaterThanOrEqualTo(0L);
        mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(version))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));
    }

    @Test
    void draftGetShowsLiveEditsAndUnpublishedFlagsWhilePublishedGetShowsOnlySnapshot() throws Exception {
        String adminJwt = createUserAndJwt("assess-view-admin@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "View Behavior Topic");

        byte[] initialImg = validPng(16, 16, Color.BLUE);
        byte[] editedImg = validPng(20, 20, Color.GREEN);
        byte[] postPublishImg = validPng(24, 24, Color.RED);

        JsonNode initialMcq = createMcq(
                adminJwt,
                topicId,
                "Initial Prompt ![init](upload://img1)",
                McqStatus.PUBLISHED,
                "img1",
                initialImg);
        UUID mcqId = UUID.fromString(initialMcq.get("id").asString());
        long mcqVersion = initialMcq.get("lockVersion").asLong();

        Instant start = Instant.now().plus(1, ChronoUnit.HOURS);
        Instant end = start.plus(2, ChronoUnit.HOURS);
        JsonNode draft = createAssessment(adminJwt, new CreateAssessmentRequest(
                "Live vs Snapshot", "Initial desc", "Keep camera on", 45, start, end));
        UUID assessmentId = UUID.fromString(draft.get("id").asString());

        JsonNode draftWithQ = replaceQuestions(
                adminJwt,
                assessmentId,
                draft.get("lockVersion").asLong(),
                List.of(new AssessmentQuestionItemRequest(mcqId, new BigDecimal("4.00"), new BigDecimal("1.00"))));
        long assessmentVersion = draftWithQ.get("lockVersion").asLong();

        // Edit the live MCQ before publishing and archive it
        JsonNode updatedMcq = updateMcq(
                adminJwt,
                mcqId,
                topicId,
                "Live Edited Prompt ![edited](upload://img2)",
                McqStatus.ARCHIVED,
                mcqVersion,
                "img2",
                editedImg);
        mcqVersion = updatedMcq.get("lockVersion").asLong();
        String liveImageUrl = extractFirstMediaUrl(updatedMcq.get("promptMarkdown").asString());

        // GET on DRAFT shows live MCQ edit + ARCHIVED status + unpublished flags
        mockMvc.perform(get("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.hasUnpublishedQuestions").value(true))
                .andExpect(jsonPath("$.totalMarks").value(4.0))
                .andExpect(jsonPath("$.questions[0].promptMarkdown").value("Live Edited Prompt ![edited](" + liveImageUrl + ")"))
                .andExpect(jsonPath("$.questions[0].sourceMcqStatus").value("ARCHIVED"))
                .andExpect(jsonPath("$.questions[0].unpublishedWarning").value(true))
                .andExpect(jsonPath("$.questions[0].options[0].labelMarkdown").value("Updated A"))
                .andExpect(jsonPath("$.questions[0].options[1].labelMarkdown").value("Updated B"));

        // Make MCQ PUBLISHED again, check draft flags clear, and publish assessment
        MvcResult restoredMcqRes = mockMvc.perform(patch("/mcqs/{id}/status", mcqId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateMcqStatusRequest(McqStatus.PUBLISHED, mcqVersion))))
                .andExpect(status().isOk())
                .andReturn();
        mcqVersion = objectMapper.readTree(restoredMcqRes.getResponse().getContentAsString()).get("lockVersion").asLong();

        mockMvc.perform(get("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasUnpublishedQuestions").value(false))
                .andExpect(jsonPath("$.questions[0].sourceMcqStatus").value("PUBLISHED"))
                .andExpect(jsonPath("$.questions[0].unpublishedWarning").value(false));

        MvcResult publishedRes = mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(assessmentVersion))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andReturn();
        assessmentVersion = objectMapper.readTree(publishedRes.getResponse().getContentAsString())
                .get("lockVersion").asLong();

        // Now edit and archive the source MCQ AFTER publish
        updateMcq(
                adminJwt,
                mcqId,
                topicId,
                "Post-Publish Mutated Prompt ![mut](upload://img3)",
                McqStatus.ARCHIVED,
                mcqVersion,
                "img3",
                postPublishImg);

        // GET on PUBLISHED returns ONLY the frozen snapshot (not the post-publish prompt, options, or ARCHIVED flag)
        mockMvc.perform(get("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.hasUnpublishedQuestions").value(false))
                .andExpect(jsonPath("$.questions[0].promptMarkdown").value("Live Edited Prompt ![edited](" + liveImageUrl + ")"))
                .andExpect(jsonPath("$.questions[0].sourceMcqStatus").value("PUBLISHED"))
                .andExpect(jsonPath("$.questions[0].unpublishedWarning").value(false))
                .andExpect(jsonPath("$.questions[0].options[0].labelMarkdown").value("Updated A"));

        // Frozen published assessment rejects edits and deletes with clear conflict codes
        mockMvc.perform(put("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAssessmentRequest("Mutate", null, null, 45, start, end, assessmentVersion))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_NOT_EDITABLE"));

        mockMvc.perform(delete("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_INVALID_STATE"));

        // Deleting an MCQ referenced by the assessment fails with 409 MCQ_IN_USE
        mockMvc.perform(delete("/mcqs/{id}", mcqId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MCQ_IN_USE"));

        // Listing, unpublishing, archiving, and deleting a draft via HTTP
        mockMvc.perform(get("/assessments")
                        .param("status", "PUBLISHED")
                        .param("windowState", "UPCOMING")
                        .param("search", "Snapshot")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(assessmentId.toString()))
                .andExpect(jsonPath("$.items[0].questionCount").value(1));

        // Stale lockVersion on unpublish -> 409 OPTIMISTIC_LOCK_CONFLICT
        mockMvc.perform(post("/assessments/{id}/unpublish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(assessmentVersion + 99))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        MvcResult unpubRes = mockMvc.perform(post("/assessments/{id}/unpublish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(assessmentVersion))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        assertThat(objectMapper.readTree(unpubRes.getResponse().getContentAsString()).get("hasUnpublishedQuestions").asBoolean())
                .isTrue();

        mockMvc.perform(delete("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void resultReleasePolicyDefaultsPersistsAndValidatesScheduleBoundaries() throws Exception {
        String adminJwt = createUserAndJwt("assess-policy-admin@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Policy Topic");
        JsonNode mcq = createMcq(adminJwt, topicId, "Policy Question", McqStatus.PUBLISHED, null, null);
        UUID mcqId = UUID.fromString(mcq.get("id").asString());

        // 1. Default policy is AFTER_WINDOW_ENDS with null timestamps
        JsonNode defaultDraft = createAssessment(adminJwt, new CreateAssessmentRequest(
                "Default Policy Quiz", "Desc", null, 30, null, null));
        assertThat(defaultDraft.path("resultReleasePolicy").asString()).isEqualTo("AFTER_WINDOW_ENDS");
        assertThat(defaultDraft.path("resultsReleaseAt").isNull()).isTrue();
        assertThat(defaultDraft.path("resultsReleasedAt").isNull()).isTrue();

        UUID assessmentId = UUID.fromString(defaultDraft.get("id").asString());
        long version = defaultDraft.get("lockVersion").asLong();

        Instant start = Instant.now().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        Instant end = start.plus(2, ChronoUnit.HOURS);

        // 2. SCHEDULED_AT requires resultsReleaseAt
        mockMvc.perform(put("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Default Policy Quiz",
                                "durationMinutes", 30,
                                "startsAt", start.toString(),
                                "endsAt", end.toString(),
                                "resultReleasePolicy", "SCHEDULED_AT",
                                "lockVersion", version))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // 3. SCHEDULED_AT rejects resultsReleaseAt earlier than endsAt
        mockMvc.perform(put("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Default Policy Quiz",
                                "durationMinutes", 30,
                                "startsAt", start.toString(),
                                "endsAt", end.toString(),
                                "resultReleasePolicy", "SCHEDULED_AT",
                                "resultsReleaseAt", end.minusSeconds(60).toString(),
                                "lockVersion", version))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // 4. Non-scheduled policy rejects custom resultsReleaseAt
        mockMvc.perform(put("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Default Policy Quiz",
                                "durationMinutes", 30,
                                "startsAt", start.toString(),
                                "endsAt", end.toString(),
                                "resultReleasePolicy", "IMMEDIATELY_ON_SUBMIT",
                                "resultsReleaseAt", end.plusSeconds(60).toString(),
                                "lockVersion", version))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // 5. Valid SCHEDULED_AT >= endsAt persists through update and publish
        Instant scheduledReveal = end.plus(2, ChronoUnit.HOURS);
        MvcResult updatedRes = mockMvc.perform(put("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Scheduled Policy Quiz",
                                "durationMinutes", 30,
                                "startsAt", start.toString(),
                                "endsAt", end.toString(),
                                "resultReleasePolicy", "SCHEDULED_AT",
                                "resultsReleaseAt", scheduledReveal.toString(),
                                "lockVersion", version))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultReleasePolicy").value("SCHEDULED_AT"))
                .andExpect(jsonPath("$.resultsReleaseAt").value(scheduledReveal.toString()))
                .andExpect(jsonPath("$.resultsReleasedAt").isEmpty())
                .andReturn();
        version = objectMapper.readTree(updatedRes.getResponse().getContentAsString()).get("lockVersion").asLong();

        JsonNode withQ = replaceQuestions(
                adminJwt,
                assessmentId,
                version,
                List.of(new AssessmentQuestionItemRequest(mcqId, new BigDecimal("2.00"), BigDecimal.ZERO)));
        version = withQ.get("lockVersion").asLong();

        mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(version))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.resultReleasePolicy").value("SCHEDULED_AT"))
                .andExpect(jsonPath("$.resultsReleaseAt").value(scheduledReveal.toString()));
    }

    private UUID createTopic(String jwt, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateTopicRequest(name, null, null, null, 0))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asString());
    }

    private JsonNode createMcq(
            String jwt,
            UUID topicId,
            String prompt,
            McqStatus statusValue,
            String imageKey,
            byte[] pngBytes) throws Exception {
        Map<String, String> manifest = imageKey != null ? Map.of(imageKey, imageKey + ".png") : Map.of();
        CreateMcqRequest payload = new CreateMcqRequest(
                topicId,
                prompt,
                null,
                List.of(new McqOptionRequest("Option A", true), new McqOptionRequest("Option B", false)),
                McqDifficulty.MEDIUM,
                McqSelectionMode.SINGLE,
                statusValue,
                manifest);
        var builder = multipart("/mcqs").file(jsonPart(payload));
        if (imageKey != null && pngBytes != null) {
            builder.file(new MockMultipartFile("images", imageKey + ".png", "image/png", pngBytes));
        }
        MvcResult res = mockMvc.perform(builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode updateMcq(
            String jwt,
            UUID mcqId,
            UUID topicId,
            String prompt,
            McqStatus statusValue,
            long lockVersion,
            String imageKey,
            byte[] pngBytes) throws Exception {
        Map<String, String> manifest = imageKey != null ? Map.of(imageKey, imageKey + ".png") : Map.of();
        UpdateMcqRequest payload = new UpdateMcqRequest(
                topicId,
                prompt,
                null,
                List.of(new McqOptionRequest("Updated A", true), new McqOptionRequest("Updated B", false)),
                McqDifficulty.HARD,
                McqSelectionMode.SINGLE,
                statusValue,
                manifest,
                lockVersion);
        var builder = multipart(HttpMethod.PUT, "/mcqs/{id}", mcqId).file(jsonPart(payload));
        if (imageKey != null && pngBytes != null) {
            builder.file(new MockMultipartFile("images", imageKey + ".png", "image/png", pngBytes));
        }
        MvcResult res = mockMvc.perform(builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode createAssessment(String jwt, CreateAssessmentRequest req) throws Exception {
        MvcResult res = mockMvc.perform(post("/assessments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode updateAssessment(String jwt, UUID id, UpdateAssessmentRequest req) throws Exception {
        MvcResult res = mockMvc.perform(put("/assessments/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private JsonNode replaceQuestions(
            String jwt,
            UUID assessmentId,
            long lockVersion,
            List<AssessmentQuestionItemRequest> items) throws Exception {
        MvcResult res = mockMvc.perform(put("/assessments/{id}/questions", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReplaceAssessmentQuestionsRequest(lockVersion, items))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private MockMultipartFile jsonPart(Object value) throws Exception {
        return new MockMultipartFile(
                "payload",
                "",
                MediaType.APPLICATION_JSON_VALUE,
                objectMapper.writeValueAsString(value).getBytes(StandardCharsets.UTF_8));
    }

    private String extractFirstMediaUrl(String markdown) {
        int start = markdown.indexOf("/api/media/");
        int end = markdown.indexOf(")", start);
        return markdown.substring(start, end);
    }

    private String createUserAndJwt(String email, Role role) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            User u = new User();
            u.setEmail(email);
            u.setPasswordHash(passwordEncoder.encode("StrongPass123!"));
            u.setFullName(role.name());
            u.setRole(role);
            u.setEnabled(true);
            u.setEmailVerified(true);
            return userRepository.save(u);
        });
        return jwtService.generateAccessToken(user);
    }

    private static byte[] validPng(int width, int height, Color color) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }
}
