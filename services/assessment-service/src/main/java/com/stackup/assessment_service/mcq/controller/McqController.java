package com.stackup.assessment_service.mcq.controller;

import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.mcq.dto.BulkMcqActionResponse;
import com.stackup.assessment_service.mcq.dto.BulkMcqIdsRequest;
import com.stackup.assessment_service.mcq.dto.BulkMcqStatusRequest;
import com.stackup.assessment_service.mcq.dto.BulkMcqTopicRequest;
import com.stackup.assessment_service.mcq.dto.CreateMcqRequest;
import com.stackup.assessment_service.mcq.dto.DuplicateMcqRequest;
import com.stackup.assessment_service.mcq.dto.McqPageResponse;
import com.stackup.assessment_service.mcq.dto.McqResponse;
import com.stackup.assessment_service.mcq.dto.UpdateMcqRequest;
import com.stackup.assessment_service.mcq.dto.UpdateMcqStatusRequest;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.service.McqService;
import com.stackup.assessment_service.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/mcqs")
@PreAuthorize("hasRole('ADMIN')")
public class McqController {

    private final McqService mcqService;

    public McqController(McqService mcqService) {
        this.mcqService = mcqService;
    }

    @GetMapping
    @RateLimit(
            name = "mcqs-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<McqPageResponse> listMcqs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID topicId,
            @RequestParam(required = false) McqDifficulty difficulty,
            @RequestParam(required = false) McqStatus status,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return ResponseEntity.ok(
                mcqService.listMcqs(page, size, search, topicId, difficulty, status, sortBy, sortDir));
    }

    @GetMapping("/{id}")
    @RateLimit(
            name = "mcqs-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<McqResponse> getMcq(@PathVariable UUID id) {
        return ResponseEntity.ok(mcqService.getMcq(id));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RateLimit(
            name = "mcqs-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<McqResponse> createMcq(
            @Valid @RequestPart("payload") CreateMcqRequest payload,
            @RequestPart(value = "images", required = false) List<MultipartFile> images,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mcqService.createMcq(payload, images, principal.getId()));
    }

    @PutMapping(path = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RateLimit(
            name = "mcqs-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<McqResponse> updateMcq(
            @PathVariable UUID id,
            @Valid @RequestPart("payload") UpdateMcqRequest payload,
            @RequestPart(value = "images", required = false) List<MultipartFile> images,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(mcqService.updateMcq(id, payload, images, principal.getId()));
    }

    @PatchMapping("/{id}/status")
    @RateLimit(
            name = "mcqs-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<McqResponse> updateMcqStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateMcqStatusRequest request) {
        return ResponseEntity.ok(mcqService.updateMcqStatus(id, request));
    }

    @PostMapping("/{id}/duplicate")
    @RateLimit(
            name = "mcqs-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<McqResponse> duplicateMcq(
            @PathVariable UUID id,
            @RequestBody(required = false) DuplicateMcqRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mcqService.duplicateMcq(id, request, principal.getId()));
    }

    @DeleteMapping("/{id}")
    @RateLimit(
            name = "mcqs-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<Void> deleteMcq(@PathVariable UUID id) {
        mcqService.deleteMcq(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/bulk/delete")
    @RateLimit(
            name = "mcqs-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<BulkMcqActionResponse> bulkDelete(
            @Valid @RequestBody BulkMcqIdsRequest request) {
        return ResponseEntity.ok(mcqService.bulkDelete(request));
    }

    @PostMapping("/bulk/status")
    @RateLimit(
            name = "mcqs-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<BulkMcqActionResponse> bulkUpdateStatus(
            @Valid @RequestBody BulkMcqStatusRequest request) {
        return ResponseEntity.ok(mcqService.bulkUpdateStatus(request));
    }

    @PostMapping("/bulk/topic")
    @RateLimit(
            name = "mcqs-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 30,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<BulkMcqActionResponse> bulkUpdateTopic(
            @Valid @RequestBody BulkMcqTopicRequest request) {
        return ResponseEntity.ok(mcqService.bulkUpdateTopic(request));
    }
}
