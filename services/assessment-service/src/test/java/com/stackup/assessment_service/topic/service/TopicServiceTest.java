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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TopicServiceTest {

    @Mock
    private TopicRepository topicRepository;

    @Mock
    private TopicUsageGuard topicUsageGuard;

    private TopicService topicService;

    @BeforeEach
    void setUp() {
        topicService = new TopicService(topicRepository, topicUsageGuard);
    }

    @Test
    void createSubjectGeneratesSlugAndPersistsRootTopic() {
        UUID adminId = UUID.randomUUID();
        when(topicRepository.existsByParentIdIsNullAndNameIgnoreCase("Aptitude")).thenReturn(false);
        when(topicRepository.existsByParentIdIsNullAndSlugIgnoreCase("aptitude")).thenReturn(false);
        when(topicRepository.saveAndFlush(any(Topic.class))).thenAnswer(inv -> {
            Topic t = inv.getArgument(0);
            t.setId(UUID.randomUUID());
            t.setCreatedAt(Instant.now());
            t.setUpdatedAt(Instant.now());
            return t;
        });

        TopicNodeResponse created = topicService.createTopic(
                new CreateTopicRequest("  Aptitude ", null, " Quantitative & logical ", null, 2),
                adminId);

        ArgumentCaptor<Topic> captor = ArgumentCaptor.forClass(Topic.class);
        verify(topicRepository).saveAndFlush(captor.capture());
        Topic saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("Aptitude");
        assertThat(saved.getSlug()).isEqualTo("aptitude");
        assertThat(saved.getParentId()).isNull();
        assertThat(saved.getDepth()).isZero();
        assertThat(saved.getDisplayOrder()).isEqualTo(2);
        assertThat(saved.getCreatedBy()).isEqualTo(adminId);
        assertThat(created.slug()).isEqualTo("aptitude");
    }

    @Test
    void createSubtopicRejectsMoreThanTwoLevels() {
        UUID parentSubtopicId = UUID.randomUUID();
        Topic subtopicParent = topic(parentSubtopicId, "Number System", "number-system", UUID.randomUUID(), (short) 1);
        when(topicRepository.findById(parentSubtopicId)).thenReturn(Optional.of(subtopicParent));

        assertThatThrownBy(() -> topicService.createTopic(
                new CreateTopicRequest("Prime Numbers", null, null, parentSubtopicId, 0),
                UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("deeper than 2 levels");
    }

    @Test
    void createTopicRejectsDuplicateSiblingName() {
        when(topicRepository.existsByParentIdIsNullAndNameIgnoreCase("Aptitude")).thenReturn(true);

        assertThatThrownBy(() -> topicService.createTopic(
                new CreateTopicRequest("Aptitude", null, null, null, 0),
                UUID.randomUUID()))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.TOPIC_ALREADY_EXISTS);
    }

    @Test
    void updateTopicRejectsStaleLockVersion() {
        UUID id = UUID.randomUUID();
        Topic existing = topic(id, "Aptitude", "aptitude", null, (short) 0);
        existing.setLockVersion(3L);
        when(topicRepository.findById(id)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> topicService.updateTopic(
                id,
                new UpdateTopicRequest("Aptitude Renamed", "aptitude", null, null, 0, 2L)))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.OPTIMISTIC_LOCK_CONFLICT);
    }

    @Test
    void updateTopicRejectsSelfParentAndMovingParentWithChildren() {
        UUID subjectId = UUID.randomUUID();
        UUID otherSubjectId = UUID.randomUUID();
        Topic subject = topic(subjectId, "Aptitude", "aptitude", null, (short) 0);
        when(topicRepository.findById(subjectId)).thenReturn(Optional.of(subject));
        when(topicRepository.existsByParentId(subjectId)).thenReturn(true);

        assertThatThrownBy(() -> topicService.updateTopic(
                subjectId,
                new UpdateTopicRequest("Aptitude", "aptitude", null, subjectId, 0, 0L)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("own parent");

        assertThatThrownBy(() -> topicService.updateTopic(
                subjectId,
                new UpdateTopicRequest("Aptitude", "aptitude", null, otherSubjectId, 0, 0L)))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.TOPIC_IN_USE);
    }

    @Test
    void deleteTopicRejectsWhenSubtopicsOrMcqsExist() {
        UUID subjectId = UUID.randomUUID();
        UUID subtopicId = UUID.randomUUID();
        Topic subject = topic(subjectId, "Aptitude", "aptitude", null, (short) 0);
        Topic subtopic = topic(subtopicId, "Profit & Loss", "profit-loss", subjectId, (short) 1);

        when(topicRepository.findById(subjectId)).thenReturn(Optional.of(subject));
        when(topicRepository.existsByParentId(subjectId)).thenReturn(true);

        assertThatThrownBy(() -> topicService.deleteTopic(subjectId))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.TOPIC_IN_USE);
        verifyNoInteractions(topicUsageGuard);

        when(topicRepository.findById(subtopicId)).thenReturn(Optional.of(subtopic));
        when(topicRepository.existsByParentId(subtopicId)).thenReturn(false);
        when(topicUsageGuard.isTopicInUse(subtopicId)).thenReturn(true);

        assertThatThrownBy(() -> topicService.deleteTopic(subtopicId))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.TOPIC_IN_USE);
    }

    @Test
    void deleteTopicRemovesUnusedLeafTopic() {
        UUID subtopicId = UUID.randomUUID();
        Topic subtopic = topic(subtopicId, "Ratios", "ratios", UUID.randomUUID(), (short) 1);
        when(topicRepository.findById(subtopicId)).thenReturn(Optional.of(subtopic));
        when(topicRepository.existsByParentId(subtopicId)).thenReturn(false);
        when(topicUsageGuard.isTopicInUse(subtopicId)).thenReturn(false);

        topicService.deleteTopic(subtopicId);

        verify(topicRepository).delete(subtopic);
        verify(topicRepository).flush();
    }

    @Test
    void listTopicsBuildsTreeAndFiltersBySearchWhileKeepingParentSubject() {
        UUID aptitudeId = UUID.randomUUID();
        UUID codingId = UUID.randomUUID();
        Topic aptitude = topic(aptitudeId, "Aptitude", "aptitude", null, (short) 0);
        Topic numberSystem = topic(UUID.randomUUID(), "Number System", "number-system", aptitudeId, (short) 1);
        Topic profitLoss = topic(UUID.randomUUID(), "Profit & Loss", "profit-loss", aptitudeId, (short) 1);
        Topic algorithms = topic(codingId, "Algorithms", "algorithms", null, (short) 0);

        when(topicRepository.findAllByOrderByDepthAscDisplayOrderAscNameAsc())
                .thenReturn(List.of(aptitude, algorithms, numberSystem, profitLoss));

        TopicTreeResponse full = topicService.listTopics(null);
        assertThat(full.roots()).hasSize(2);
        assertThat(full.roots().getFirst().children()).hasSize(2);
        assertThat(full.flat()).hasSize(4);

        TopicTreeResponse filtered = topicService.listTopics("profit");
        assertThat(filtered.roots()).hasSize(1);
        assertThat(filtered.roots().getFirst().name()).isEqualTo("Aptitude");
        assertThat(filtered.roots().getFirst().children())
                .extracting(TopicNodeResponse::name)
                .containsExactly("Profit & Loss");
        assertThat(filtered.flat()).hasSize(2);
    }

    @Test
    void getTopicThrowsWhenMissing() {
        UUID missingId = UUID.randomUUID();
        when(topicRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> topicService.getTopic(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private Topic topic(UUID id, String name, String slug, UUID parentId, short depth) {
        Topic t = new Topic();
        t.setId(id);
        t.setName(name);
        t.setSlug(slug);
        t.setParentId(parentId);
        t.setDepth(depth);
        t.setDisplayOrder(0);
        t.setLockVersion(0L);
        t.setCreatedAt(Instant.now());
        t.setUpdatedAt(Instant.now());
        return t;
    }
}
