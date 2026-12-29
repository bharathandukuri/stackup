package com.stackup.assessment_service.media.repository;

import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqOption;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqMediaRefRepository;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.OrphanCandidate;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.UpsertStoredFileCommand;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.UpsertedStoredFile;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.model.Topic;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StoredFileRepositoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private StoredFileRepository storedFileRepository;

    @Autowired
    private McqRepository mcqRepository;

    @Autowired
    private McqMediaRefRepository mcqMediaRefRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void customQueriesUpsertLockCandidatesExcludeReferencedAndTouchLastUsedAt() {
        UUID candidate1 = UUID.randomUUID();
        String hash1 = "1".repeat(64);
        UpsertedStoredFile inserted = storedFileRepository.upsertStoredFile(new UpsertStoredFileCommand(
                candidate1,
                hash1,
                "11/11/" + hash1 + "-" + candidate1 + ".png",
                "image/png",
                128L,
                "a.png",
                10,
                10,
                null));
        assertThat(inserted.id()).isEqualTo(candidate1);

        // Age last_used_at, then upsert same hash -> updates last_used_at and returns existing id
        Instant oldTime = Instant.now().minus(3, ChronoUnit.HOURS);
        jdbcTemplate.update(
                "UPDATE stored_files SET last_used_at = ? WHERE id = ?",
                Timestamp.from(oldTime),
                candidate1);

        UUID candidate2 = UUID.randomUUID();
        UpsertedStoredFile deduped = storedFileRepository.upsertStoredFile(new UpsertStoredFileCommand(
                candidate2,
                hash1,
                "11/11/" + hash1 + "-" + candidate2 + ".png",
                "image/png",
                128L,
                "b.png",
                10,
                10,
                null));
        assertThat(deduped.id()).isEqualTo(candidate1);
        assertThat(deduped.lastUsedAt()).isAfter(oldTime);

        // Insert a second file that IS referenced by an MCQ
        UUID referencedId = UUID.randomUUID();
        String hash2 = "2".repeat(64);
        storedFileRepository.upsertStoredFile(new UpsertStoredFileCommand(
                referencedId,
                hash2,
                "22/22/" + hash2 + "-" + referencedId + ".webp",
                "image/webp",
                256L,
                "ref.webp",
                20,
                20,
                null));

        Topic t = new Topic();
        t.setName("Custom Query Topic");
        t.setSlug("custom-query-topic");
        t.setDepth((short) 0);
        t.setDisplayOrder(0);
        UUID topicId = topicRepository.saveAndFlush(t).getId();
        Mcq mcq = new Mcq();
        mcq.setTopicId(topicId);
        mcq.setPromptMarkdown("Uses ref");
        mcq.setDifficulty(McqDifficulty.EASY);
        mcq.setSelectionMode(McqSelectionMode.SINGLE);
        mcq.setStatus(McqStatus.DRAFT);
        McqOption o1 = new McqOption();
        o1.setOptionOrder(0);
        o1.setLabelMarkdown("A");
        o1.setCorrect(true);
        McqOption o2 = new McqOption();
        o2.setOptionOrder(1);
        o2.setLabelMarkdown("B");
        o2.setCorrect(false);
        mcq.replaceOptions(List.of(o1, o2));
        Mcq savedMcq = mcqRepository.saveAndFlush(mcq);
        mcqMediaRefRepository.replaceMediaRefs(savedMcq.getId(), List.of(referencedId));

        // Age both files past cutoff
        Instant staleTime = Instant.now().minus(4, ChronoUnit.HOURS);
        jdbcTemplate.update("UPDATE stored_files SET last_used_at = ?", Timestamp.from(staleTime));

        Instant cutoff = Instant.now().minus(1, ChronoUnit.HOURS);
        List<OrphanCandidate> candidates = transactionTemplate.execute(
                status -> storedFileRepository.lockOrphanCandidatesBefore(cutoff, null, null, 10));
        assertThat(candidates).extracting(OrphanCandidate::id).containsExactly(candidate1);

        List<String> deletedKeys = transactionTemplate.execute(
                status -> storedFileRepository.deleteUnreferencedByIdsBefore(
                        List.of(candidate1, referencedId),
                        cutoff));
        assertThat(deletedKeys).containsExactly(inserted.storageKey());
        assertThat(storedFileRepository.findById(candidate1)).isEmpty();
        assertThat(storedFileRepository.findById(referencedId)).isPresent();

        // touchLastUsedAt updates referenced file timestamp
        int touched = transactionTemplate.execute(status -> storedFileRepository.touchLastUsedAt(List.of(referencedId)));
        assertThat(touched).isEqualTo(1);
        assertThat(storedFileRepository.findById(referencedId).orElseThrow().getLastUsedAt())
                .isAfter(staleTime);
    }
}
