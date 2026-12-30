package com.stackup.assessment_service.mcq.service;

import com.stackup.assessment_service.common.exception.ConflictException;
import com.stackup.assessment_service.common.exception.ErrorCode;
import com.stackup.assessment_service.mcq.dto.BulkMcqIdsRequest;
import com.stackup.assessment_service.mcq.dto.BulkMcqStatusRequest;
import com.stackup.assessment_service.mcq.dto.BulkMcqTopicRequest;
import com.stackup.assessment_service.mcq.dto.CreateMcqRequest;
import com.stackup.assessment_service.mcq.dto.DuplicateMcqRequest;
import com.stackup.assessment_service.mcq.dto.McqOptionRequest;
import com.stackup.assessment_service.mcq.dto.McqResponse;
import com.stackup.assessment_service.mcq.dto.UpdateMcqRequest;
import com.stackup.assessment_service.mcq.dto.UpdateMcqStatusRequest;
import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqOption;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqMediaRefRepository;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.media.service.MediaStorageService;
import com.stackup.assessment_service.topic.model.Topic;
import com.stackup.assessment_service.topic.repository.TopicRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class McqServiceTest {

    @Mock
    private McqRepository mcqRepository;

    @Mock
    private McqMediaRefRepository mcqMediaRefRepository;

    @Mock
    private TopicRepository topicRepository;

    @Mock
    private MarkdownMediaService markdownMediaService;

    @Mock
    private MediaStorageService mediaStorageService;

    @Mock
    private McqUsageGuard mcqUsageGuard;

    private McqService mcqService;

    @BeforeEach
    void setUp() {
        mcqService = new McqService(
                mcqRepository,
                mcqMediaRefRepository,
                topicRepository,
                markdownMediaService,
                mediaStorageService,
                mcqUsageGuard);
    }

    @Test
    void validatesSingleAndMultiCorrectOptionCounts() {
        UUID topicId = UUID.randomUUID();
        Topic topic = new Topic();
        topic.setId(topicId);
        topic.setName("Aptitude");
        when(topicRepository.findById(topicId)).thenReturn(Optional.of(topic));

        // SINGLE with 2 correct options rejected
        assertThatThrownBy(() -> mcqService.createMcq(
                new CreateMcqRequest(
                        topicId,
                        "Question?",
                        null,
                        List.of(
                                new McqOptionRequest("A", true),
                                new McqOptionRequest("B", true)),
                        McqDifficulty.EASY,
                        McqSelectionMode.SINGLE,
                        McqStatus.DRAFT,
                        Map.of()),
                List.of(),
                UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exactly one correct");

        // MULTI with 0 correct options rejected
        assertThatThrownBy(() -> mcqService.createMcq(
                new CreateMcqRequest(
                        topicId,
                        "Question?",
                        null,
                        List.of(
                                new McqOptionRequest("A", false),
                                new McqOptionRequest("B", false)),
                        McqDifficulty.EASY,
                        McqSelectionMode.MULTI,
                        McqStatus.DRAFT,
                        Map.of()),
                List.of(),
                UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least one correct");
    }

    @Test
    void assessmentGuardBlocksDeleteOnlyWhileAllowingEditsStatusChangesMovesAndDuplicate() {
        UUID topicId = UUID.randomUUID();
        Topic topic = new Topic();
        topic.setId(topicId);
        topic.setName("Algebra");

        UUID mcqId = UUID.randomUUID();
        Mcq existing = new Mcq();
        existing.setId(mcqId);
        existing.setTopicId(topicId);
        existing.setPromptMarkdown("Solve $x$");
        existing.setDifficulty(McqDifficulty.MEDIUM);
        existing.setSelectionMode(McqSelectionMode.SINGLE);
        existing.setStatus(McqStatus.PUBLISHED);
        existing.setLockVersion(2L);

        McqOption opt1 = new McqOption();
        opt1.setId(UUID.randomUUID());
        opt1.setOptionOrder(0);
        opt1.setLabelMarkdown("1");
        opt1.setCorrect(true);
        McqOption opt2 = new McqOption();
        opt2.setId(UUID.randomUUID());
        opt2.setOptionOrder(1);
        opt2.setLabelMarkdown("2");
        opt2.setCorrect(false);
        existing.replaceOptions(List.of(opt1, opt2));

        when(mcqRepository.lockByIdsForUpdate(List.of(mcqId))).thenReturn(List.of(mcqId));
        when(mcqRepository.findAllById(List.of(mcqId))).thenReturn(List.of(existing));
        when(mcqUsageGuard.isUsedInAnyAssessment(mcqId)).thenReturn(true);
        when(mcqUsageGuard.isAnyUsedInAssessment(List.of(mcqId))).thenReturn(true);

        // Cannot delete or bulk-delete when used in any assessment
        assertThatThrownBy(() -> mcqService.deleteMcq(mcqId))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MCQ_IN_USE);

        assertThatThrownBy(() -> mcqService.bulkDelete(new BulkMcqIdsRequest(List.of(mcqId))))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((ConflictException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MCQ_IN_USE);
        verify(mcqRepository, never()).deleteAll(any());

        // CAN edit, change status (DRAFT or ARCHIVED), bulk-move topic, and duplicate
        when(mcqRepository.findById(mcqId)).thenReturn(Optional.of(existing));
        when(topicRepository.findById(topicId)).thenReturn(Optional.of(topic));
        when(mcqRepository.saveAndFlush(any(Mcq.class))).thenAnswer(inv -> {
            Mcq saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
            }
            return saved;
        });
        when(markdownMediaService.expandForResponse(any())).thenAnswer(inv -> inv.getArgument(0));
        when(markdownMediaService.extractReferencedFileIds(any())).thenReturn(Set.of());
        when(markdownMediaService.extractExistingFileIds(any())).thenReturn(Set.of());
        when(markdownMediaService.processForStorage(any(), any(), any(), any()))
                .thenReturn(new MarkdownMediaService.ProcessedMarkdownResult(
                        List.of("Updated prompt", "", "A", "B"),
                        Set.of()));

        McqResponse edited = mcqService.updateMcq(
                mcqId,
                new UpdateMcqRequest(
                        topicId,
                        "Updated prompt",
                        null,
                        List.of(new McqOptionRequest("A", true), new McqOptionRequest("B", false)),
                        McqDifficulty.MEDIUM,
                        McqSelectionMode.SINGLE,
                        McqStatus.PUBLISHED,
                        Map.of(),
                        2L),
                List.of(),
                UUID.randomUUID());
        assertThat(edited.promptMarkdown()).isEqualTo("Updated prompt");

        McqResponse reverted = mcqService.updateMcqStatus(mcqId, new UpdateMcqStatusRequest(McqStatus.DRAFT, 2L));
        assertThat(reverted.status()).isEqualTo(McqStatus.DRAFT);

        assertThat(mcqService.bulkUpdateStatus(new BulkMcqStatusRequest(List.of(mcqId), McqStatus.ARCHIVED))
                .affectedCount()).isEqualTo(1);
        assertThat(mcqService.bulkUpdateTopic(new BulkMcqTopicRequest(List.of(mcqId), topicId))
                .affectedCount()).isEqualTo(1);

        McqResponse duplicated = mcqService.duplicateMcq(mcqId, new DuplicateMcqRequest(null), UUID.randomUUID());
        assertThat(duplicated.id()).isNotEqualTo(mcqId);
        assertThat(duplicated.status()).isEqualTo(McqStatus.DRAFT);
    }

    @Test
    void updateMcqLocksMcqRowBeforeStoredFilesIncludingOptionsOnlyEdits() {
        UUID topicId = UUID.randomUUID();
        Topic topic = new Topic();
        topic.setId(topicId);
        topic.setName("Trees");

        UUID mcqId = UUID.randomUUID();
        UUID fileId = UUID.randomUUID();
        Mcq existing = new Mcq();
        existing.setId(mcqId);
        existing.setTopicId(topicId);
        existing.setPromptMarkdown("Img ![tree](file:" + fileId + ")");
        existing.setDifficulty(McqDifficulty.EASY);
        existing.setSelectionMode(McqSelectionMode.SINGLE);
        existing.setStatus(McqStatus.PUBLISHED);
        existing.setLockVersion(0L);

        when(mcqRepository.lockByIdsForUpdate(List.of(mcqId))).thenReturn(List.of(mcqId));
        when(mcqRepository.findById(mcqId)).thenReturn(Optional.of(existing));
        when(topicRepository.findById(topicId)).thenReturn(Optional.of(topic));
        when(mcqMediaRefRepository.findFileIdsByMcqId(mcqId)).thenReturn(Set.of(fileId));
        when(markdownMediaService.extractExistingFileIds(any())).thenReturn(Set.of(fileId));
        when(markdownMediaService.processForStorage(any(), any(), any(), any()))
                .thenReturn(new MarkdownMediaService.ProcessedMarkdownResult(
                        List.of("Img ![tree](file:" + fileId + ")", "", "New Option 1", "New Option 2"),
                        Set.of(fileId)));
        when(mcqRepository.saveAndFlush(any(Mcq.class))).thenAnswer(inv -> inv.getArgument(0));
        when(markdownMediaService.expandForResponse(any())).thenAnswer(inv -> inv.getArgument(0));

        mcqService.updateMcq(
                mcqId,
                new UpdateMcqRequest(
                        topicId,
                        "Img ![tree](/api/media/" + fileId + ")",
                        null,
                        List.of(new McqOptionRequest("New Option 1", false), new McqOptionRequest("New Option 2", true)),
                        McqDifficulty.EASY,
                        McqSelectionMode.SINGLE,
                        McqStatus.PUBLISHED,
                        Map.of(),
                        0L),
                List.of(),
                UUID.randomUUID());

        InOrder order = inOrder(mcqRepository, mediaStorageService);
        order.verify(mcqRepository).lockByIdsForUpdate(List.of(mcqId));
        order.verify(mediaStorageService).lockStoredFilesByIds(Set.of(fileId));
    }
}
