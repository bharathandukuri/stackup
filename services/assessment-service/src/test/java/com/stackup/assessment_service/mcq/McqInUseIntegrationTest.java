package com.stackup.assessment_service.mcq;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.mcq.dto.BulkMcqIdsRequest;
import com.stackup.assessment_service.mcq.dto.BulkMcqStatusRequest;
import com.stackup.assessment_service.mcq.dto.BulkMcqTopicRequest;
import com.stackup.assessment_service.mcq.dto.CreateMcqRequest;
import com.stackup.assessment_service.mcq.dto.McqOptionRequest;
import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.mcq.service.McqUsageGuard;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.dto.CreateTopicRequest;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class McqInUseIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private McqRepository mcqRepository;

    @MockitoBean
    private McqUsageGuard mcqUsageGuard;

    @Test
    void bulkActionContainingOneInUseIdChangesNothing() throws Exception {
        String adminJwt = createAdminJwt();
        UUID topicA = createTopic(adminJwt, "Subject A", 0);
        UUID topicB = createTopic(adminJwt, "Subject B", 1);

        UUID freeId = createMcq(adminJwt, topicA, "Free question");
        UUID inUseId = createMcq(adminJwt, topicA, "In-use question");

        when(mcqUsageGuard.isAnyUsedInAssessment(any())).thenAnswer(inv -> {
            Collection<UUID> ids = inv.getArgument(0);
            return ids.contains(inUseId);
        });
        when(mcqUsageGuard.isUsedInAnyAssessment(inUseId)).thenReturn(true);

        mockMvc.perform(post("/mcqs/bulk/delete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new BulkMcqIdsRequest(List.of(freeId, inUseId)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MCQ_IN_USE"));

        Mcq untouchedFree = mcqRepository.findById(freeId).orElseThrow();
        Mcq untouchedInUse = mcqRepository.findById(inUseId).orElseThrow();
        assertThat(untouchedFree.getTopicId()).isEqualTo(topicA);
        assertThat(untouchedFree.getStatus()).isEqualTo(McqStatus.PUBLISHED);
        assertThat(untouchedInUse.getTopicId()).isEqualTo(topicA);
        assertThat(untouchedInUse.getStatus()).isEqualTo(McqStatus.PUBLISHED);

        // Bulk status changes (DRAFT / ARCHIVED) and topic moves are allowed because snapshots isolate published assessments
        mockMvc.perform(post("/mcqs/bulk/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BulkMcqStatusRequest(List.of(freeId, inUseId), McqStatus.DRAFT))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(2));

        mockMvc.perform(post("/mcqs/bulk/topic")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BulkMcqTopicRequest(List.of(freeId, inUseId), topicB))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(2));

        mockMvc.perform(post("/mcqs/bulk/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BulkMcqStatusRequest(List.of(freeId, inUseId), McqStatus.ARCHIVED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(2));
    }

    private UUID createTopic(String adminJwt, String name, int order) throws Exception {
        MvcResult res = mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest(name, null, null, null, order))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asString());
    }

    private UUID createMcq(String adminJwt, UUID topicId, String prompt) throws Exception {
        CreateMcqRequest req = new CreateMcqRequest(
                topicId,
                prompt,
                null,
                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                McqDifficulty.MEDIUM,
                McqSelectionMode.SINGLE,
                McqStatus.PUBLISHED,
                Map.of());
        MvcResult res = mockMvc.perform(multipart("/mcqs")
                        .file(new MockMultipartFile(
                                "payload",
                                "",
                                MediaType.APPLICATION_JSON_VALUE,
                                objectMapper.writeValueAsString(req).getBytes(StandardCharsets.UTF_8)))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asString());
    }

    private String createAdminJwt() {
        User user = new User();
        user.setEmail("inuse-admin@example.com");
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setFullName("Admin");
        user.setRole(Role.ADMIN);
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(Instant.now());
        return jwtService.generateAccessToken(userRepository.saveAndFlush(user));
    }
}
