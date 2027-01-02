package com.stackup.assessment_service.assessment.controller;

import com.stackup.assessment_service.assessment.dto.AssessmentActionRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentOptionResponse;
import com.stackup.assessment_service.assessment.dto.AssessmentPageResponse;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionItemRequest;
import com.stackup.assessment_service.assessment.dto.AssessmentQuestionResponse;
import com.stackup.assessment_service.assessment.dto.AssessmentResponse;
import com.stackup.assessment_service.assessment.dto.AssessmentSummaryResponse;
import com.stackup.assessment_service.assessment.dto.CreateAssessmentRequest;
import com.stackup.assessment_service.assessment.dto.ReplaceAssessmentQuestionsRequest;
import com.stackup.assessment_service.assessment.dto.UpdateAssessmentRequest;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.AssessmentWindowState;
import com.stackup.assessment_service.assessment.model.ResultReleasePolicy;
import com.stackup.assessment_service.assessment.service.AssessmentService;
import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.config.CorsConfig;
import com.stackup.assessment_service.config.SecurityConfig;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.security.JwtAuthenticationFilter;
import com.stackup.assessment_service.security.SecurityErrorHandler;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AssessmentController.class)
@Import({
    SecurityConfig.class,
    CorsConfig.class,
    SecurityErrorHandler.class,
    JwtAuthenticationFilter.class
})
@ActiveProfiles("test")
class AssessmentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AssessmentService assessmentService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void enforcesAdminOnlyAccessOnEveryAssessmentEndpoint() throws Exception {
        UUID assessmentId = UUID.randomUUID();
        UUID mcqId = UUID.randomUUID();
        stubJwtUser(UUID.randomUUID(), "candidate@example.com", Role.CANDIDATE, "candidate.jwt");
        stubJwtUser(UUID.randomUUID(), "creator@example.com", Role.CREATOR, "creator.jwt");

        String createJson = objectMapper.writeValueAsString(
                new CreateAssessmentRequest("Aptitude Test", null, null, 30, null, null));
        String updateJson = objectMapper.writeValueAsString(
                new UpdateAssessmentRequest("Aptitude Test", null, null, 30, null, null, 0L));
        String questionsJson = objectMapper.writeValueAsString(
                new ReplaceAssessmentQuestionsRequest(
                        0L,
                        List.of(new AssessmentQuestionItemRequest(mcqId, BigDecimal.ONE, BigDecimal.ZERO))));
        String actionJson = objectMapper.writeValueAsString(new AssessmentActionRequest(0L));

        List<MockHttpServletRequestBuilder> requests = List.of(
                get("/assessments"),
                get("/assessments/{id}", assessmentId),
                post("/assessments").contentType(MediaType.APPLICATION_JSON).content(createJson),
                put("/assessments/{id}", assessmentId).contentType(MediaType.APPLICATION_JSON).content(updateJson),
                put("/assessments/{id}/questions", assessmentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionsJson),
                post("/assessments/{id}/publish", assessmentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionJson),
                post("/assessments/{id}/unpublish", assessmentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionJson),
                post("/assessments/{id}/archive", assessmentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionJson),
                delete("/assessments/{id}", assessmentId));

        for (MockHttpServletRequestBuilder builder : requests) {
            mockMvc.perform(cloneRequest(builder))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

            mockMvc.perform(cloneRequest(builder).header(HttpHeaders.AUTHORIZATION, "Bearer candidate.jwt"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

            mockMvc.perform(cloneRequest(builder).header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }

        verifyNoInteractions(assessmentService);
    }

    @Test
    void dtoValidationAndMalformedRequestsReturn400WithExpectedErrorCodes() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID assessmentId = UUID.randomUUID();
        stubJwtUser(adminId, "admin@example.com", Role.ADMIN, "admin.jwt");

        // Create: blank title & zero duration -> VALIDATION_ERROR
        mockMvc.perform(post("/assessments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAssessmentRequest("   ", null, null, 0, null, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.title").exists())
                .andExpect(jsonPath("$.fieldErrors.durationMinutes").exists());

        // Create: title > 200 chars -> VALIDATION_ERROR
        mockMvc.perform(post("/assessments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAssessmentRequest("a".repeat(201), null, null, 15, null, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.title").exists());

        // Update: missing lockVersion -> VALIDATION_ERROR
        mockMvc.perform(put("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAssessmentRequest("Valid", null, null, 30, null, null, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.lockVersion").exists());

        // Replace questions: null mcqId, marks <= 0, negativeMarks < 0, excess decimal precision -> VALIDATION_ERROR
        mockMvc.perform(put("/assessments/{id}/questions", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReplaceAssessmentQuestionsRequest(
                                        0L,
                                        List.of(
                                                new AssessmentQuestionItemRequest(null, BigDecimal.ZERO, new BigDecimal("-1.00")),
                                                new AssessmentQuestionItemRequest(UUID.randomUUID(), new BigDecimal("1.234"), BigDecimal.ZERO))))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors['questions[0].mcqId']").exists())
                .andExpect(jsonPath("$.fieldErrors['questions[0].marks']").exists())
                .andExpect(jsonPath("$.fieldErrors['questions[0].negativeMarks']").exists())
                .andExpect(jsonPath("$.fieldErrors['questions[1].marks']").exists());

        // Publish / unpublish / archive with missing lockVersion -> VALIDATION_ERROR
        for (String action : List.of("publish", "unpublish", "archive")) {
            mockMvc.perform(post("/assessments/{id}/" + action, assessmentId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.fieldErrors.lockVersion").exists());
        }

        // Malformed JSON / invalid UUID path / invalid enum query param -> BAD_REQUEST
        mockMvc.perform(post("/assessments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        mockMvc.perform(get("/assessments/not-a-uuid")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        mockMvc.perform(get("/assessments")
                        .param("status", "UNKNOWN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        verifyNoInteractions(assessmentService);
    }

    @Test
    void serviceErrorMappingAndSuccessResponsesMatchContract() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID assessmentId = UUID.randomUUID();
        stubJwtUser(adminId, "admin@example.com", Role.ADMIN, "admin.jwt");

        Instant now = Instant.now();
        AssessmentResponse sample = sampleResponse(assessmentId, AssessmentStatus.DRAFT, adminId, now);

        when(assessmentService.createAssessment(any(CreateAssessmentRequest.class), eq(adminId))).thenReturn(sample);
        mockMvc.perform(post("/assessments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateAssessmentRequest("Week 1 Quiz", "Desc", "Rules", 30, null, null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(assessmentId.toString()))
                .andExpect(jsonPath("$.status").value("DRAFT"));

        when(assessmentService.listAssessments(1, 20, AssessmentStatus.DRAFT, AssessmentWindowState.LIVE, "week", "title", "asc"))
                .thenReturn(new AssessmentPageResponse(
                        List.of(new AssessmentSummaryResponse(
                                assessmentId, "Week 1 Quiz", AssessmentStatus.DRAFT, AssessmentWindowState.LIVE,
                                30, now.minusSeconds(60), now.plusSeconds(3600), null, null,
                                ResultReleasePolicy.AFTER_WINDOW_ENDS, null, null,
                                1, BigDecimal.ONE, 0L, now, now)),
                        1, 20, 1, 1, false, true));
        mockMvc.perform(get("/assessments")
                        .param("page", "1")
                        .param("size", "20")
                        .param("status", "DRAFT")
                        .param("windowState", "LIVE")
                        .param("search", "week")
                        .param("sortBy", "title")
                        .param("sortDir", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(assessmentId.toString()));

        when(assessmentService.getAssessment(assessmentId)).thenThrow(new ResourceNotFoundException("Assessment not found"));
        mockMvc.perform(get("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        when(assessmentService.updateAssessment(eq(assessmentId), any()))
                .thenThrow(new ConflictException(ErrorCode.ASSESSMENT_NOT_EDITABLE, "Only draft assessments can be edited"));
        mockMvc.perform(put("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateAssessmentRequest("Updated", null, null, 30, null, null, 0L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_NOT_EDITABLE"));

        when(assessmentService.replaceQuestions(eq(assessmentId), any()))
                .thenThrow(new ConflictException(ErrorCode.MCQ_IN_USE, "MCQ deleted concurrently"));
        mockMvc.perform(put("/assessments/{id}/questions", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ReplaceAssessmentQuestionsRequest(0L, List.of()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MCQ_IN_USE"));

        when(assessmentService.publishAssessment(eq(assessmentId), any()))
                .thenThrow(new IllegalArgumentException("End time must be in the future"))
                .thenThrow(new ConflictException(ErrorCode.MCQ_NOT_PUBLISHED, "Non-published MCQ"))
                .thenThrow(new ObjectOptimisticLockingFailureException("Assessment", assessmentId));

        mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(0L))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(0L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MCQ_NOT_PUBLISHED"));

        mockMvc.perform(post("/assessments/{id}/publish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(0L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        when(assessmentService.unpublishAssessment(eq(assessmentId), any()))
                .thenThrow(new ConflictException(ErrorCode.ASSESSMENT_IN_USE, "Already has attempts"));
        mockMvc.perform(post("/assessments/{id}/unpublish", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(1L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_IN_USE"));

        when(assessmentService.archiveAssessment(eq(assessmentId), any()))
                .thenThrow(new ConflictException(ErrorCode.ASSESSMENT_INVALID_STATE, "Only published can be archived"));
        mockMvc.perform(post("/assessments/{id}/archive", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssessmentActionRequest(1L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_INVALID_STATE"));

        mockMvc.perform(delete("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isNoContent());
        verify(assessmentService).deleteAssessment(assessmentId);

        doThrow(new ConflictException(ErrorCode.ASSESSMENT_INVALID_STATE, "Only draft can be deleted"))
                .when(assessmentService).deleteAssessment(assessmentId);
        mockMvc.perform(delete("/assessments/{id}", assessmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSESSMENT_INVALID_STATE"));
    }

    @Test
    void rateLimitAnnotationsMatchReadAndWriteConventions() throws NoSuchMethodException {
        assertReadRateLimit(AssessmentController.class.getMethod(
                "listAssessments", int.class, int.class, AssessmentStatus.class,
                AssessmentWindowState.class, String.class, String.class, String.class));
        assertReadRateLimit(AssessmentController.class.getMethod("getAssessment", UUID.class));

        assertWriteRateLimit(AssessmentController.class.getMethod(
                "createAssessment", CreateAssessmentRequest.class, com.stackup.assessment_service.security.UserPrincipal.class));
        assertWriteRateLimit(AssessmentController.class.getMethod(
                "updateAssessment", UUID.class, UpdateAssessmentRequest.class));
        assertWriteRateLimit(AssessmentController.class.getMethod(
                "replaceQuestions", UUID.class, ReplaceAssessmentQuestionsRequest.class));
        assertWriteRateLimit(AssessmentController.class.getMethod(
                "publishAssessment", UUID.class, AssessmentActionRequest.class));
        assertWriteRateLimit(AssessmentController.class.getMethod(
                "unpublishAssessment", UUID.class, AssessmentActionRequest.class));
        assertWriteRateLimit(AssessmentController.class.getMethod(
                "archiveAssessment", UUID.class, AssessmentActionRequest.class));
        assertWriteRateLimit(AssessmentController.class.getMethod(
                "releaseResultsNow", UUID.class, AssessmentActionRequest.class));
        assertWriteRateLimit(AssessmentController.class.getMethod("deleteAssessment", UUID.class));
    }

    private static void assertReadRateLimit(Method method) {
        RateLimit rateLimit = method.getAnnotation(RateLimit.class);
        assertThat(rateLimit).isNotNull();
        assertThat(rateLimit.name()).isEqualTo("assessments-read");
        assertThat(rateLimit.algorithm()).isEqualTo(RateLimitAlgorithm.TOKEN_BUCKET);
        assertThat(rateLimit.limit()).isEqualTo(60);
        assertThat(rateLimit.window()).isEqualTo(1);
        assertThat(rateLimit.unit()).isEqualTo(ChronoUnit.MINUTES);
        assertThat(rateLimit.refillTokens()).isEqualTo(60);
        assertThat(rateLimit.failMode()).isEqualTo(RateLimitFailMode.FAIL_OPEN);
        assertThat(rateLimit.keyResolver()).isEqualTo(UserOrIpKeyResolver.class);
    }

    private static void assertWriteRateLimit(Method method) {
        RateLimit rateLimit = method.getAnnotation(RateLimit.class);
        assertThat(rateLimit).isNotNull();
        assertThat(rateLimit.name()).isEqualTo("assessments-admin-write");
        assertThat(rateLimit.algorithm()).isEqualTo(RateLimitAlgorithm.SLIDING_WINDOW);
        assertThat(rateLimit.limit()).isEqualTo(30);
        assertThat(rateLimit.window()).isEqualTo(1);
        assertThat(rateLimit.unit()).isEqualTo(ChronoUnit.MINUTES);
        assertThat(rateLimit.failMode()).isEqualTo(RateLimitFailMode.FAIL_CLOSED);
        assertThat(rateLimit.keyResolver()).isEqualTo(UserOrIpKeyResolver.class);
    }

    private static MockHttpServletRequestBuilder cloneRequest(MockHttpServletRequestBuilder source) throws Exception {
        var built = source.buildRequest(new org.springframework.mock.web.MockServletContext());
        String uri = built.getRequestURI();
        MockHttpServletRequestBuilder copy = switch (built.getMethod()) {
            case "GET" -> get(uri);
            case "POST" -> post(uri);
            case "PUT" -> put(uri);
            case "DELETE" -> delete(uri);
            default -> throw new IllegalArgumentException("Unsupported method: " + built.getMethod());
        };
        if (built.getContentType() != null) {
            copy.contentType(built.getContentType());
        }
        if (built.getContentAsByteArray() != null && built.getContentAsByteArray().length > 0) {
            copy.content(built.getContentAsByteArray());
        }
        return copy;
    }

    private AssessmentResponse sampleResponse(UUID assessmentId, AssessmentStatus status, UUID adminId, Instant now) {
        return new AssessmentResponse(
                assessmentId,
                "Week 1 Quiz",
                "Desc",
                "Rules",
                status,
                AssessmentWindowState.UNSCHEDULED,
                30,
                null,
                null,
                null,
                null,
                null,
                ResultReleasePolicy.AFTER_WINDOW_ENDS,
                null,
                null,
                0L,
                false,
                0L,
                BigDecimal.ONE,
                List.of(new AssessmentQuestionResponse(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        0,
                        BigDecimal.ONE,
                        BigDecimal.ZERO,
                        "Q?",
                        null,
                        McqDifficulty.EASY,
                        McqSelectionMode.SINGLE,
                        McqStatus.PUBLISHED,
                        false,
                        List.of(
                                new AssessmentOptionResponse(UUID.randomUUID(), 0, "A", true),
                                new AssessmentOptionResponse(UUID.randomUUID(), 1, "B", false)))),
                adminId,
                now,
                now);
    }

    private void stubJwtUser(UUID userId, String email, Role role, String token) {
        User user = new User();
        user.setId(userId);
        user.setEmail(email);
        user.setPasswordHash("hash");
        user.setFullName(role.name());
        user.setRole(role);
        user.setEnabled(true);
        user.setEmailVerified(true);

        when(jwtService.parseAccessToken(token)).thenReturn(new JwtService.JwtClaims(userId, email, role));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    }
}
