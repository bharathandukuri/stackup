package com.stackup.assessment_service.topic.service;

import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.topic.dto.CreateTopicRequest;
import com.stackup.assessment_service.topic.dto.TopicNodeResponse;
import com.stackup.assessment_service.topic.dto.TopicTreeResponse;
import com.stackup.assessment_service.topic.dto.UpdateTopicRequest;
import com.stackup.assessment_service.topic.model.Topic;
import com.stackup.assessment_service.topic.repository.TopicRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class TopicService {

    private static final short DEPTH_SUBJECT = 0;
    private static final short DEPTH_SUBTOPIC = 1;
    private static final int MAX_SLUG_LENGTH = 120;

    private final TopicRepository topicRepository;
    private final TopicUsageGuard topicUsageGuard;

    public TopicService(TopicRepository topicRepository, TopicUsageGuard topicUsageGuard) {
        this.topicRepository = topicRepository;
        this.topicUsageGuard = topicUsageGuard;
    }

    @Transactional(readOnly = true)
    public TopicTreeResponse listTopics(String rawSearch) {
        List<Topic> all = topicRepository.findAllByOrderByDepthAscDisplayOrderAscNameAsc();
        String query = normalizeSearch(rawSearch);

        List<Topic> roots = new ArrayList<>();
        Map<UUID, List<Topic>> childrenByParent = new LinkedHashMap<>();

        for (Topic topic : all) {
            if (topic.getParentId() == null) {
                roots.add(topic);
                childrenByParent.putIfAbsent(topic.getId(), new ArrayList<>());
            } else {
                childrenByParent
                        .computeIfAbsent(topic.getParentId(), ignored -> new ArrayList<>())
                        .add(topic);
            }
        }

        List<TopicNodeResponse> rootNodes = new ArrayList<>();
        List<TopicNodeResponse> flatNodes = new ArrayList<>();

        for (Topic root : roots) {
            boolean rootMatches = query == null || matchesTopic(root, query);
            List<Topic> rawChildren = childrenByParent.getOrDefault(root.getId(), List.of());

            List<Topic> visibleChildren = rootMatches
                    ? rawChildren
                    : rawChildren.stream().filter(child -> matchesTopic(child, query)).toList();

            if (query != null && !rootMatches && visibleChildren.isEmpty()) {
                continue;
            }

            List<TopicNodeResponse> childResponses = visibleChildren.stream()
                    .map(TopicNodeResponse::leaf)
                    .toList();
            TopicNodeResponse rootResponse = TopicNodeResponse.from(root, childResponses);
            rootNodes.add(rootResponse);
            flatNodes.add(TopicNodeResponse.leaf(root));
            flatNodes.addAll(childResponses);
        }

        return new TopicTreeResponse(rootNodes, flatNodes);
    }

    @Transactional(readOnly = true)
    public TopicNodeResponse getTopic(UUID id) {
        Topic topic = findTopicOrThrow(id);
        if (topic.getParentId() != null) {
            return TopicNodeResponse.leaf(topic);
        }
        List<TopicNodeResponse> children = topicRepository.findByParentIdOrderByDisplayOrderAscNameAsc(topic.getId())
                .stream()
                .map(TopicNodeResponse::leaf)
                .toList();
        return TopicNodeResponse.from(topic, children);
    }

    @Transactional
    public TopicNodeResponse createTopic(CreateTopicRequest request, UUID actorUserId) {
        String name = request.name().trim();
        String slug = resolveSlug(request.slug(), name);
        UUID parentId = request.parentId();
        short depth = resolveTargetDepth(null, parentId, false);

        assertSiblingUniqueness(null, parentId, name, slug);

        Topic topic = new Topic();
        topic.setName(name);
        topic.setSlug(slug);
        topic.setDescription(request.description());
        topic.setParentId(parentId);
        topic.setDepth(depth);
        topic.setDisplayOrder(request.displayOrder() != null ? request.displayOrder() : 0);
        topic.setCreatedBy(actorUserId);

        try {
            Topic saved = topicRepository.saveAndFlush(topic);
            return TopicNodeResponse.leaf(saved);
        } catch (DataIntegrityViolationException ex) {
            throw mapWriteConstraintConflict(ex);
        }
    }

    @Transactional
    public TopicNodeResponse updateTopic(UUID id, UpdateTopicRequest request) {
        Topic topic = findTopicOrThrow(id);
        if (!Objects.equals(topic.getLockVersion(), request.lockVersion())) {
            throw new ConflictException(
                    ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                    "Topic was modified by another request. Please refresh and try again.");
        }

        String name = request.name().trim();
        String slug = resolveSlug(request.slug(), name);
        UUID parentId = request.parentId();
        boolean hasChildren = topicRepository.existsByParentId(id);
        short depth = resolveTargetDepth(id, parentId, hasChildren);

        assertSiblingUniqueness(id, parentId, name, slug);

        topic.setName(name);
        topic.setSlug(slug);
        topic.setDescription(request.description());
        topic.setParentId(parentId);
        topic.setDepth(depth);
        if (request.displayOrder() != null) {
            topic.setDisplayOrder(request.displayOrder());
        }

        try {
            Topic saved = topicRepository.saveAndFlush(topic);
            return TopicNodeResponse.leaf(saved);
        } catch (DataIntegrityViolationException ex) {
            throw mapWriteConstraintConflict(ex);
        }
    }

    @Transactional
    public void deleteTopic(UUID id) {
        Topic topic = findTopicOrThrow(id);
        if (topicRepository.existsByParentId(id)) {
            throw new ConflictException(
                    ErrorCode.TOPIC_IN_USE,
                    "Cannot delete a subject while it still contains subtopics");
        }
        if (topicUsageGuard.isTopicInUse(id)) {
            throw new ConflictException(
                    ErrorCode.TOPIC_IN_USE,
                    "Cannot delete a topic while MCQs are assigned to it");
        }

        try {
            topicRepository.delete(topic);
            topicRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(
                    ErrorCode.TOPIC_IN_USE,
                    "Cannot delete a topic that is still referenced by subtopics or questions");
        }
    }

    private ConflictException mapWriteConstraintConflict(DataIntegrityViolationException ex) {
        String constraintName = extractConstraintName(ex);
        if (constraintName != null && constraintName.contains("parent_id")) {
            return new ConflictException(
                    ErrorCode.TOPIC_IN_USE,
                    "Parent topic is no longer available");
        }
        return new ConflictException(
                ErrorCode.TOPIC_ALREADY_EXISTS,
                "A topic with the same name or slug already exists under this parent");
    }

    private static String extractConstraintName(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor != null) {
            if (cursor instanceof ConstraintViolationException cve) {
                return cve.getConstraintName();
            }
            cursor = cursor.getCause();
        }
        return null;
    }

    private Topic findTopicOrThrow(UUID id) {
        return topicRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Topic not found"));
    }

    private short resolveTargetDepth(UUID selfId, UUID parentId, boolean hasChildren) {
        if (parentId == null) {
            return DEPTH_SUBJECT;
        }
        if (Objects.equals(selfId, parentId)) {
            throw new IllegalArgumentException("Topic cannot be its own parent");
        }
        if (hasChildren) {
            throw new ConflictException(
                    ErrorCode.TOPIC_IN_USE,
                    "Cannot move a subject under another topic while it has subtopics");
        }
        Topic parent = topicRepository.findById(parentId)
                .orElseThrow(() -> new ResourceNotFoundException("Parent topic not found"));
        if (parent.getDepth() != DEPTH_SUBJECT || parent.getParentId() != null) {
            throw new IllegalArgumentException("Subtopics cannot be nested deeper than 2 levels");
        }
        return DEPTH_SUBTOPIC;
    }

    private void assertSiblingUniqueness(UUID excludeId, UUID parentId, String name, String slug) {
        boolean nameExists;
        boolean slugExists;
        if (parentId == null) {
            nameExists = excludeId == null
                    ? topicRepository.existsByParentIdIsNullAndNameIgnoreCase(name)
                    : topicRepository.existsByParentIdIsNullAndNameIgnoreCaseAndIdNot(name, excludeId);
            slugExists = excludeId == null
                    ? topicRepository.existsByParentIdIsNullAndSlugIgnoreCase(slug)
                    : topicRepository.existsByParentIdIsNullAndSlugIgnoreCaseAndIdNot(slug, excludeId);
        } else {
            nameExists = excludeId == null
                    ? topicRepository.existsByParentIdAndNameIgnoreCase(parentId, name)
                    : topicRepository.existsByParentIdAndNameIgnoreCaseAndIdNot(parentId, name, excludeId);
            slugExists = excludeId == null
                    ? topicRepository.existsByParentIdAndSlugIgnoreCase(parentId, slug)
                    : topicRepository.existsByParentIdAndSlugIgnoreCaseAndIdNot(parentId, slug, excludeId);
        }

        if (nameExists) {
            throw new ConflictException(
                    ErrorCode.TOPIC_ALREADY_EXISTS,
                    "A topic with this name already exists under the selected parent");
        }
        if (slugExists) {
            throw new ConflictException(
                    ErrorCode.TOPIC_ALREADY_EXISTS,
                    "A topic with this slug already exists under the selected parent");
        }
    }

    static String resolveSlug(String rawSlug, String fallbackName) {
        if (rawSlug != null && !rawSlug.isBlank()) {
            return rawSlug.trim().toLowerCase(Locale.ROOT);
        }
        String normalized = Normalizer.normalize(fallbackName, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(
                    "Topic name must include at least one letter or digit to generate a slug");
        }
        if (normalized.length() <= MAX_SLUG_LENGTH) {
            return normalized;
        }
        String truncated = normalized.substring(0, MAX_SLUG_LENGTH).replaceAll("-+$", "");
        return truncated.isEmpty() ? normalized.substring(0, MAX_SLUG_LENGTH) : truncated;
    }

    private String normalizeSearch(String rawSearch) {
        if (rawSearch == null) {
            return null;
        }
        String trimmed = rawSearch.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    private boolean matchesTopic(Topic topic, String lowerQuery) {
        if (topic.getName().toLowerCase(Locale.ROOT).contains(lowerQuery)) {
            return true;
        }
        return topic.getDescription() != null
                && topic.getDescription().toLowerCase(Locale.ROOT).contains(lowerQuery);
    }
}
