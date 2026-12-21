package com.stackup.assessment_service.user.controller;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.config.CorsConfig;
import com.stackup.assessment_service.config.SecurityConfig;
import com.stackup.assessment_service.security.JwtAuthenticationFilter;
import com.stackup.assessment_service.security.SecurityErrorHandler;
import com.stackup.assessment_service.user.dto.BulkUserActionResponse;
import com.stackup.assessment_service.user.dto.BulkUserIdsRequest;
import com.stackup.assessment_service.user.dto.BulkUserStatusRequest;
import com.stackup.assessment_service.user.dto.CreateUserRequest;
import com.stackup.assessment_service.user.dto.UpdateUserRequest;
import com.stackup.assessment_service.user.dto.UserPageResponse;
import com.stackup.assessment_service.user.dto.UserQuery;
import com.stackup.assessment_service.user.dto.UserResponse;
import com.stackup.assessment_service.user.dto.UserStatsResponse;
import com.stackup.assessment_service.user.exception.EmailAlreadyExistsException;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

        mockMvc.perform(post("/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"password\":\"Password123!\",\"fullName\":\"New User\",\"role\":\"CANDIDATE\",\"emailVerified\":true,\"mustChangePassword\":true}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(put("/users/{id}", candidateId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new@example.com\",\"fullName\":\"New User\",\"role\":\"CANDIDATE\",\"enabled\":true,\"emailVerified\":true,\"mustChangePassword\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(delete("/users/{id}", candidateId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/users/{id}/resend-verification", candidateId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/users/bulk/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[\"" + candidateId + "\"],\"enabled\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/users/bulk/delete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer creator.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[\"" + candidateId + "\"]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminCanListCreateEditDeleteAndUpdateUsers() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        stubJwtUser(adminId, "admin@example.com", Role.ADMIN, "admin.jwt");

        UserResponse target = new UserResponse(
                targetId, "target@example.com", "Target", Role.CANDIDATE, true, true, false, Instant.now());
        UserStatsResponse stats = new UserStatsResponse(12, 10, 2, 9, 3, 1, 2, 9);
        UserPageResponse pageResponse = new UserPageResponse(
                List.of(target), 1, 5, 12, 3, false, false, stats);
        when(userService.listUsers(any(UserQuery.class))).thenReturn(pageResponse);

        mockMvc.perform(get("/users")
                        .param("page", "1")
                        .param("size", "5")
                        .param("search", "target")
                        .param("roles", "CANDIDATE")
                        .param("enabled", "true")
                        .param("emailVerified", "true")
                        .param("sortBy", "user")
                        .param("sortDir", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].email").value("target@example.com"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").value(12))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.stats.total").value(12));

        verify(userService).listUsers(new UserQuery(
                1, 5, "target", List.of(Role.CANDIDATE), true, true, "user", "asc"));

        when(userService.getUser(targetId)).thenReturn(target);
        mockMvc.perform(get("/users/{id}", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(targetId.toString()))
                .andExpect(jsonPath("$.email").value("target@example.com"));

        UserResponse promoted = new UserResponse(
                targetId, "target@example.com", "Target", Role.CREATOR, true, true, false, Instant.now());
        when(userService.updateRole(eq(targetId), eq(Role.CREATOR), eq(adminId))).thenReturn(promoted);

        mockMvc.perform(patch("/users/{id}/role", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"CREATOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CREATOR"));

        UserResponse disabled = new UserResponse(
                targetId, "target@example.com", "Target", Role.CREATOR, false, true, false, Instant.now());
        when(userService.updateStatus(eq(targetId), eq(false), eq(adminId))).thenReturn(disabled);

        mockMvc.perform(patch("/users/{id}/status", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        UUID createdId = UUID.randomUUID();
        UserResponse created = new UserResponse(
                createdId, "created@example.com", "Created User", Role.CREATOR, true, true, true, Instant.now());
        when(userService.createUser(any(CreateUserRequest.class))).thenReturn(created);

        mockMvc.perform(post("/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"created@example.com\",\"password\":\"Password123!\",\"fullName\":\"Created User\",\"role\":\"CREATOR\",\"emailVerified\":true,\"mustChangePassword\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(createdId.toString()))
                .andExpect(jsonPath("$.email").value("created@example.com"))
                .andExpect(jsonPath("$.role").value("CREATOR"));

        UserResponse edited = new UserResponse(
                targetId, "edited@example.com", "Edited User", Role.CREATOR, true, true, true, Instant.now());
        when(userService.updateUser(eq(targetId), any(UpdateUserRequest.class), eq(adminId))).thenReturn(edited);

        mockMvc.perform(put("/users/{id}", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"edited@example.com\",\"fullName\":\"Edited User\",\"role\":\"CREATOR\",\"enabled\":true,\"emailVerified\":true,\"mustChangePassword\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("edited@example.com"))
                .andExpect(jsonPath("$.fullName").value("Edited User"));

        mockMvc.perform(delete("/users/{id}", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isNoContent());

        verify(userService).deleteUser(targetId, adminId);

        doNothing().when(userService).resendVerificationEmail(targetId);
        mockMvc.perform(post("/users/{id}/resend-verification", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").isNotEmpty());

        when(userService.bulkUpdateStatus(eq(List.of(targetId)), eq(false), eq(adminId)))
                .thenReturn(new BulkUserActionResponse(1));
        mockMvc.perform(post("/users/bulk/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[\"" + targetId + "\"],\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(1));

        when(userService.bulkDeleteUsers(eq(List.of(targetId)), eq(adminId)))
                .thenReturn(new BulkUserActionResponse(1));
        mockMvc.perform(post("/users/bulk/delete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[\"" + targetId + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(1));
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

        // Self-modification business rules -> BAD_REQUEST
        when(userService.updateStatus(adminId, false, adminId))
                .thenThrow(new IllegalArgumentException("You cannot change your own account status"));
        mockMvc.perform(patch("/users/{id}/status", adminId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        when(userService.updateRole(adminId, Role.ADMIN, adminId))
                .thenThrow(new IllegalArgumentException("You cannot modify your own role"));
        mockMvc.perform(patch("/users/{id}/role", adminId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        when(userService.updateUser(eq(adminId), any(UpdateUserRequest.class), eq(adminId)))
                .thenThrow(new IllegalArgumentException("You cannot modify your own account details"));
        mockMvc.perform(put("/users/{id}", adminId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@example.com\",\"fullName\":\"Admin\",\"role\":\"ADMIN\",\"enabled\":true,\"emailVerified\":true,\"mustChangePassword\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        doThrow(new IllegalArgumentException("You cannot delete your own account"))
                .when(userService).deleteUser(adminId, adminId);
        mockMvc.perform(delete("/users/{id}", adminId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // Create & Edit user validation and duplicate conflict
        mockMvc.perform(post("/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bad-email\",\"password\":\"short\",\"fullName\":\"\",\"emailVerified\":true,\"mustChangePassword\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.email").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.fullName").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.role").isNotEmpty());

        mockMvc.perform(put("/users/{id}", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bad-email\",\"fullName\":\"\",\"role\":\"CANDIDATE\",\"enabled\":true,\"emailVerified\":true,\"mustChangePassword\":false,\"password\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.email").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.fullName").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty());

        mockMvc.perform(put("/users/{id}", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"valid@example.com\",\"fullName\":\"Valid\",\"role\":\"CANDIDATE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.enabled").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.emailVerified").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.mustChangePassword").isNotEmpty());

        when(userService.createUser(any(CreateUserRequest.class)))
                .thenThrow(new EmailAlreadyExistsException("An account with this email already exists"));
        mockMvc.perform(post("/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"dup@example.com\",\"password\":\"Password123!\",\"fullName\":\"Dup User\",\"role\":\"CANDIDATE\",\"emailVerified\":true,\"mustChangePassword\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));

        when(userService.updateUser(eq(targetId), any(UpdateUserRequest.class), eq(adminId)))
                .thenThrow(new EmailAlreadyExistsException("An account with this email already exists"));
        mockMvc.perform(put("/users/{id}", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"dup@example.com\",\"fullName\":\"Dup User\",\"role\":\"CANDIDATE\",\"enabled\":true,\"emailVerified\":true,\"mustChangePassword\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));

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

        doThrow(new ResourceNotFoundException("User not found"))
                .when(userService).deleteUser(missingId, adminId);
        mockMvc.perform(delete("/users/{id}", missingId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        // Boxed booleans in CreateUserRequest & whitespace password in UpdateUserRequest
        mockMvc.perform(post("/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"valid@example.com\",\"password\":\"Password123!\",\"fullName\":\"Valid\",\"role\":\"CANDIDATE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.emailVerified").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.mustChangePassword").isNotEmpty());

        mockMvc.perform(put("/users/{id}", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"valid@example.com\",\"fullName\":\"Valid\",\"role\":\"CANDIDATE\",\"enabled\":true,\"emailVerified\":true,\"mustChangePassword\":false,\"password\":\"        \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty());

        // Bulk & resend validation / business rules
        mockMvc.perform(post("/users/bulk/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.ids").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.enabled").isNotEmpty());

        mockMvc.perform(post("/users/bulk/delete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.ids").isNotEmpty());

        doThrow(new IllegalArgumentException("User email address is already verified"))
                .when(userService).resendVerificationEmail(targetId);
        mockMvc.perform(post("/users/{id}/resend-verification", targetId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer admin.jwt"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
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
