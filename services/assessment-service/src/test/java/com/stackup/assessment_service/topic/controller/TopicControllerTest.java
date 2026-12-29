package com.stackup.assessment_service.topic.controller;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.config.CorsConfig;
import com.stackup.assessment_service.config.SecurityConfig;
import com.stackup.assessment_service.security.JwtAuthenticationFilter;
import com.stackup.assessment_service.security.SecurityErrorHandler;
import com.stackup.assessment_service.topic.dto.CreateTopicRequest;
import com.stackup.assessment_service.topic.dto.TopicNodeResponse;
import com.stackup.assessment_service.topic.dto.TopicTreeResponse;
import com.stackup.assessment_service.topic.dto.UpdateTopicRequest;
import com.stackup.assessment_service.topic.service.TopicService;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TopicController.class)
@Import({
    SecurityConfig.class,
    CorsConfig.class,
    SecurityErrorHandler.class,
    JwtAuthenticationFilter.class
})
@ActiveProfiles("test")
class TopicControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TopicService topicService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void topicEndpointsRejectUnauthenticatedAndNonAdminUsers() throws Exception {
        mockMvc.perform(get("/topics"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        UUID candidateId = UUID.randomUUID();
        stubJwtUser(candidateId, "candidate@example.com", Role.CANDIDATE, "candidate.jwt");
        mockMvc.perform(get("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer candidate.jwt"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        UUID creatorId = UUID.randomUUID();
        stubJwtUser(creatorId, "creator@example.com", Role.CREATOR, "creator.jwt");
        mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("Aptitude", null, null, null, 0))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminCrudEndpointsValidateAndReturnExpectedResponses() throws Exception {
        UUID adminId = UUID.randomUUID();
        stubJwtUser(adminId, "admin@example.com", Role.ADMIN, "admin.jwt");

        UUID rootId = UUID.randomUUID();
        TopicNodeResponse rootNode = new TopicNodeResponse(
                rootId,
                "Aptitude",
                "aptitude",
                "Quantitative reasoning",
                null,
                0,
                0,
                0L,
                adminId,
                Instant.now(),
                Instant.now(),
                List.of());

        when(topicService.listTopics("apt")).thenReturn(new TopicTreeResponse(List.of(rootNode), List.of(rootNode)));
        mockMvc.perform(get("/topics")
                        .param("search", "apt")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roots[0].name").value("Aptitude"));

        when(topicService.getTopic(rootId)).thenReturn(rootNode);
        mockMvc.perform(get("/topics/{id}", rootId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("aptitude"));

        when(topicService.createTopic(any(CreateTopicRequest.class), eq(adminId))).thenReturn(rootNode);
        mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("Aptitude", null, "Quantitative reasoning", null, 0))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(rootId.toString()));

        // Validation failure: blank name & invalid slug
        mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("", "Invalid Slug!", null, null, 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.name").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.slug").isNotEmpty());

        TopicNodeResponse updated = new TopicNodeResponse(
                rootId,
                "Aptitude Updated",
                "aptitude",
                null,
                null,
                0,
                1,
                1L,
                adminId,
                Instant.now(),
                Instant.now(),
                List.of());
        when(topicService.updateTopic(eq(rootId), any(UpdateTopicRequest.class))).thenReturn(updated);
        mockMvc.perform(put("/topics/{id}", rootId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateTopicRequest("Aptitude Updated", "aptitude", null, null, 1, 0L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lockVersion").value(1));

        // Optimistic lock / in-use / not-found errors
        when(topicService.updateTopic(eq(rootId), any(UpdateTopicRequest.class)))
                .thenThrow(new ConflictException(ErrorCode.OPTIMISTIC_LOCK_CONFLICT, "Stale version"));
        mockMvc.perform(put("/topics/{id}", rootId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateTopicRequest("Aptitude", "aptitude", null, null, 1, 0L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        doThrow(new ConflictException(ErrorCode.TOPIC_IN_USE, "Topic has subtopics"))
                .when(topicService).deleteTopic(rootId);
        mockMvc.perform(delete("/topics/{id}", rootId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOPIC_IN_USE"));

        UUID missingId = UUID.randomUUID();
        doThrow(new ResourceNotFoundException("Topic not found")).when(topicService).getTopic(missingId);
        mockMvc.perform(get("/topics/{id}", missingId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        doNothing().when(topicService).deleteTopic(rootId);
        mockMvc.perform(delete("/topics/{id}", rootId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isNoContent());
        verify(topicService, times(2)).deleteTopic(rootId);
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

        when(jwtService.parseAccessToken(token))
                .thenReturn(new JwtService.JwtClaims(userId, email, role));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    }
}
