package com.stackup.assessment_service.mcq.repository;

import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqOption;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.media.repository.StoredFileRepository;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.UpsertStoredFileCommand;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.model.Topic;
import com.stackup.assessment_service.topic.repository.TopicRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class McqRepositoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private McqRepository mcqRepository;

    @Autowired
    private McqMediaRefRepository mcqMediaRefRepository;

    @Autowired
    private StoredFileRepository storedFileRepository;

    @Autowired
    private TopicRepository topicRepository;

    @Test
    void customMcqSummaryPageAndMediaRefAndTopicQueriesWork() {
        Topic root = createTopic("Math", null, (short) 0);
        Topic child = createTopic("Number Theory", root.getId(), (short) 1);
        Topic other = createTopic("Chemistry", null, (short) 0);

        // TopicRepository derived & @Query methods
        assertThat(topicRepository.findByParentIdOrderByDisplayOrderAscNameAsc(root.getId()))
                .extracting(Topic::getId)
                .containsExactly(child.getId());
        assertThat(topicRepository.findTopicAndChildIds(root.getId()))
                .containsExactlyInAnyOrder(root.getId(), child.getId());

        Mcq m1 = saveMcq(child.getId(), "Prime 50% check", McqDifficulty.EASY, McqStatus.PUBLISHED);
        Mcq m2 = saveMcq(root.getId(), "Modulo_op check", McqDifficulty.HARD, McqStatus.DRAFT);
        saveMcq(other.getId(), "Mole concept", McqDifficulty.MEDIUM, McqStatus.PUBLISHED);

        // Empty topicIds returns empty page cleanly
        Page<McqSummaryRow> empty = mcqRepository.findSummaryPage(
                new McqFilter(List.of(), null, null, null),
                PageRequest.of(0, 10));
        assertThat(empty.getTotalElements()).isZero();

        // Filter by parent+child topicIds + LIKE escaping for % and _ + invalid sort fallback
        Page<McqSummaryRow> pctPage = mcqRepository.findSummaryPage(
                new McqFilter(List.of(root.getId(), child.getId()), null, null, "50%"),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "nonExistentColumn")));
        assertThat(pctPage.getTotalElements()).isEqualTo(1L);
        assertThat(pctPage.getContent().getFirst().id()).isEqualTo(m1.getId());
        assertThat(pctPage.getContent().getFirst().optionCount()).isEqualTo(2);

        Page<McqSummaryRow> underscorePage = mcqRepository.findSummaryPage(
                new McqFilter(null, McqDifficulty.HARD, McqStatus.DRAFT, "modulo_op"),
                PageRequest.of(0, 10));
        assertThat(underscorePage.getTotalElements()).isEqualTo(1L);
        assertThat(underscorePage.getContent().getFirst().id()).isEqualTo(m2.getId());

        // McqMediaRefRepository.replaceMediaRefs
        UUID fileA = UUID.randomUUID();
        UUID fileB = UUID.randomUUID();
        storedFileRepository.upsertStoredFile(new UpsertStoredFileCommand(
                fileA, "a".repeat(64), "aa/aa/" + fileA + ".png", "image/png", 10L, "a.png", 10, 10, null));
        storedFileRepository.upsertStoredFile(new UpsertStoredFileCommand(
                fileB, "b".repeat(64), "bb/bb/" + fileB + ".png", "image/png", 10L, "b.png", 10, 10, null));

        mcqMediaRefRepository.replaceMediaRefs(m1.getId(), List.of(fileA, fileB));
        assertThat(mcqMediaRefRepository.existsByIdFileId(fileA)).isTrue();
        assertThat(mcqMediaRefRepository.existsByIdFileId(fileB)).isTrue();

        mcqMediaRefRepository.replaceMediaRefs(m1.getId(), List.of(fileB));
        assertThat(mcqMediaRefRepository.existsByIdFileId(fileA)).isFalse();
        assertThat(mcqMediaRefRepository.existsByIdFileId(fileB)).isTrue();

        mcqMediaRefRepository.replaceMediaRefs(m1.getId(), List.of());
        assertThat(mcqMediaRefRepository.existsByIdFileId(fileB)).isFalse();

        // lockByIdsForUpdate locks in PostgreSQL unsigned UUID order and ignores unknown IDs
        UUID missingId = UUID.randomUUID();
        List<UUID> expectedOrder = List.of(m1.getId(), m2.getId()).stream()
                .sorted(Comparator.comparing(UUID::toString))
                .toList();
        assertThat(mcqRepository.lockByIdsForUpdate(List.of(m2.getId(), missingId, m1.getId())))
                .containsExactlyElementsOf(expectedOrder);
    }

    private Topic createTopic(String name, UUID parentId, short depth) {
        Topic t = new Topic();
        t.setName(name);
        t.setSlug(name.toLowerCase().replace(' ', '-'));
        t.setParentId(parentId);
        t.setDepth(depth);
        t.setDisplayOrder(0);
        return topicRepository.saveAndFlush(t);
    }

    private Mcq saveMcq(
            UUID topicId,
            String prompt,
            McqDifficulty difficulty,
            McqStatus status) {
        Mcq mcq = new Mcq();
        mcq.setTopicId(topicId);
        mcq.setPromptMarkdown(prompt);
        mcq.setDifficulty(difficulty);
        mcq.setSelectionMode(McqSelectionMode.SINGLE);
        mcq.setStatus(status);
        McqOption o1 = new McqOption();
        o1.setOptionOrder(0);
        o1.setLabelMarkdown("A");
        o1.setCorrect(true);
        McqOption o2 = new McqOption();
        o2.setOptionOrder(1);
        o2.setLabelMarkdown("B");
        o2.setCorrect(false);
        mcq.replaceOptions(List.of(o1, o2));
        return mcqRepository.saveAndFlush(mcq);
    }
}
