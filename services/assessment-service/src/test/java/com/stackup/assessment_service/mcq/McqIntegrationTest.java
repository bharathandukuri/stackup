package com.stackup.assessment_service.mcq;

import com.stackup.assessment_service.auth.service.JwtService;
import com.stackup.assessment_service.mcq.dto.BulkMcqIdsRequest;
import com.stackup.assessment_service.mcq.dto.BulkMcqStatusRequest;
import com.stackup.assessment_service.mcq.dto.BulkMcqTopicRequest;
import com.stackup.assessment_service.mcq.dto.CreateMcqRequest;
import com.stackup.assessment_service.mcq.dto.McqOptionRequest;
import com.stackup.assessment_service.mcq.dto.UpdateMcqRequest;
import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqMediaRefRepository;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.mcq.service.MarkdownMediaService;
import com.stackup.assessment_service.mcq.service.McqService;
import com.stackup.assessment_service.mcq.service.McqUsageGuard;
import com.stackup.assessment_service.media.exception.MediaStorageException;
import com.stackup.assessment_service.media.repository.StoredFileRepository;
import com.stackup.assessment_service.media.service.MediaCleanupService;
import com.stackup.assessment_service.media.service.MediaDeletionService;
import com.stackup.assessment_service.media.service.MediaStorageBackend;
import com.stackup.assessment_service.media.service.MediaStorageService;
import com.stackup.assessment_service.media.service.MediaUsageGuard;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.dto.CreateTopicRequest;
import com.stackup.assessment_service.topic.service.TopicUsageGuard;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class McqIntegrationTest extends AbstractIntegrationTest {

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

    @Autowired
    private McqMediaRefRepository mcqMediaRefRepository;

    @Autowired
    private StoredFileRepository storedFileRepository;

    @Autowired
    private MediaCleanupService mediaCleanupService;

    @Autowired
    @Qualifier("mcqMediaUsageGuard")
    private MediaUsageGuard mediaUsageGuard;

    @Autowired
    private List<MediaUsageGuard> mediaUsageGuards;

    @Autowired
    private McqUsageGuard mcqUsageGuard;

    @Autowired
    private TopicUsageGuard topicUsageGuard;

    @Autowired
    private McqService mcqService;

    @Autowired
    private MarkdownMediaService markdownMediaService;

    @Autowired
    private MediaStorageService mediaStorageService;

    @Autowired
    private MediaDeletionService mediaDeletionService;

    @Autowired
    private MediaStorageBackend mediaStorageBackend;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void fullMultipartLifecycleFiltersRawHtmlAndPublicMediaServing() throws Exception {
        String adminJwt = createUserAndJwt("mcq-admin@example.com", Role.ADMIN);
        String creatorJwt = createUserAndJwt("mcq-creator@example.com", Role.CREATOR);

        // Non-admin rejected
        mockMvc.perform(get("/mcqs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + creatorJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        UUID subjectId = createTopic(adminJwt, "Aptitude", null, 0);
        UUID subtopicId = createTopic(adminJwt, "Probability", subjectId, 0);

        byte[] pngBytes = validPng(180, 100);
        byte[] webpBytes = validWebp(240, 120);

        String prompt = """
                Find probability $P(A)$ from diagram:

                ![tree](upload://prompt-img)

                External ref: <img src="https://cdn.example.com/static.png" alt="ext">

                ```md
                ![fake-in-code](upload://nonexistent)
                <img src="file:not-a-uuid">
                ```
                """;
        String explanation = "<div class=\"callout\">Shared <img src=\"upload://prompt-img\" /> & math $$\\frac{1}{2}$$.</div>";

        CreateMcqRequest payload = new CreateMcqRequest(
                subtopicId,
                prompt,
                explanation,
                List.of(
                        new McqOptionRequest("Option A <img src=\"upload://opt-img\" />", true),
                        new McqOptionRequest("Option B $x=2$", false)),
                McqDifficulty.HARD,
                McqSelectionMode.SINGLE,
                McqStatus.PUBLISHED,
                Map.of(
                        "prompt-img", "tree.png",
                        "opt-img", "opt.webp"));

        MvcResult createRes = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(payload))
                        .file(new MockMultipartFile("images", "tree.png", "image/png", pngBytes))
                        .file(new MockMultipartFile("images", "opt.webp", "image/webp", webpBytes))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.topicId").value(subtopicId.toString()))
                .andExpect(jsonPath("$.topicName").value("Probability"))
                .andExpect(jsonPath("$.parentTopicId").value(subjectId.toString()))
                .andExpect(jsonPath("$.difficulty").value("HARD"))
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        UUID mcqId = UUID.fromString(created.get("id").asString());

        assertThat(storedFileRepository.count()).isEqualTo(2L);
        assertThat(mcqMediaRefRepository.findAllByIdMcqId(mcqId)).hasSize(2);

        // Response expands file:<id> -> /api/media/<id> while keeping raw HTML, external URL, and code blocks verbatim
        String responsePrompt = created.get("promptMarkdown").asString();
        String responseExplanation = created.get("explanationMarkdown").asString();
        String responseOpt0 = created.get("options").get(0).get("labelMarkdown").asString();

        assertThat(responsePrompt).contains("![tree](/api/media/");
        assertThat(responsePrompt).contains("https://cdn.example.com/static.png");
        assertThat(responsePrompt).contains("![fake-in-code](upload://nonexistent)");
        assertThat(responsePrompt).contains("<img src=\"file:not-a-uuid\">");
        assertThat(responseExplanation).contains("<div class=\"callout\">Shared <img src=\"/api/media/");
        assertThat(responseOpt0).contains("<img src=\"/api/media/");

        // Canonical DB text stores file:<id> rather than /api/media/<id> or upload://
        Mcq persisted = mcqRepository.findById(mcqId).orElseThrow();
        assertThat(persisted.getPromptMarkdown()).contains("![tree](file:");
        assertThat(persisted.getPromptMarkdown()).doesNotContain("![tree](/api/media/");
        assertThat(persisted.getPromptMarkdown()).doesNotContain("![tree](upload://");
        assertThat(persisted.getExplanationMarkdown()).contains("<img src=\"file:");

        // Both stored images are publicly servable at /media/{id}
        for (var ref : mcqMediaRefRepository.findAllByIdMcqId(mcqId)) {
            mockMvc.perform(get("/media/{id}", ref.getId().getFileId()))
                    .andExpect(status().isOk());
        }

        // Filtering by parent subjectId returns MCQs in child subtopics
        mockMvc.perform(get("/mcqs")
                        .param("topicId", subjectId.toString())
                        .param("difficulty", "HARD")
                        .param("status", "PUBLISHED")
                        .param("search", "diagram")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(mcqId.toString()));

        // Real TopicUsageGuard prevents deleting a topic with an MCQ, then allows after MCQ removal
        assertThat(topicUsageGuard.isTopicInUse(subtopicId)).isTrue();
        mockMvc.perform(delete("/topics/{id}", subtopicId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOPIC_IN_USE"));

        mockMvc.perform(delete("/mcqs/{id}", mcqId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNoContent());

        assertThat(topicUsageGuard.isTopicInUse(subtopicId)).isFalse();
        mockMvc.perform(delete("/topics/{id}", subtopicId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNoContent());
    }

    @Test
    void cleanupNeverRemovesReferencedImageIncludingSharedImageAfterOneMcqDeleted() throws Exception {
        String adminJwt = createUserAndJwt("shared-admin@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Geometry", null, 0);
        byte[] sharedPng = validPng(160, 90);

        // MCQ #1 uploads shared image
        CreateMcqRequest req1 = new CreateMcqRequest(
                topicId,
                "Circle ![circle](upload://c1)",
                null,
                List.of(new McqOptionRequest("Pi", true), new McqOptionRequest("E", false)),
                McqDifficulty.EASY,
                McqSelectionMode.SINGLE,
                McqStatus.DRAFT,
                Map.of("c1", "circle.png"));

        MvcResult res1 = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(req1))
                        .file(new MockMultipartFile("images", "circle.png", "image/png", sharedPng))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcq1Id = UUID.fromString(objectMapper.readTree(res1.getResponse().getContentAsString()).get("id").asString());
        UUID fileId = mcqMediaRefRepository.findAllByIdMcqId(mcq1Id).getFirst().getId().getFileId();
        String storageKey = storedFileRepository.findById(fileId).orElseThrow().getStorageKey();
        Path diskPath = Path.of(mediaProperties.storageDir(), storageKey);
        assertThat(Files.isRegularFile(diskPath)).isTrue();

        // MCQ #2 references the same existing image (/api/media/<fileId>)
        CreateMcqRequest req2 = new CreateMcqRequest(
                topicId,
                "Reuse HTML <img src=\"/api/media/" + fileId + "\">",
                null,
                List.of(new McqOptionRequest("Yes", true), new McqOptionRequest("No", false)),
                McqDifficulty.MEDIUM,
                McqSelectionMode.SINGLE,
                McqStatus.PUBLISHED,
                Map.of());

        MvcResult res2 = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(req2))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcq2Id = UUID.fromString(objectMapper.readTree(res2.getResponse().getContentAsString()).get("id").asString());
        assertThat(mediaUsageGuard.isFileInUse(fileId)).isTrue();

        // Age last_used_at well past grace period while BOTH MCQs reference it -> cleanup removes nothing
        jdbcTemplate.update(
                "UPDATE stored_files SET last_used_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(5, ChronoUnit.HOURS)),
                fileId);
        assertThat(mediaCleanupService.cleanupOrphans()).isZero();
        assertThat(storedFileRepository.findById(fileId)).isPresent();
        assertThat(Files.isRegularFile(diskPath)).isTrue();

        // Delete MCQ #1 -> MCQ #2 still references fileId -> cleanup STILL must NOT delete fileId
        mockMvc.perform(delete("/mcqs/{id}", mcq1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNoContent());

        assertThat(mediaUsageGuard.isFileInUse(fileId)).isTrue();
        jdbcTemplate.update(
                "UPDATE stored_files SET last_used_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(5, ChronoUnit.HOURS)),
                fileId);
        assertThat(mediaCleanupService.cleanupOrphans()).isZero();
        assertThat(storedFileRepository.findById(fileId)).isPresent();
        assertThat(Files.isRegularFile(diskPath)).isTrue();

        // Delete MCQ #2 -> now unreferenced -> deleted immediately on commit, so fallback cleanup finds nothing
        mockMvc.perform(delete("/mcqs/{id}", mcq2Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNoContent());

        assertThat(mediaUsageGuard.isFileInUse(fileId)).isFalse();
        assertThat(storedFileRepository.findById(fileId)).isEmpty();
        assertThat(Files.exists(diskPath)).isFalse();
        assertThat(mediaCleanupService.cleanupOrphans()).isZero();
    }

    @Test
    void failedMcqCreateOrUpdateLeavesNoNewRowsOrFiles() throws Exception {
        String adminJwt = createUserAndJwt("atomic-mcq-admin@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Combinatorics", null, 0);

        byte[] validImg1 = validPng(100, 50);
        byte[] validImg2 = validPng(140, 60);
        byte[] invalidSvg = "<svg><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8);

        // 1. Failing CREATE where second image is invalid SVG AFTER first image would have written to disk
        CreateMcqRequest failingCreateMultiImg = new CreateMcqRequest(
                topicId,
                "First ![ok](upload://ok) then ![bad](upload://bad)",
                null,
                List.of(new McqOptionRequest("1", true), new McqOptionRequest("2", false)),
                McqDifficulty.EASY,
                McqSelectionMode.SINGLE,
                McqStatus.DRAFT,
                Map.of("ok", "ok.png", "bad", "bad.svg"));

        mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(failingCreateMultiImg))
                        .file(new MockMultipartFile("images", "ok.png", "image/png", validImg1))
                        .file(new MockMultipartFile("images", "bad.svg", "image/svg+xml", invalidSvg))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isBadRequest());

        assertThat(mcqRepository.count()).isZero();
        assertThat(mcqMediaRefRepository.count()).isZero();
        assertThat(storedFileRepository.count()).isZero();
        assertThat(countRegularFiles(Path.of(mediaProperties.storageDir()))).isZero();

        // 2. Failing CREATE referencing nonexistent file:<uuid> alongside valid upload image
        CreateMcqRequest missingFileCreate = new CreateMcqRequest(
                topicId,
                "![ok](upload://ok) and ![ghost](file:" + UUID.randomUUID() + ")",
                null,
                List.of(new McqOptionRequest("1", true), new McqOptionRequest("2", false)),
                McqDifficulty.EASY,
                McqSelectionMode.SINGLE,
                McqStatus.DRAFT,
                Map.of("ok", "ok.png"));

        mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(missingFileCreate))
                        .file(new MockMultipartFile("images", "ok.png", "image/png", validImg1))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isBadRequest());

        assertThat(mcqRepository.count()).isZero();
        assertThat(storedFileRepository.count()).isZero();
        assertThat(countRegularFiles(Path.of(mediaProperties.storageDir()))).isZero();

        // Create a valid baseline MCQ first, then verify a failing UPDATE leaves no new rows or files
        CreateMcqRequest baselineReq = new CreateMcqRequest(
                topicId,
                "Baseline question",
                null,
                List.of(new McqOptionRequest("True", true), new McqOptionRequest("False", false)),
                McqDifficulty.MEDIUM,
                McqSelectionMode.SINGLE,
                McqStatus.DRAFT,
                Map.of());

        MvcResult baselineRes = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(baselineReq))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcqId = UUID.fromString(
                objectMapper.readTree(baselineRes.getResponse().getContentAsString()).get("id").asString());

        // Stale lockVersion update carrying a brand-new valid upload image must fail 409 and write 0 new files
        UpdateMcqRequest staleUpdate = new UpdateMcqRequest(
                topicId,
                "Updated with image ![u](upload://new-img)",
                null,
                List.of(new McqOptionRequest("True", true), new McqOptionRequest("False", false)),
                McqDifficulty.HARD,
                McqSelectionMode.SINGLE,
                McqStatus.PUBLISHED,
                Map.of("new-img", "new.png"),
                99L);

        mockMvc.perform(multipart(HttpMethod.PUT, "/mcqs/{id}", mcqId)
                        .file(jsonPart(staleUpdate))
                        .file(new MockMultipartFile("images", "new.png", "image/png", validImg2))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPTIMISTIC_LOCK_CONFLICT"));

        assertThat(mcqRepository.findById(mcqId).orElseThrow().getPromptMarkdown()).isEqualTo("Baseline question");
        assertThat(mcqMediaRefRepository.count()).isZero();
        assertThat(storedFileRepository.count()).isZero();
        assertThat(countRegularFiles(Path.of(mediaProperties.storageDir()))).isZero();

        // Update with valid lockVersion (0) followed by invalid second image ALSO leaves state completely untouched
        UpdateMcqRequest midFailUpdate = new UpdateMcqRequest(
                topicId,
                "Updated ![ok](upload://ok) ![bad](upload://bad)",
                null,
                List.of(new McqOptionRequest("True", true), new McqOptionRequest("False", false)),
                McqDifficulty.HARD,
                McqSelectionMode.SINGLE,
                McqStatus.PUBLISHED,
                Map.of("ok", "ok.png", "bad", "bad.svg"),
                0L);

        mockMvc.perform(multipart(HttpMethod.PUT, "/mcqs/{id}", mcqId)
                        .file(jsonPart(midFailUpdate))
                        .file(new MockMultipartFile("images", "ok.png", "image/png", validImg1))
                        .file(new MockMultipartFile("images", "bad.svg", "image/svg+xml", invalidSvg))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isBadRequest());

        assertThat(mcqRepository.findById(mcqId).orElseThrow().getPromptMarkdown()).isEqualTo("Baseline question");
        assertThat(storedFileRepository.count()).isZero();
        assertThat(countRegularFiles(Path.of(mediaProperties.storageDir()))).isZero();
    }

    @Test
    void duplicateUpdateAndBulkActionsWorkEndToEnd() throws Exception {
        String adminJwt = createUserAndJwt("bulk-mcq-admin@example.com", Role.ADMIN);
        UUID topicA = createTopic(adminJwt, "Topic A", null, 0);
        UUID topicB = createTopic(adminJwt, "Topic B", null, 1);

        byte[] img = validPng(120, 60);
        CreateMcqRequest req = new CreateMcqRequest(
                topicA,
                "Original ![pic](upload://p1)",
                null,
                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                McqDifficulty.EASY,
                McqSelectionMode.SINGLE,
                McqStatus.DRAFT,
                Map.of("p1", "pic.png"));

        MvcResult createdRes = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(req))
                        .file(new MockMultipartFile("images", "pic.png", "image/png", img))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID originalId = UUID.fromString(
                objectMapper.readTree(createdRes.getResponse().getContentAsString()).get("id").asString());

        // Duplicate creates an independent DRAFT copy under topicB sharing the image ref
        MvcResult dupRes = mockMvc.perform(post("/mcqs/{id}/duplicate", originalId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"topicId\":\"" + topicB + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.topicId").value(topicB.toString()))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.promptMarkdown").value(org.hamcrest.Matchers.containsString("/api/media/")))
                .andReturn();
        UUID copyId = UUID.fromString(
                objectMapper.readTree(dupRes.getResponse().getContentAsString()).get("id").asString());

        assertThat(mcqMediaRefRepository.findAllByIdMcqId(copyId)).hasSize(1);

        // Bulk status + bulk topic move + bulk delete
        mockMvc.perform(post("/mcqs/bulk/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BulkMcqStatusRequest(List.of(originalId, copyId), McqStatus.PUBLISHED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(2));

        mockMvc.perform(post("/mcqs/bulk/topic")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BulkMcqTopicRequest(List.of(originalId, copyId), topicB))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(2));

        assertThat(mcqRepository.existsByTopicId(topicA)).isFalse();
        assertThat(mcqRepository.existsByTopicId(topicB)).isTrue();

        mockMvc.perform(post("/mcqs/bulk/delete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BulkMcqIdsRequest(List.of(originalId, copyId)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(2));

        assertThat(mcqRepository.count()).isZero();
    }

    @Test
    void listFiltersSupportPaginationParentTopicsSpecialLikeCharsAndInvalidSortField() throws Exception {
        String adminJwt = createUserAndJwt("filter-admin@example.com", Role.ADMIN);
        UUID aptitudeId = createTopic(adminJwt, "Aptitude", null, 0);
        UUID percentagesId = createTopic(adminJwt, "Percentages", aptitudeId, 0);
        UUID ratiosId = createTopic(adminJwt, "Ratios", aptitudeId, 1);
        UUID physicsId = createTopic(adminJwt, "Physics", null, 1);

        createSimpleMcq(adminJwt, percentagesId, "Discount 25% off", McqDifficulty.EASY, McqStatus.PUBLISHED);
        createSimpleMcq(adminJwt, percentagesId, "Discount 250 off", McqDifficulty.EASY, McqStatus.DRAFT);
        createSimpleMcq(adminJwt, ratiosId, "snake_case_var ratio", McqDifficulty.HARD, McqStatus.PUBLISHED);
        createSimpleMcq(adminJwt, physicsId, "snakeXcaseYvar force", McqDifficulty.HARD, McqStatus.PUBLISHED);

        // Pagination
        mockMvc.perform(get("/mcqs")
                        .param("page", "0")
                        .param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.hasPrevious").value(false))
                .andExpect(jsonPath("$.items", hasSize(2)));

        mockMvc.perform(get("/mcqs")
                        .param("page", "1")
                        .param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(true))
                .andExpect(jsonPath("$.items", hasSize(2)));

        // Parent topic includes all subtopics and excludes Physics
        mockMvc.perform(get("/mcqs")
                        .param("topicId", aptitudeId.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        // Difficulty + status filters
        mockMvc.perform(get("/mcqs")
                        .param("topicId", aptitudeId.toString())
                        .param("difficulty", "HARD")
                        .param("status", "PUBLISHED")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].promptMarkdown").value("snake_case_var ratio"));

        // Search containing % matches literal % only
        mockMvc.perform(get("/mcqs")
                        .param("search", "25%")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].promptMarkdown").value("Discount 25% off"));

        // Search containing _ matches literal _ only
        mockMvc.perform(get("/mcqs")
                        .param("search", "snake_case")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].promptMarkdown").value("snake_case_var ratio"));

        // Invalid sort field safely falls back to default createdAt
        mockMvc.perform(get("/mcqs")
                        .param("sortBy", "invalidField; DROP TABLE mcqs")
                        .param("sortDir", "asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    void concurrentUpdatesOfSameMcqOneSucceedsOtherGets409() throws Exception {
        String adminJwt = createUserAndJwt("race-edit-admin@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Probability", null, 0);
        UUID mcqId = createSimpleMcq(adminJwt, topicId, "Initial prompt", McqDifficulty.EASY, McqStatus.DRAFT);

        UpdateMcqRequest updateReq = new UpdateMcqRequest(
                topicId,
                "Concurrent edited prompt",
                null,
                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                McqDifficulty.MEDIUM,
                McqSelectionMode.SINGLE,
                McqStatus.PUBLISHED,
                Map.of(),
                0L);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<MvcResult> editCall = () -> {
                ready.countDown();
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return mockMvc.perform(multipart(HttpMethod.PUT, "/mcqs/{id}", mcqId)
                                .file(jsonPart(updateReq))
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                        .andReturn();
            };

            Future<MvcResult> first = pool.submit(editCall);
            Future<MvcResult> second = pool.submit(editCall);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            MvcResult res1 = first.get(10, TimeUnit.SECONDS);
            MvcResult res2 = second.get(10, TimeUnit.SECONDS);

            List<Integer> statuses = List.of(
                    res1.getResponse().getStatus(),
                    res2.getResponse().getStatus()).stream().sorted().toList();
            assertThat(statuses).containsExactly(200, 409);

            MvcResult conflictRes = res1.getResponse().getStatus() == 409 ? res1 : res2;
            assertThat(objectMapper.readTree(conflictRes.getResponse().getContentAsString())
                    .get("code").asString()).isEqualTo("OPTIMISTIC_LOCK_CONFLICT");
            assertThat(mcqRepository.findById(mcqId).orElseThrow().getLockVersion()).isEqualTo(1L);
        }
    }

    @Test
    void bulkActionWithOneMissingIdChangesNothing() throws Exception {
        String adminJwt = createUserAndJwt("bulk-missing-admin@example.com", Role.ADMIN);
        UUID topicA = createTopic(adminJwt, "Topic Alpha", null, 0);
        UUID topicB = createTopic(adminJwt, "Topic Beta", null, 1);
        UUID validId = createSimpleMcq(adminJwt, topicA, "Keep me untouched", McqDifficulty.EASY, McqStatus.DRAFT);
        UUID missingId = UUID.randomUUID();

        mockMvc.perform(post("/mcqs/bulk/delete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new BulkMcqIdsRequest(List.of(validId, missingId)))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        mockMvc.perform(post("/mcqs/bulk/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BulkMcqStatusRequest(List.of(validId, missingId), McqStatus.PUBLISHED))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        mockMvc.perform(post("/mcqs/bulk/topic")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new BulkMcqTopicRequest(List.of(validId, missingId), topicB))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        Mcq untouched = mcqRepository.findById(validId).orElseThrow();
        assertThat(untouched.getTopicId()).isEqualTo(topicA);
        assertThat(untouched.getStatus()).isEqualTo(McqStatus.DRAFT);
    }

    @Test
    void immediateCleanupOnUpdateAndBulkDeleteDeletesOnlyUnreferencedMedia() throws Exception {
        String adminJwt = createUserAndJwt("immediate-cleanup@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Immediate Cleanup Topic", null, 0);

        byte[] imgA = validPng(120, 80);
        byte[] imgB = validPng(140, 90);
        byte[] sharedImg = validPng(160, 100);

        // Create MCQ 1 with imgA + sharedImg
        CreateMcqRequest req1 = new CreateMcqRequest(
                topicId,
                "MCQ1 ![a](upload://a) ![s](upload://s)",
                null,
                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                McqDifficulty.EASY,
                McqSelectionMode.SINGLE,
                McqStatus.DRAFT,
                Map.of("a", "a.png", "s", "s.png"));
        MvcResult res1 = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(req1))
                        .file(new MockMultipartFile("images", "a.png", "image/png", imgA))
                        .file(new MockMultipartFile("images", "s.png", "image/png", sharedImg))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode created1 = objectMapper.readTree(res1.getResponse().getContentAsString());
        UUID mcq1Id = UUID.fromString(created1.get("id").asString());
        List<UUID> mcq1Files = mcqMediaRefRepository.findFileIdsByMcqId(mcq1Id).stream().toList();
        assertThat(mcq1Files).hasSize(2);

        // Update MCQ 1 to replace imgA with new imgB while removing sharedImg too
        UUID fileA = mcqMediaRefRepository.findFileIdsByMcqId(mcq1Id).stream()
                .filter(fid -> storedFileRepository.findById(fid).orElseThrow().getWidth() == 120)
                .findFirst().orElseThrow();
        UUID fileShared = mcqMediaRefRepository.findFileIdsByMcqId(mcq1Id).stream()
                .filter(fid -> storedFileRepository.findById(fid).orElseThrow().getWidth() == 160)
                .findFirst().orElseThrow();
        String keyA = storedFileRepository.findById(fileA).orElseThrow().getStorageKey();
        String keyShared = storedFileRepository.findById(fileShared).orElseThrow().getStorageKey();

        // First create MCQ 2 reusing sharedImg so sharedImg survives MCQ 1 update
        CreateMcqRequest req2 = new CreateMcqRequest(
                topicId,
                "MCQ2 ![s](/api/media/" + fileShared + ")",
                null,
                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                McqDifficulty.EASY,
                McqSelectionMode.SINGLE,
                McqStatus.DRAFT,
                Map.of());
        MvcResult res2 = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(req2))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcq2Id = UUID.fromString(objectMapper.readTree(res2.getResponse().getContentAsString()).get("id").asString());

        UpdateMcqRequest updateReq = new UpdateMcqRequest(
                topicId,
                "Updated MCQ1 ![b](upload://b)",
                null,
                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                McqDifficulty.MEDIUM,
                McqSelectionMode.SINGLE,
                McqStatus.DRAFT,
                Map.of("b", "b.png"),
                0L);
        mockMvc.perform(multipart(HttpMethod.PUT, "/mcqs/{id}", mcq1Id)
                        .file(jsonPart(updateReq))
                        .file(new MockMultipartFile("images", "b.png", "image/png", imgB))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isOk());

        // fileA is removed immediately on commit; fileShared remains alive because MCQ 2 uses it
        assertThat(storedFileRepository.findById(fileA)).isEmpty();
        assertThat(Files.exists(Path.of(mediaProperties.storageDir(), keyA))).isFalse();
        assertThat(storedFileRepository.findById(fileShared)).isPresent();
        assertThat(Files.isRegularFile(Path.of(mediaProperties.storageDir(), keyShared))).isTrue();

        UUID fileB = mcqMediaRefRepository.findFileIdsByMcqId(mcq1Id).iterator().next();
        String keyB = storedFileRepository.findById(fileB).orElseThrow().getStorageKey();

        // Create MCQ 3 also referencing sharedImg so sharedImg survives bulk deleting MCQ 1 + MCQ 2
        UUID mcq3Id = createSimpleMcq(
                adminJwt,
                topicId,
                "MCQ3 ![s](/api/media/" + fileShared + ")",
                McqDifficulty.EASY,
                McqStatus.DRAFT);

        // Bulk delete MCQ 1 & MCQ 2 -> fileB deleted immediately, fileShared survives because MCQ 3 still uses it
        mockMvc.perform(post("/mcqs/bulk/delete")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new BulkMcqIdsRequest(List.of(mcq1Id, mcq2Id)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedCount").value(2));

        assertThat(storedFileRepository.findById(fileB)).isEmpty();
        assertThat(Files.exists(Path.of(mediaProperties.storageDir(), keyB))).isFalse();
        assertThat(storedFileRepository.findById(fileShared)).isPresent();
        assertThat(Files.isRegularFile(Path.of(mediaProperties.storageDir(), keyShared))).isTrue();

        // Deleting MCQ 3 removes the final reference -> fileShared deleted immediately
        mockMvc.perform(delete("/mcqs/{id}", mcq3Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNoContent());

        assertThat(storedFileRepository.findById(fileShared)).isEmpty();
        assertThat(Files.exists(Path.of(mediaProperties.storageDir(), keyShared))).isFalse();
    }

    @Test
    void concurrentUpdatesSwappingImagesNeverDeadlockOrReturn500() throws Exception {
        String adminJwt = createUserAndJwt("swap-race@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Swap Race Topic", null, 0);

        byte[] img1 = validPng(111, 70);
        byte[] img2 = validPng(222, 80);

        MvcResult res1 = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(new CreateMcqRequest(
                                topicId,
                                "M1 ![1](upload://i1)",
                                null,
                                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                McqDifficulty.EASY,
                                McqSelectionMode.SINGLE,
                                McqStatus.DRAFT,
                                Map.of("i1", "1.png"))))
                        .file(new MockMultipartFile("images", "1.png", "image/png", img1))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcq1Id = UUID.fromString(objectMapper.readTree(res1.getResponse().getContentAsString()).get("id").asString());
        UUID file1Id = mcqMediaRefRepository.findFileIdsByMcqId(mcq1Id).iterator().next();

        MvcResult res2 = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(new CreateMcqRequest(
                                topicId,
                                "M2 ![2](upload://i2)",
                                null,
                                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                McqDifficulty.EASY,
                                McqSelectionMode.SINGLE,
                                McqStatus.DRAFT,
                                Map.of("i2", "2.png"))))
                        .file(new MockMultipartFile("images", "2.png", "image/png", img2))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcq2Id = UUID.fromString(objectMapper.readTree(res2.getResponse().getContentAsString()).get("id").asString());
        UUID file2Id = mcqMediaRefRepository.findFileIdsByMcqId(mcq2Id).iterator().next();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> updateM1ToF2 = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(multipart(HttpMethod.PUT, "/mcqs/{id}", mcq1Id)
                                .file(jsonPart(new UpdateMcqRequest(
                                        topicId,
                                        "M1 swapped ![f2](/api/media/" + file2Id + ")",
                                        null,
                                        List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                        McqDifficulty.EASY,
                                        McqSelectionMode.SINGLE,
                                        McqStatus.DRAFT,
                                        Map.of(),
                                        0L)))
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                        .andReturn().getResponse().getStatus();
            };

            Callable<Integer> updateM2ToF1 = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(multipart(HttpMethod.PUT, "/mcqs/{id}", mcq2Id)
                                .file(jsonPart(new UpdateMcqRequest(
                                        topicId,
                                        "M2 swapped ![f1](/api/media/" + file1Id + ")",
                                        null,
                                        List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                        McqDifficulty.EASY,
                                        McqSelectionMode.SINGLE,
                                        McqStatus.DRAFT,
                                        Map.of(),
                                        0L)))
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                        .andReturn().getResponse().getStatus();
            };

            Future<Integer> f1 = pool.submit(updateM1ToF2);
            Future<Integer> f2 = pool.submit(updateM2ToF1);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            int status1 = f1.get(15, TimeUnit.SECONDS);
            int status2 = f2.get(15, TimeUnit.SECONDS);
            // Neither request fails with a 500 deadlock or FK violation:
            // one commits first, removing its unreferenced source file, so the second either succeeds or returns 400.
            assertThat(List.of(status1, status2))
                    .allSatisfy(code -> assertThat(code).isIn(200, 400));
            assertThat(List.of(status1, status2)).contains(200);
        }
    }

    @Test
    void concurrentUpdatesSwappingSharedImagesBothFinishWith200() throws Exception {
        String adminJwt = createUserAndJwt("swap-shared@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Swap Shared Topic", null, 0);

        byte[] img1 = validPng(115, 70);
        byte[] img2 = validPng(225, 80);

        MvcResult res1 = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(new CreateMcqRequest(
                                topicId,
                                "M1 ![1](upload://i1)",
                                null,
                                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                McqDifficulty.EASY,
                                McqSelectionMode.SINGLE,
                                McqStatus.DRAFT,
                                Map.of("i1", "1.png"))))
                        .file(new MockMultipartFile("images", "1.png", "image/png", img1))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcq1Id = UUID.fromString(objectMapper.readTree(res1.getResponse().getContentAsString()).get("id").asString());
        UUID file1Id = mcqMediaRefRepository.findFileIdsByMcqId(mcq1Id).iterator().next();

        MvcResult res2 = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(new CreateMcqRequest(
                                topicId,
                                "M2 ![2](upload://i2)",
                                null,
                                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                McqDifficulty.EASY,
                                McqSelectionMode.SINGLE,
                                McqStatus.DRAFT,
                                Map.of("i2", "2.png"))))
                        .file(new MockMultipartFile("images", "2.png", "image/png", img2))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcq2Id = UUID.fromString(objectMapper.readTree(res2.getResponse().getContentAsString()).get("id").asString());
        UUID file2Id = mcqMediaRefRepository.findFileIdsByMcqId(mcq2Id).iterator().next();

        // Anchor MCQ keeps both files referenced so neither disappears mid-swap
        createSimpleMcq(
                adminJwt,
                topicId,
                "Anchor ![f1](/api/media/" + file1Id + ") ![f2](/api/media/" + file2Id + ")",
                McqDifficulty.EASY,
                McqStatus.DRAFT);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> updateM1ToF2 = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(multipart(HttpMethod.PUT, "/mcqs/{id}", mcq1Id)
                                .file(jsonPart(new UpdateMcqRequest(
                                        topicId,
                                        "M1 -> f2 ![f2](/api/media/" + file2Id + ")",
                                        null,
                                        List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                        McqDifficulty.EASY,
                                        McqSelectionMode.SINGLE,
                                        McqStatus.DRAFT,
                                        Map.of(),
                                        0L)))
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                        .andReturn().getResponse().getStatus();
            };

            Callable<Integer> updateM2ToF1 = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(multipart(HttpMethod.PUT, "/mcqs/{id}", mcq2Id)
                                .file(jsonPart(new UpdateMcqRequest(
                                        topicId,
                                        "M2 -> f1 ![f1](/api/media/" + file1Id + ")",
                                        null,
                                        List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                        McqDifficulty.EASY,
                                        McqSelectionMode.SINGLE,
                                        McqStatus.DRAFT,
                                        Map.of(),
                                        0L)))
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                        .andReturn().getResponse().getStatus();
            };

            Future<Integer> f1 = pool.submit(updateM1ToF2);
            Future<Integer> f2 = pool.submit(updateM2ToF1);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            assertThat(f1.get(15, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(f2.get(15, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(storedFileRepository.findById(file1Id)).isPresent();
            assertThat(storedFileRepository.findById(file2Id)).isPresent();
        }
    }

    @Test
    void referencingDeletedFileOnSaveOrDuplicateReturns400AndRolledBackUpdateOrDeleteKeepsRowAndFile() throws Exception {
        String adminJwt = createUserAndJwt("missing-or-rollback@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Deleted Ref Topic", null, 0);

        byte[] imgBytes = validPng(125, 75);
        MvcResult createRes = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(new CreateMcqRequest(
                                topicId,
                                "Has ![img](upload://k1)",
                                null,
                                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                McqDifficulty.EASY,
                                McqSelectionMode.SINGLE,
                                McqStatus.DRAFT,
                                Map.of("k1", "k1.png"))))
                        .file(new MockMultipartFile("images", "k1.png", "image/png", imgBytes))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcq1Id = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asString());
        UUID fileId = mcqMediaRefRepository.findFileIdsByMcqId(mcq1Id).iterator().next();
        String storageKey = storedFileRepository.findById(fileId).orElseThrow().getStorageKey();
        Path diskPath = Path.of(mediaProperties.storageDir(), storageKey);

        // Rolled-back delete inside a transaction keeps BOTH DB row and physical file
        transactionTemplate.executeWithoutResult(status -> {
            status.setRollbackOnly();
            mcqService.deleteMcq(mcq1Id);
        });
        assertThat(mcqRepository.findById(mcq1Id)).isPresent();
        assertThat(storedFileRepository.findById(fileId)).isPresent();
        assertThat(Files.isRegularFile(diskPath)).isTrue();

        // Rolled-back update removing image also keeps BOTH DB row and physical file
        transactionTemplate.executeWithoutResult(status -> {
            status.setRollbackOnly();
            mcqService.updateMcq(
                    mcq1Id,
                    new UpdateMcqRequest(
                            topicId,
                            "Plain text",
                            null,
                            List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                            McqDifficulty.EASY,
                            McqSelectionMode.SINGLE,
                            McqStatus.DRAFT,
                            Map.of(),
                            0L),
                    List.of(),
                    null);
        });
        assertThat(storedFileRepository.findById(fileId)).isPresent();
        assertThat(Files.isRegularFile(diskPath)).isTrue();

        // Delete MCQ1 for real -> fileId deleted immediately
        mockMvc.perform(delete("/mcqs/{id}", mcq1Id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isNoContent());
        assertThat(storedFileRepository.findById(fileId)).isEmpty();

        // Now saving or updating with /api/media/<deletedId> returns 400 BAD_REQUEST, not FK 500
        mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(new CreateMcqRequest(
                                topicId,
                                "Stale ref ![gone](/api/media/" + fileId + ")",
                                null,
                                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                McqDifficulty.EASY,
                                McqSelectionMode.SINGLE,
                                McqStatus.DRAFT,
                                Map.of())))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        UUID mcq2Id = createSimpleMcq(adminJwt, topicId, "Existing clean MCQ", McqDifficulty.EASY, McqStatus.DRAFT);
        mockMvc.perform(multipart(HttpMethod.PUT, "/mcqs/{id}", mcq2Id)
                        .file(jsonPart(new UpdateMcqRequest(
                                topicId,
                                "Update stale ref ![gone](/api/media/" + fileId + ")",
                                null,
                                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                McqDifficulty.EASY,
                                McqSelectionMode.SINGLE,
                                McqStatus.DRAFT,
                                Map.of(),
                                0L)))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void deadlockRetryStartsFreshTransactionAndLeavesNoExtraRowsOrFiles() throws Exception {
        String adminJwt = createUserAndJwt("deadlock-retry@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Retry Topic", null, 0);
        byte[] imgBytes = validPng(130, 85);

        var txIds = new java.util.ArrayList<Long>();
        var attempts = new java.util.concurrent.atomic.AtomicInteger(0);
        McqRepository failingOnceRepo = (McqRepository) java.lang.reflect.Proxy.newProxyInstance(
                McqRepository.class.getClassLoader(),
                new Class<?>[]{McqRepository.class},
                (proxy, method, args) -> {
                    Object res = method.invoke(mcqRepository, args);
                    if ("saveAndFlush".equals(method.getName())) {
                        Long txId = jdbcTemplate.queryForObject("SELECT txid_current()", Long.class);
                        txIds.add(txId);
                        if (attempts.incrementAndGet() == 1) {
                            throw new org.springframework.dao.CannotAcquireLockException("Simulated 40P01 deadlock");
                        }
                    }
                    return res;
                });

        var retryingService = new com.stackup.assessment_service.mcq.service.McqService(
                failingOnceRepo,
                mcqMediaRefRepository,
                topicRepository,
                markdownMediaService,
                mediaStorageService,
                mediaDeletionService,
                mcqUsageGuard,
                transactionTemplate.getTransactionManager());

        var response = retryingService.createMcq(
                new CreateMcqRequest(
                        topicId,
                        "Retry upload ![r](upload://r1)",
                        null,
                        List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                        McqDifficulty.MEDIUM,
                        McqSelectionMode.SINGLE,
                        McqStatus.DRAFT,
                        Map.of("r1", "r1.png")),
                List.of(new MockMultipartFile("images", "r1.png", "image/png", imgBytes)),
                null);

        assertThat(attempts.get()).isEqualTo(2);
        assertThat(txIds).hasSize(2);
        assertThat(txIds.get(0)).isNotEqualTo(txIds.get(1));
        assertThat(response.id()).isNotNull();
        // Attempt 1 rolled back its stored_files row AND deleted its physical file; only attempt 2's row & file remain.
        assertThat(storedFileRepository.count()).isEqualTo(1L);
        assertThat(countRegularFiles(Path.of(mediaProperties.storageDir()))).isEqualTo(1L);
    }

    @Test
    void failedFileUnlinkOnUpdateOrDeleteStillCommitsWithoutFailingRequest() throws Exception {
        String adminJwt = createUserAndJwt("unlink-error@example.com", Role.ADMIN);
        UUID topicId = createTopic(adminJwt, "Unlink Failure Topic", null, 0);
        byte[] img1 = validPng(120, 80);
        byte[] img2 = validPng(140, 90);

        MvcResult res1 = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(new CreateMcqRequest(
                                topicId,
                                "First ![i1](upload://i1)",
                                null,
                                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                McqDifficulty.EASY,
                                McqSelectionMode.SINGLE,
                                McqStatus.DRAFT,
                                Map.of("i1", "i1.png"))))
                        .file(new MockMultipartFile("images", "i1.png", "image/png", img1))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcq1Id = UUID.fromString(objectMapper.readTree(res1.getResponse().getContentAsString()).get("id").asString());
        UUID file1Id = mcqMediaRefRepository.findFileIdsByMcqId(mcq1Id).iterator().next();

        MvcResult res2 = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(new CreateMcqRequest(
                                topicId,
                                "Second ![i2](upload://i2)",
                                null,
                                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                                McqDifficulty.EASY,
                                McqSelectionMode.SINGLE,
                                McqStatus.DRAFT,
                                Map.of("i2", "i2.png"))))
                        .file(new MockMultipartFile("images", "i2.png", "image/png", img2))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mcq2Id = UUID.fromString(objectMapper.readTree(res2.getResponse().getContentAsString()).get("id").asString());
        UUID file2Id = mcqMediaRefRepository.findFileIdsByMcqId(mcq2Id).iterator().next();

        MediaStorageBackend failingDeleteBackend = new MediaStorageBackend() {
            @Override
            public void writeAtomically(String storageKey, byte[] bytes) {
                mediaStorageBackend.writeAtomically(storageKey, bytes);
            }

            @Override
            public java.util.Optional<org.springframework.core.io.Resource> loadAsResource(String storageKey) {
                return mediaStorageBackend.loadAsResource(storageKey);
            }

            @Override
            public boolean exists(String storageKey) {
                return mediaStorageBackend.exists(storageKey);
            }

            @Override
            public boolean deleteIfExists(String storageKey) {
                throw new MediaStorageException("Simulated post-commit disk unlink error");
            }
        };

        MediaDeletionService failingDeletionService = new MediaDeletionService(
                storedFileRepository,
                failingDeleteBackend,
                mediaUsageGuards);
        McqService serviceWithFailingDelete = new McqService(
                mcqRepository,
                mcqMediaRefRepository,
                topicRepository,
                markdownMediaService,
                mediaStorageService,
                failingDeletionService,
                mcqUsageGuard,
                transactionTemplate.getTransactionManager());

        // Update removing file1 commits DB changes cleanly despite deleteIfExists throwing post-commit
        var updated = serviceWithFailingDelete.updateMcq(
                mcq1Id,
                new UpdateMcqRequest(
                        topicId,
                        "No image now",
                        null,
                        List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                        McqDifficulty.EASY,
                        McqSelectionMode.SINGLE,
                        McqStatus.DRAFT,
                        Map.of(),
                        0L),
                List.of(),
                null);
        assertThat(updated.promptMarkdown()).isEqualTo("No image now");
        assertThat(storedFileRepository.findById(file1Id)).isEmpty();

        // Delete removing file2 commits DB delete cleanly despite deleteIfExists throwing post-commit
        serviceWithFailingDelete.deleteMcq(mcq2Id);
        assertThat(mcqRepository.findById(mcq2Id)).isEmpty();
        assertThat(storedFileRepository.findById(file2Id)).isEmpty();
    }

    private UUID createSimpleMcq(
            String adminJwt,
            UUID topicId,
            String prompt,
            McqDifficulty difficulty,
            McqStatus status) throws Exception {
        CreateMcqRequest req = new CreateMcqRequest(
                topicId,
                prompt,
                null,
                List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                difficulty,
                McqSelectionMode.SINGLE,
                status,
                Map.of());
        MvcResult res = mockMvc.perform(multipart("/mcqs")
                        .file(jsonPart(req))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asString());
    }

    private MockMultipartFile jsonPart(Object payload) {
        return new MockMultipartFile(
                "payload",
                "",
                MediaType.APPLICATION_JSON_VALUE,
                objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8));
    }

    private UUID createTopic(String adminJwt, String name, UUID parentId, int order) throws Exception {
        MvcResult res = mockMvc.perform(post("/topics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateTopicRequest(name, null, null, parentId, order))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asString());
    }

    private String createUserAndJwt(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setFullName(role.name());
        user.setRole(role);
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(Instant.now());
        User saved = userRepository.saveAndFlush(user);
        return jwtService.generateAccessToken(saved);
    }

    private static long countRegularFiles(Path dir) throws Exception {
        if (!Files.exists(dir)) {
            return 0L;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).count();
        }
    }

    private static byte[] validPng(int width, int height) {
        return new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D,
                'I', 'H', 'D', 'R',
                (byte) (width >>> 24), (byte) (width >>> 16), (byte) (width >>> 8), (byte) width,
                (byte) (height >>> 24), (byte) (height >>> 16), (byte) (height >>> 8), (byte) height,
                8, 2, 0, 0, 0
        };
    }

    private static byte[] validWebp(int width, int height) {
        int wMinus1 = width - 1;
        int hMinus1 = height - 1;
        return new byte[]{
                'R', 'I', 'F', 'F', 22, 0, 0, 0, 'W', 'E', 'B', 'P',
                'V', 'P', '8', 'X', 10, 0, 0, 0,
                0x00, 0x00, 0x00, 0x00,
                (byte) (wMinus1 & 0xFF), (byte) ((wMinus1 >>> 8) & 0xFF), (byte) ((wMinus1 >>> 16) & 0xFF),
                (byte) (hMinus1 & 0xFF), (byte) ((hMinus1 >>> 8) & 0xFF), (byte) ((hMinus1 >>> 16) & 0xFF)
        };
    }
}
