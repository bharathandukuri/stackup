package com.stackup.assessment_service.mcq.controller;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.config.CorsConfig;
import com.stackup.assessment_service.config.SecurityConfig;
import com.stackup.assessment_service.mcq.dto.BulkMcqActionResponse;
import com.stackup.assessment_service.mcq.dto.BulkMcqIdsRequest;
import com.stackup.assessment_service.mcq.dto.CreateMcqRequest;
import com.stackup.assessment_service.mcq.dto.McqOptionRequest;
import com.stackup.assessment_service.mcq.dto.McqOptionResponse;
import com.stackup.assessment_service.mcq.dto.McqPageResponse;
import com.stackup.assessment_service.mcq.dto.McqResponse;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.service.McqService;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = McqController.class)
@Import({
    SecurityConfig.class,
    CorsConfig.class,
    SecurityErrorHandler.class,
    JwtAuthenticationFilter.class
})
@ActiveProfiles("test")
class McqControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private McqService mcqService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void enforcesAdminOnlyAccessAcrossMcqEndpoints() throws Exception {
        UUID creatorId = UUID.randomUUID();
        stubJwtUser(creatorId, "creator@example.com", Role.CREATOR, "creator.jwt");

        mockMvc.perform(get("/mcqs"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(get("/mcqs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        MockMultipartFile payloadPart = new MockMultipartFile(
                "payload",
                "",
                MediaType.APPLICATION_JSON_VALUE,
                objectMapper.writeValueAsString(new CreateMcqRequest(
                        UUID.randomUUID(),
                        "Q?",
                        null,
                        List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                        McqDifficulty.EASY,
                        McqSelectionMode.SINGLE,
                        McqStatus.DRAFT,
                        Map.of()))
                        .getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/mcqs")
                        .file(payloadPart)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminEndpointsHandleCreateListConflictAndBulkActions() throws Exception {
        UUID adminId = UUID.randomUUID();
        stubJwtUser(adminId, "admin@example.com", Role.ADMIN, "admin.jwt");

        UUID topicId = UUID.randomUUID();
        UUID mcqId = UUID.randomUUID();
        McqResponse response = new McqResponse(
                mcqId,
                topicId,
                "Number System",
                null,
                "What is $2+2$?",
                null,
                McqDifficulty.EASY,
                McqSelectionMode.SINGLE,
                McqStatus.DRAFT,
                List.of(
                        new McqOptionResponse(UUID.randomUUID(), 0, "4", true),
                        new McqOptionResponse(UUID.randomUUID(), 1, "5", false)),
                0L,
                false,
                adminId,
                Instant.now(),
                Instant.now());

        when(mcqService.createMcq(any(CreateMcqRequest.class), any(), eq(adminId))).thenReturn(response);
        MockMultipartFile payloadPart = new MockMultipartFile(
                "payload",
                "",
                MediaType.APPLICATION_JSON_VALUE,
                objectMapper.writeValueAsString(new CreateMcqRequest(
                        topicId,
                        "What is $2+2$?",
                        null,
                        List.of(new McqOptionRequest("4", true), new McqOptionRequest("5", false)),
                        McqDifficulty.EASY,
                        McqSelectionMode.SINGLE,
                        McqStatus.DRAFT,
                        Map.of()))
                        .getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/mcqs")
                        .file(payloadPart)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(mcqId.toString()));

        when(mcqService.listMcqs(0, 10, null, null, null, null, "createdAt", "desc"))
                .thenReturn(new McqPageResponse(List.of(), 0, 10, 0, 0, false, false));
        mockMvc.perform(get("/mcqs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isOk());

        doThrow(new ConflictException(ErrorCode.MCQ_IN_USE, "MCQ is used in a published assessment"))
                .when(mcqService).deleteMcq(mcqId);
        mockMvc.perform(delete("/mcqs/{id}", mcqId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MCQ_IN_USE"));

        when(mcqService.bulkDelete(any(BulkMcqIdsRequest.class))).thenReturn(new BulkMcqActionResponse(1));
        mockMvc.perform(post("/mcqs/bulk/delete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new BulkMcqIdsRequest(List.of(mcqId)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(1));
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
