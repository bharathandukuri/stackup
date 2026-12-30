package com.stackup.assessment_service.media.repository;

import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentOptionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionMediaRef;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionMediaRefId;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionMediaRefRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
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

import java.math.BigDecimal;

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
    private AssessmentRepository assessmentRepository;

    @Autowired
    private AssessmentQuestionSnapshotRepository assessmentSnapshotRepository;

    @Autowired
    private AssessmentQuestionMediaRefRepository assessmentMediaRefRepository;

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

        // lockByIdsForUpdate & lockAndTouchExistingFileIds lock existing rows and omit missing IDs
        UUID nonExistentId = UUID.randomUUID();
        var locked = transactionTemplate.execute(
                status -> storedFileRepository.lockByIdsForUpdate(List.of(referencedId, nonExistentId)));
        assertThat(locked).containsExactly(referencedId);

        Instant beforeLockTouch = storedFileRepository.findById(referencedId).orElseThrow().getLastUsedAt();
        var touchedLocked = transactionTemplate.execute(
                status -> storedFileRepository.lockAndTouchExistingFileIds(List.of(referencedId, nonExistentId)));
        assertThat(touchedLocked).containsExactly(referencedId);
        assertThat(storedFileRepository.findById(referencedId).orElseThrow().getLastUsedAt())
                .isAfterOrEqualTo(beforeLockTouch);

        // findExistingStorageKeys filters present keys cleanly
        String refKey = "22/22/" + hash2 + "-" + referencedId + ".webp";
        assertThat(storedFileRepository.findExistingStorageKeys(List.of(refKey, "aa/bb/missing.png")))
                .containsExactly(refKey);

        // deleteUnreferencedByIds deletes an unreferenced file immediately without cutoff while sparing referenced
        UUID freshUnreferenced = UUID.randomUUID();
        String hash3 = "3".repeat(64);
        String freshKey = "33/33/" + hash3 + "-" + freshUnreferenced + ".png";
        storedFileRepository.upsertStoredFile(new UpsertStoredFileCommand(
                freshUnreferenced, hash3, freshKey, "image/png", 64L, "fresh.png", 8, 8, null));

        List<String> immediateDeleted = transactionTemplate.execute(
                status -> storedFileRepository.deleteUnreferencedByIds(List.of(freshUnreferenced, referencedId)));
        assertThat(immediateDeleted).containsExactly(freshKey);
        assertThat(storedFileRepository.findById(freshUnreferenced)).isEmpty();
        assertThat(storedFileRepository.findById(referencedId)).isPresent();

        // Snapshot media ref protects stored file even when mcq_media_refs does not reference it
        UUID snapshotOnlyFileId = UUID.randomUUID();
        String hash4 = "4".repeat(64);
        String snapshotKey = "44/44/" + hash4 + "-" + snapshotOnlyFileId + ".png";
        storedFileRepository.upsertStoredFile(new UpsertStoredFileCommand(
                snapshotOnlyFileId, hash4, snapshotKey, "image/png", 64L, "snap.png", 8, 8, null));
        jdbcTemplate.update("UPDATE stored_files SET last_used_at = ? WHERE id = ?", Timestamp.from(staleTime), snapshotOnlyFileId);

        Assessment published = new Assessment();
        published.setTitle("Snap Lock Test");
        published.setStatus(AssessmentStatus.PUBLISHED);
        published.setDurationMinutes(15);
        UUID assessmentId = assessmentRepository.saveAndFlush(published).getId();

        AssessmentQuestionSnapshot snapshot = new AssessmentQuestionSnapshot();
        snapshot.setAssessmentId(assessmentId);
        snapshot.setSourceMcqId(savedMcq.getId());
        snapshot.setQuestionOrder(0);
        snapshot.setMarks(BigDecimal.ONE);
        snapshot.setNegativeMarks(BigDecimal.ZERO);
        snapshot.setPromptMarkdown("Img ![s](file:" + snapshotOnlyFileId + ")");
        snapshot.setDifficulty(McqDifficulty.EASY);
        snapshot.setSelectionMode(McqSelectionMode.SINGLE);
        AssessmentOptionSnapshot snapOpt = new AssessmentOptionSnapshot();
        snapOpt.setOptionOrder(0);
        snapOpt.setLabelMarkdown("A");
        snapOpt.setCorrect(true);
        snapshot.replaceOptions(List.of(snapOpt));
        UUID snapshotId = assessmentSnapshotRepository.saveAndFlush(snapshot).getId();
        assessmentMediaRefRepository.saveAndFlush(new AssessmentQuestionMediaRef(
                new AssessmentQuestionMediaRefId(snapshotId, snapshotOnlyFileId)));

        List<OrphanCandidate> afterSnapCandidates = transactionTemplate.execute(
                status -> storedFileRepository.lockOrphanCandidatesBefore(cutoff, null, null, 10));
        assertThat(afterSnapCandidates).extracting(OrphanCandidate::id).doesNotContain(snapshotOnlyFileId);

        List<String> afterSnapDelete = transactionTemplate.execute(
                status -> storedFileRepository.deleteUnreferencedByIds(List.of(snapshotOnlyFileId)));
        assertThat(afterSnapDelete).isEmpty();
        assertThat(storedFileRepository.findById(snapshotOnlyFileId)).isPresent();
    }
}
