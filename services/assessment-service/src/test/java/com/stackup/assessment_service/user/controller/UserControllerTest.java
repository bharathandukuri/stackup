package com.stackup.assessment_service.user.controller;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.config.CorsConfig;
import com.stackup.assessment_service.config.SecurityConfig;
import com.stackup.assessment_service.security.JwtAuthenticationFilter;
import com.stackup.assessment_service.security.SecurityErrorHandler;
import com.stackup.assessment_service.user.dto.UserResponse;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import com.stackup.assessment_service.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserController.class)
@Import({
    SecurityConfig.class,
    CorsConfig.class,
    SecurityErrorHandler.class,
    JwtAuthenticationFilter.class
})
@ActiveProfiles("test")
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void endpointsRejectUnauthenticatedAndNonAdminUsers() throws Exception {
        mockMvc.perform(get("/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        UUID candidateId = UUID.randomUUID();
        stubJwtUser(candidateId, "candidate@example.com", Role.CANDIDATE, "candidate.jwt");

        mockMvc.perform(get("/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer candidate.jwt"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        UUID creatorId = UUID.randomUUID();
        stubJwtUser(creatorId, "creator@example.com", Role.CREATOR, "creator.jwt");

        mockMvc.perform(patch("/users/{id}/role", candidateId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminCanListUsersAndUpdateRoleAndStatus() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        stubJwtUser(adminId, "admin@example.com", Role.ADMIN, "admin.jwt");

        UserResponse target = new UserResponse(
                targetId, "target@example.com", "Target", Role.CANDIDATE, true, true, Instant.now());
        when(userService.listUsers()).thenReturn(List.of(target));

        mockMvc.perform(get("/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].email").value("target@example.com"));

        UserResponse promoted = new UserResponse(
                targetId, "target@example.com", "Target", Role.CREATOR, true, true, Instant.now());
        when(userService.updateRole(eq(targetId), eq(Role.CREATOR), eq(adminId))).thenReturn(promoted);

        mockMvc.perform(patch("/users/{id}/role", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"CREATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CREATOR"));

        UserResponse disabled = new UserResponse(
                targetId, "target@example.com", "Target", Role.CREATOR, false, true, Instant.now());
        when(userService.updateStatus(eq(targetId), eq(false), eq(adminId))).thenReturn(disabled);

        mockMvc.perform(patch("/users/{id}/status", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
    }

    @Test
    void adminValidationBadRequestAndNotFoundReturnExpectedErrorCodes() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        stubJwtUser(adminId, "admin@example.com", Role.ADMIN, "admin.jwt");

        // Missing required body fields -> VALIDATION_ERROR
        mockMvc.perform(patch("/users/{id}/role", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.role").isNotEmpty());

        // Invalid UUID path parameter -> BAD_REQUEST
        mockMvc.perform(patch("/users/not-a-uuid/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // Self-disable business rule -> BAD_REQUEST
        when(userService.updateStatus(adminId, false, adminId))
                .thenThrow(new IllegalArgumentException("You cannot disable your own account"));
        mockMvc.perform(patch("/users/{id}/status", adminId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // Missing user -> RESOURCE_NOT_FOUND
        UUID missingId = UUID.randomUUID();
        when(userService.updateRole(missingId, Role.CREATOR, adminId))
                .thenThrow(new ResourceNotFoundException("User not found"));
        mockMvc.perform(patch("/users/{id}/role", missingId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"CREATOR\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    private void stubJwtUser(UUID userId, String email, Role role, String token) {
        User user = new User();
        user.setId(userId);
        user.setEmail(email);
        user.setFullName(role.name());
        user.setPasswordHash("hash");
        user.setRole(role);
        user.setEnabled(true);
        user.setEmailVerified(true);

        when(jwtService.parseAccessToken(token))
                .thenReturn(new JwtService.JwtClaims(userId, email, role));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    }
}
