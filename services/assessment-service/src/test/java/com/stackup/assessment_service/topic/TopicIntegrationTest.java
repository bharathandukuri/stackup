package com.stackup.assessment_service.topic;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.dto.CreateTopicRequest;
import com.stackup.assessment_service.topic.dto.UpdateTopicRequest;
import com.stackup.assessment_service.topic.service.TopicService;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TopicIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TopicService topicService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void topicHierarchyEnforcesConstraintsOptimisticLocksAndSiblingUniqueness() throws Exception {
        String adminJwt = createUserAndJwt("topics-admin@example.com", Role.ADMIN);
        String creatorJwt = createUserAndJwt("topics-creator@example.com", Role.CREATOR);

        // Non-admin (CREATOR) is forbidden
        mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + creatorJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("Aptitude", null, null, null, 0))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Create Subject: Aptitude
        MvcResult aptitudeRes = mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("Aptitude", null, "Quantitative aptitude", null, 0))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("aptitude"))
                .andExpect(jsonPath("$.depth").value(0))
                .andExpect(jsonPath("$.lockVersion").value(0))
                .andReturn();
        UUID aptitudeId = UUID.fromString(
                objectMapper.readTree(aptitudeRes.getResponse().getContentAsString()).get("id").asString());

        // Create Subject: General Math
        MvcResult mathRes = mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("General Math", null, null, null, 1))))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mathId = UUID.fromString(
                objectMapper.readTree(mathRes.getResponse().getContentAsString()).get("id").asString());

        // Duplicate root subject case-insensitively is rejected with 409
        mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("aptitude", null, null, null, 2))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOPIC_ALREADY_EXISTS"));

        // Create Subtopics under Aptitude
        MvcResult numSysRes = mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("Number System", null, "Divisibility and primes", aptitudeId, 0))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.depth").value(1))
                .andExpect(jsonPath("$.parentId").value(aptitudeId.toString()))
                .andReturn();
        UUID numSysId = UUID.fromString(
                objectMapper.readTree(numSysRes.getResponse().getContentAsString()).get("id").asString());

        mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("Profit & Loss", null, null, aptitudeId, 1))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("profit-loss"));

        // Same subtopic name is allowed under a different parent subject
        mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("Number System", null, null, mathId, 0))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("number-system"));

        // Duplicate subtopic under the same parent fails
        mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("number system", null, null, aptitudeId, 2))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOPIC_ALREADY_EXISTS"));

        // 3rd nesting level rejected
        mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest("Primes", null, null, numSysId, 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // Tree query & search filtering
        mockMvc.perform(get("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roots", hasSize(2)))
                .andExpect(jsonPath("$.roots[0].children", hasSize(2)))
                .andExpect(jsonPath("$.flat", hasSize(5)));

        mockMvc.perform(get("/topics")
                        .param("search", "profit")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roots", hasSize(1)))
                .andExpect(jsonPath("$.roots[0].name").value("Aptitude"))
                .andExpect(jsonPath("$.roots[0].children", hasSize(1)));

        // Optimistic lock update + stale version failure
        MvcResult updatedRes = mockMvc.perform(put("/topics/{id}", numSysId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateTopicRequest("Number Systems", "number-systems", "Updated", aptitudeId, 0, 0L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lockVersion").value(1))
                .andReturn();
        JsonNode updatedJson = objectMapper.readTree(updatedRes.getResponse().getContentAsString());

        mockMvc.perform(put("/topics/{id}", numSysId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateTopicRequest("Stale Edit", "number-systems", null, aptitudeId, 0, 0L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        // Delete parent while it still has children fails; delete children then parent succeeds
        mockMvc.perform(delete("/topics/{id}", mathId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOPIC_IN_USE"));

        UUID mathChildId = UUID.fromString(
                objectMapper.readTree(mockMvc.perform(get("/topics/{id}", mathId)
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                        .get("children").get(0).get("id").asString());

        mockMvc.perform(delete("/topics/{id}", mathChildId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/topics/{id}", mathId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNoContent());

        org.assertj.core.api.Assertions.assertThat(updatedJson.get("name").asString()).isEqualTo("Number Systems");
    }

    @Test
    void nonAdminGets403AndUnauthenticatedGets401OnAllWriteEndpoints() throws Exception {
        String adminJwt = createUserAndJwt("rbac-admin@example.com", Role.ADMIN);
        String creatorJwt = createUserAndJwt("rbac-creator@example.com", Role.CREATOR);
        String candidateJwt = createUserAndJwt("rbac-candidate@example.com", Role.CANDIDATE);

        UUID topicId = UUID.fromString(
                createTopicAsAdmin(adminJwt, "Protected Subject", null, 0).get("id").asString());

        String createBody = objectMapper.writeValueAsString(
                new CreateTopicRequest("Unauthorized Topic", null, null, null, 1));
        String updateBody = objectMapper.writeValueAsString(
                new UpdateTopicRequest("Updated Subject", null, null, null, 0, 0L));

        // Unauthenticated requests get 401
        mockMvc.perform(post("/topics")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(put("/topics/{id}", topicId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(delete("/topics/{id}", topicId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        // Non-admin users (CREATOR and CANDIDATE) get 403 on all write endpoints
        for (String jwt : List.of(creatorJwt, candidateJwt)) {
            mockMvc.perform(post("/topics")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

            mockMvc.perform(put("/topics/{id}", topicId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateBody))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

            mockMvc.perform(delete("/topics/{id}", topicId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
    }

    @Test
    void topicWithChildrenCannotBeMovedUnderAnotherTopic() throws Exception {
        String adminJwt = createUserAndJwt("move-admin@example.com", Role.ADMIN);

        JsonNode parentWithChildren = createTopicAsAdmin(adminJwt, "Aptitude", null, 0);
        UUID parentId = UUID.fromString(parentWithChildren.get("id").asString());
        createTopicAsAdmin(adminJwt, "Percentages", parentId, 0);

        UUID otherRootId = UUID.fromString(
                createTopicAsAdmin(adminJwt, "Logical Reasoning", null, 1).get("id").asString());

        long lockVersion = parentWithChildren.get("lockVersion").asLong();
        mockMvc.perform(put("/topics/{id}", parentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateTopicRequest("Aptitude", "aptitude", null, otherRootId, 0, lockVersion))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOPIC_IN_USE"));

        mockMvc.perform(get("/topics/{id}", parentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depth").value(0))
                .andExpect(jsonPath("$.parentId").isEmpty());
    }

    @Test
    void updatingWithStaleLockVersionReturns409() throws Exception {
        String adminJwt = createUserAndJwt("lock-admin@example.com", Role.ADMIN);
        UUID topicId = UUID.fromString(
                createTopicAsAdmin(adminJwt, "Algebra", null, 0).get("id").asString());

        mockMvc.perform(put("/topics/{id}", topicId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateTopicRequest("Linear Algebra", "linear-algebra", null, null, 0, 0L))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lockVersion").value(1));

        mockMvc.perform(put("/topics/{id}", topicId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateTopicRequest("Stale Algebra", "stale-algebra", null, null, 0, 0L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"));
    }

    @Test
    void concurrentCreatesOfSameTopicNameOneSucceedsOtherGets409() throws Exception {
        String adminJwt = createUserAndJwt("race-create-admin@example.com", Role.ADMIN);
        String payload = objectMapper.writeValueAsString(
                new CreateTopicRequest("Concurrent Aptitude", null, "Race test", null, 0));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<MvcResult> task = () -> {
                ready.countDown();
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return mockMvc.perform(post("/topics")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                        .andReturn();
            };

            Future<MvcResult> first = pool.submit(task);
            Future<MvcResult> second = pool.submit(task);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            MvcResult res1 = first.get(10, TimeUnit.SECONDS);
            MvcResult res2 = second.get(10, TimeUnit.SECONDS);

            List<Integer> statuses = List.of(
                    res1.getResponse().getStatus(),
                    res2.getResponse().getStatus()).stream().sorted().toList();
            assertThat(statuses).containsExactly(201, 409);

            MvcResult conflictRes = res1.getResponse().getStatus() == 409 ? res1 : res2;
            assertThat(objectMapper.readTree(conflictRes.getResponse().getContentAsString())
                    .get("code").asString()).isEqualTo("TOPIC_ALREADY_EXISTS");
            assertThat(topicRepository.count()).isEqualTo(1L);
        }
    }

    @Test
    void deletingParentWhileChildIsBeingAddedReturns409() throws Exception {
        User admin = createUser("race-delete-admin@example.com", Role.ADMIN);
        String adminJwt = jwtService.generateAccessToken(admin);
        UUID parentId = UUID.fromString(
                createTopicAsAdmin(adminJwt, "Quantitative", null, 0).get("id").asString());

        CountDownLatch childFlushed = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Void> addChildTx = pool.submit(() -> {
                transactionTemplate.executeWithoutResult(status -> {
                    topicService.createTopic(
                            new CreateTopicRequest("In-Flight Subtopic", null, null, parentId, 0),
                            admin.getId());
                    childFlushed.countDown();

                    long deadline = System.currentTimeMillis() + 3000L;
                    while (System.currentTimeMillis() < deadline) {
                        Integer waitingDeletes = jdbcTemplate.queryForObject(
                                """
                                SELECT COUNT(*)
                                FROM pg_stat_activity
                                WHERE wait_event_type = 'Lock'
                                  AND state = 'active'
                                  AND query ILIKE '%delete from topics%'
                                """,
                                Integer.class);
                        if (waitingDeletes != null && waitingDeletes > 0) {
                            break;
                        }
                        try {
                            Thread.sleep(10L);
                        } catch (InterruptedException ignored) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                });
                return null;
            });

            Future<MvcResult> deleteParentCall = pool.submit(() -> {
                assertThat(childFlushed.await(5, TimeUnit.SECONDS)).isTrue();
                return mockMvc.perform(delete("/topics/{id}", parentId)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                        .andReturn();
            });

            addChildTx.get(10, TimeUnit.SECONDS);
            MvcResult deleteResult = deleteParentCall.get(10, TimeUnit.SECONDS);

            assertThat(deleteResult.getResponse().getStatus()).isEqualTo(409);
            assertThat(objectMapper.readTree(deleteResult.getResponse().getContentAsString())
                    .get("code").asString()).isEqualTo("TOPIC_IN_USE");
            assertThat(topicRepository.findById(parentId)).isPresent();
            assertThat(topicRepository.existsByParentId(parentId)).isTrue();
        }
    }

    private JsonNode createTopicAsAdmin(String adminJwt, String name, UUID parentId, int displayOrder)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest(name, null, null, parentId, displayOrder))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String createUserAndJwt(String email, Role role) {
        return jwtService.generateAccessToken(createUser(email, role));
    }

    private User createUser(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setFullName(role.name());
        user.setRole(role);
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(Instant.now());
        return userRepository.saveAndFlush(user);
    }
}
