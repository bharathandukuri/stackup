package com.stackup.assessment_service.topic.controller;

import com.stackup.assessment_service.common.ratelimit.annotation.RateLimit;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitAlgorithm;
import com.stackup.assessment_service.common.ratelimit.model.RateLimitFailMode;
import com.stackup.assessment_service.common.ratelimit.resolver.UserOrIpKeyResolver;
import com.stackup.assessment_service.security.UserPrincipal;
import com.stackup.assessment_service.topic.dto.CreateTopicRequest;
import com.stackup.assessment_service.topic.dto.TopicNodeResponse;
import com.stackup.assessment_service.topic.dto.TopicTreeResponse;
import com.stackup.assessment_service.topic.dto.UpdateTopicRequest;
import com.stackup.assessment_service.topic.service.TopicService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.temporal.ChronoUnit;
import java.util.UUID;

@RestController
@RequestMapping("/topics")
@PreAuthorize("hasRole('ADMIN')")
public class TopicController {

    private final TopicService topicService;

    public TopicController(TopicService topicService) {
        this.topicService = topicService;
    }

    @GetMapping
    @RateLimit(
            name = "topics-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<TopicTreeResponse> listTopics(
            @RequestParam(required = false) String search) {
        return ResponseEntity.ok(topicService.listTopics(search));
    }

    @GetMapping("/{id}")
    @RateLimit(
            name = "topics-read",
            algorithm = RateLimitAlgorithm.TOKEN_BUCKET,
            limit = 60,
            window = 1,
            unit = ChronoUnit.MINUTES,
            refillTokens = 60,
            failMode = RateLimitFailMode.FAIL_OPEN,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<TopicNodeResponse> getTopic(@PathVariable UUID id) {
        return ResponseEntity.ok(topicService.getTopic(id));
    }

    @PostMapping
    @RateLimit(
            name = "topics-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<TopicNodeResponse> createTopic(
            @Valid @RequestBody CreateTopicRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(topicService.createTopic(request, principal.getId()));
    }

    @PutMapping("/{id}")
    @RateLimit(
            name = "topics-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<TopicNodeResponse> updateTopic(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTopicRequest request) {
        return ResponseEntity.ok(topicService.updateTopic(id, request));
    }

    @DeleteMapping("/{id}")
    @RateLimit(
            name = "topics-admin-write",
            algorithm = RateLimitAlgorithm.SLIDING_WINDOW,
            limit = 20,
            window = 1,
            unit = ChronoUnit.MINUTES,
            failMode = RateLimitFailMode.FAIL_CLOSED,
            keyResolver = UserOrIpKeyResolver.class)
    public ResponseEntity<Void> deleteTopic(@PathVariable UUID id) {
        topicService.deleteTopic(id);
        return ResponseEntity.noContent().build();
    }
}
