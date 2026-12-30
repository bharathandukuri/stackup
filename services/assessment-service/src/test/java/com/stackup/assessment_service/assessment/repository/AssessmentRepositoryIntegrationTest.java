package com.stackup.assessment_service.assessment.repository;

import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentOptionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionMediaRef;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionMediaRefId;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.AssessmentWindowState;
import com.stackup.assessment_service.assessment.repository.AssessmentRepositoryCustom.DraftQuestionCommand;
import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqOption;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.media.repository.StoredFileRepository;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.OrphanCandidate;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.UpsertStoredFileCommand;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.topic.model.Topic;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssessmentRepositoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private AssessmentQuestionRepository assessmentQuestionRepository;

    @Autowired
    private AssessmentQuestionSnapshotRepository snapshotRepository;

    @Autowired
    private AssessmentQuestionMediaRefRepository snapshotMediaRefRepository;

    @Autowired
    private McqRepository mcqRepository;

    @Autowired
    private StoredFileRepository storedFileRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void filtersByStatusWindowStateEscapedSearchAndAggregatesTotals() {
        UUID topicId = saveTopic("Algorithms");
        Mcq q1 = saveMcq(topicId, "Prompt 1", McqStatus.PUBLISHED);
        Mcq q2 = saveMcq(topicId, "Prompt 2", McqStatus.DRAFT);

        Instant now = Instant.now();
        Assessment draftUnscheduled = saveAssessment(
                "Draft 100% Quiz", AssessmentStatus.DRAFT, 30, null, null);
        Assessment publishedUpcoming = saveAssessment(
                "Upcoming Assessment", AssessmentStatus.PUBLISHED, 40,
                now.plus(2, ChronoUnit.HOURS), now.plus(4, ChronoUnit.HOURS));
        Assessment publishedLive = saveAssessment(
                "Live_Check Assessment", AssessmentStatus.PUBLISHED, 45,
                now.minus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS));
        Assessment archivedEnded = saveAssessment(
                "Past Archive", AssessmentStatus.ARCHIVED, 60,
                now.minus(5, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS));

        assessmentRepository.replaceDraftQuestions(
                draftUnscheduled.getId(),
                draftUnscheduled.getLockVersion(),
                List.of(
                        new DraftQuestionCommand(q1.getId(), new BigDecimal("2.00"), new BigDecimal("0.50")),
                        new DraftQuestionCommand(q2.getId(), new BigDecimal("3.00"), BigDecimal.ZERO)));

        saveSnapshotWithOneOption(publishedLive.getId(), q1.getId(), new BigDecimal("5.00"), null);

        // UNSCHEDULED + LIKE escaping for '%' + invalid sort fallback
        Page<AssessmentSummaryRow> pctSearch = assessmentRepository.findSummaryPage(
                new AssessmentFilter(AssessmentStatus.DRAFT, AssessmentWindowState.UNSCHEDULED, "100%"),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "invalidColumn")));
        assertThat(pctSearch.getTotalElements()).isEqualTo(1L);
        assertThat(pctSearch.getContent().getFirst().id()).isEqualTo(draftUnscheduled.getId());
        assertThat(pctSearch.getContent().getFirst().questionCount()).isEqualTo(2);
        assertThat(pctSearch.getContent().getFirst().totalMarks()).isEqualByComparingTo("5.00");

        // UPCOMING window state
        Page<AssessmentSummaryRow> upcomingSearch = assessmentRepository.findSummaryPage(
                new AssessmentFilter(AssessmentStatus.PUBLISHED, AssessmentWindowState.UPCOMING, null),
                PageRequest.of(0, 10));
        assertThat(upcomingSearch.getTotalElements()).isEqualTo(1L);
        assertThat(upcomingSearch.getContent().getFirst().id()).isEqualTo(publishedUpcoming.getId());

        // LIVE + LIKE escaping for '_'
        Page<AssessmentSummaryRow> liveUnderscoreSearch = assessmentRepository.findSummaryPage(
                new AssessmentFilter(AssessmentStatus.PUBLISHED, AssessmentWindowState.LIVE, "live_check"),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "title")));
        assertThat(liveUnderscoreSearch.getTotalElements()).isEqualTo(1L);
        assertThat(liveUnderscoreSearch.getContent().getFirst().id()).isEqualTo(publishedLive.getId());
        assertThat(liveUnderscoreSearch.getContent().getFirst().questionCount()).isEqualTo(1);
        assertThat(liveUnderscoreSearch.getContent().getFirst().totalMarks()).isEqualByComparingTo("5.00");

        // ENDED + ARCHIVED
        Page<AssessmentSummaryRow> endedArchiveSearch = assessmentRepository.findSummaryPage(
                new AssessmentFilter(AssessmentStatus.ARCHIVED, AssessmentWindowState.ENDED, null),
                PageRequest.of(0, 10));
        assertThat(endedArchiveSearch.getTotalElements()).isEqualTo(1L);
        assertThat(endedArchiveSearch.getContent().getFirst().id()).isEqualTo(archivedEnded.getId());
    }

    @Test
    void reordersAndSwapsDraftQuestionPositionsWithoutTrippingUniqueOrderConstraint() {
        UUID topicId = saveTopic("Data Structures");
        Mcq q1 = saveMcq(topicId, "Q1", McqStatus.PUBLISHED);
        Mcq q2 = saveMcq(topicId, "Q2", McqStatus.PUBLISHED);
        Mcq q3 = saveMcq(topicId, "Q3", McqStatus.DRAFT);

        Assessment draft = saveAssessment("Reorder Quiz", AssessmentStatus.DRAFT, 30, null, null);

        Long v1 = assessmentRepository.replaceDraftQuestions(
                draft.getId(),
                draft.getLockVersion(),
                List.of(
                        new DraftQuestionCommand(q1.getId(), new BigDecimal("1.00"), BigDecimal.ZERO),
                        new DraftQuestionCommand(q2.getId(), new BigDecimal("2.00"), new BigDecimal("0.25")),
                        new DraftQuestionCommand(q3.getId(), new BigDecimal("3.00"), new BigDecimal("0.50"))));
        assertThat(v1).isEqualTo(1L);

        // Swap [q1, q2, q3] -> [q3, q1, q2]
        Long v2 = assessmentRepository.replaceDraftQuestions(
                draft.getId(),
                v1,
                List.of(
                        new DraftQuestionCommand(q3.getId(), new BigDecimal("3.00"), new BigDecimal("0.50")),
                        new DraftQuestionCommand(q1.getId(), new BigDecimal("1.00"), BigDecimal.ZERO),
                        new DraftQuestionCommand(q2.getId(), new BigDecimal("2.00"), new BigDecimal("0.25"))));
        assertThat(v2).isEqualTo(2L);

        List<AssessmentDraftQuestionRow> rows = assessmentRepository.findDraftQuestions(draft.getId());
        assertThat(rows).extracting(AssessmentDraftQuestionRow::mcqId)
                .containsExactly(q3.getId(), q1.getId(), q2.getId());
        assertThat(rows).extracting(AssessmentDraftQuestionRow::questionOrder)
                .containsExactly(0, 1, 2);
        assertThat(rows.get(0).mcqStatus()).isEqualTo(McqStatus.DRAFT);
        assertThat(rows.get(0).options()).hasSize(2);
    }

    @Test
    void replaceDraftQuestionsRejectsStaleLockVersionAndNonDraftStatus() {
        UUID topicId = saveTopic("OS");
        Mcq q1 = saveMcq(topicId, "Thread vs Process", McqStatus.PUBLISHED);
        Mcq q2 = saveMcq(topicId, "Deadlock", McqStatus.PUBLISHED);

        Assessment draft = saveAssessment("Versioned Draft", AssessmentStatus.DRAFT, 20, null, null);
        Long v1 = assessmentRepository.replaceDraftQuestions(
                draft.getId(),
                draft.getLockVersion(),
                List.of(new DraftQuestionCommand(q1.getId(), BigDecimal.ONE, BigDecimal.ZERO)));
        assertThat(v1).isEqualTo(1L);

        // Stale lockVersion returns null and leaves existing question untouched
        Long staleResult = assessmentRepository.replaceDraftQuestions(
                draft.getId(),
                0L,
                List.of(new DraftQuestionCommand(q2.getId(), BigDecimal.TEN, BigDecimal.ZERO)));
        assertThat(staleResult).isNull();
        assertThat(assessmentRepository.findDraftQuestions(draft.getId()))
                .extracting(AssessmentDraftQuestionRow::mcqId)
                .containsExactly(q1.getId());

        // Non-DRAFT status also returns null atomically even with matching lockVersion
        Assessment published = saveAssessment("Published Assessment", AssessmentStatus.PUBLISHED, 20, null, null);
        Long nonDraftResult = assessmentRepository.replaceDraftQuestions(
                published.getId(),
                published.getLockVersion(),
                List.of(new DraftQuestionCommand(q1.getId(), BigDecimal.ONE, BigDecimal.ZERO)));
        assertThat(nonDraftResult).isNull();
        assertThat(assessmentRepository.findDraftQuestions(published.getId())).isEmpty();
    }

    @Test
    void snapshotMediaRefsSurviveScheduledAndImmediateCleanupPaths() {
        UUID topicId = saveTopic("Networking");
        Mcq mcq = saveMcq(topicId, "Packet flow", McqStatus.PUBLISHED);

        UUID snapshotFileId = UUID.randomUUID();
        String hash = "9".repeat(64);
        storedFileRepository.upsertStoredFile(new UpsertStoredFileCommand(
                snapshotFileId, hash, "99/99/" + hash + "-" + snapshotFileId + ".png",
                "image/png", 128L, "packet.png", 16, 16, null));

        // Age file past orphan cutoff
        Instant staleTime = Instant.now().minus(4, ChronoUnit.HOURS);
        jdbcTemplate.update(
                "UPDATE stored_files SET last_used_at = ? WHERE id = ?",
                Timestamp.from(staleTime),
                snapshotFileId);

        Assessment published = saveAssessment("Net Exam", AssessmentStatus.PUBLISHED, 30, null, null);
        saveSnapshotWithOneOption(published.getId(), mcq.getId(), BigDecimal.ONE, snapshotFileId);

        assertThat(snapshotMediaRefRepository.existsByIdFileId(snapshotFileId)).isTrue();
        assertThat(snapshotMediaRefRepository.findFileIdsByAssessmentId(published.getId()))
                .containsExactly(snapshotFileId);

        Instant cutoff = Instant.now().minus(1, ChronoUnit.HOURS);

        // 1. Scheduled orphan cleanup path: lockOrphanCandidatesBefore & deleteUnreferencedByIdsBefore skip it
        List<OrphanCandidate> candidates = transactionTemplate.execute(
                status -> storedFileRepository.lockOrphanCandidatesBefore(cutoff, null, null, 10));
        assertThat(candidates).extracting(OrphanCandidate::id).doesNotContain(snapshotFileId);

        List<String> scheduledDeleted = transactionTemplate.execute(
                status -> storedFileRepository.deleteUnreferencedByIdsBefore(List.of(snapshotFileId), cutoff));
        assertThat(scheduledDeleted).isEmpty();

        // 2. Immediate cleanup path: deleteUnreferencedByIds skips it
        List<String> immediateDeleted = transactionTemplate.execute(
                status -> storedFileRepository.deleteUnreferencedByIds(List.of(snapshotFileId)));
        assertThat(immediateDeleted).isEmpty();
        assertThat(storedFileRepository.findById(snapshotFileId)).isPresent();

        // Deleting snapshots frees the file for immediate cleanup
        transactionTemplate.executeWithoutResult(
                status -> snapshotRepository.deleteByAssessmentId(published.getId()));
        assertThat(snapshotMediaRefRepository.existsByIdFileId(snapshotFileId)).isFalse();

        List<String> deletedAfterSnapshotRemoval = transactionTemplate.execute(
                status -> storedFileRepository.deleteUnreferencedByIds(List.of(snapshotFileId)));
        assertThat(deletedAfterSnapshotRemoval).hasSize(1);
        assertThat(storedFileRepository.findById(snapshotFileId)).isEmpty();
    }

    @Test
    void databaseConstraintsRejectDuplicateMcqsDuplicatePositionsNonPositiveMarksAndNegativeMarks() {
        UUID topicId = saveTopic("Databases");
        Mcq q1 = saveMcq(topicId, "SQL Joins", McqStatus.PUBLISHED);
        Mcq q2 = saveMcq(topicId, "Indexes", McqStatus.PUBLISHED);
        Assessment draft = saveAssessment("Constraint Check", AssessmentStatus.DRAFT, 30, null, null);

        jdbcTemplate.update(
                "INSERT INTO assessment_questions (id, assessment_id, mcq_id, question_order, marks, negative_marks) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), draft.getId(), q1.getId(), 0, new BigDecimal("1.00"), BigDecimal.ZERO);

        // Duplicate MCQ in same assessment
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO assessment_questions (id, assessment_id, mcq_id, question_order, marks, negative_marks) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), draft.getId(), q1.getId(), 1, new BigDecimal("1.00"), BigDecimal.ZERO))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Duplicate position in same assessment
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO assessment_questions (id, assessment_id, mcq_id, question_order, marks, negative_marks) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), draft.getId(), q2.getId(), 0, new BigDecimal("1.00"), BigDecimal.ZERO))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Non-positive marks (0 and negative)
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO assessment_questions (id, assessment_id, mcq_id, question_order, marks, negative_marks) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), draft.getId(), q2.getId(), 1, BigDecimal.ZERO, BigDecimal.ZERO))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO assessment_questions (id, assessment_id, mcq_id, question_order, marks, negative_marks) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), draft.getId(), q2.getId(), 1, new BigDecimal("-1.00"), BigDecimal.ZERO))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Negative negative_marks
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO assessment_questions (id, assessment_id, mcq_id, question_order, marks, negative_marks) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), draft.getId(), q2.getId(), 1, new BigDecimal("1.00"), new BigDecimal("-0.25")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void draftAndSnapshotHelpersLockAndLoadAssociationsCleanly() {
        UUID topicId = saveTopic("Compilers");
        Mcq q1 = saveMcq(topicId, "Lexing", McqStatus.PUBLISHED);
        Assessment draft = saveAssessment("Lockable Draft", AssessmentStatus.DRAFT, 25, null, null);

        assessmentRepository.replaceDraftQuestions(
                draft.getId(),
                draft.getLockVersion(),
                List.of(new DraftQuestionCommand(q1.getId(), BigDecimal.ONE, BigDecimal.ZERO)));

        assertThat(assessmentQuestionRepository.existsByMcqId(q1.getId())).isTrue();
        assertThat(assessmentQuestionRepository.existsByMcqIdIn(List.of(q1.getId()))).isTrue();

        Assessment locked = transactionTemplate.execute(
                status -> assessmentRepository.findByIdForUpdate(draft.getId()).orElseThrow());
        assertThat(locked.getLockVersion()).isEqualTo(1L);

        Assessment published = saveAssessment("Snapshot Load", AssessmentStatus.PUBLISHED, 25, null, null);
        saveSnapshotWithOneOption(published.getId(), q1.getId(), new BigDecimal("2.00"), null);

        assertThat(snapshotRepository.existsBySourceMcqId(q1.getId())).isTrue();
        assertThat(snapshotRepository.existsBySourceMcqIdIn(List.of(q1.getId()))).isTrue();
        List<AssessmentQuestionSnapshot> loaded =
                snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(published.getId());
        assertThat(loaded).hasSize(1);
        assertThat(loaded.getFirst().getOptions()).hasSize(1);
    }

    private UUID saveTopic(String name) {
        Topic topic = new Topic();
        topic.setName(name);
        topic.setSlug(name.toLowerCase().replace(' ', '-') + "-" + UUID.randomUUID().toString().substring(0, 6));
        topic.setDepth((short) 0);
        topic.setDisplayOrder(0);
        return topicRepository.saveAndFlush(topic).getId();
    }

    private Assessment saveAssessment(
            String title,
            AssessmentStatus status,
            int durationMinutes,
            Instant startsAt,
            Instant endsAt) {
        Assessment a = new Assessment();
        a.setTitle(title);
        a.setDescription("Desc");
        a.setInstructionsMarkdown("Read carefully");
        a.setStatus(status);
        a.setDurationMinutes(durationMinutes);
        a.setStartsAt(startsAt);
        a.setEndsAt(endsAt);
        return assessmentRepository.saveAndFlush(a);
    }

    private Mcq saveMcq(UUID topicId, String prompt, McqStatus status) {
        Mcq mcq = new Mcq();
        mcq.setTopicId(topicId);
        mcq.setPromptMarkdown(prompt);
        mcq.setDifficulty(McqDifficulty.MEDIUM);
        mcq.setSelectionMode(McqSelectionMode.SINGLE);
        mcq.setStatus(status);
        McqOption o1 = new McqOption();
        o1.setOptionOrder(0);
        o1.setLabelMarkdown("Yes");
        o1.setCorrect(true);
        McqOption o2 = new McqOption();
        o2.setOptionOrder(1);
        o2.setLabelMarkdown("No");
        o2.setCorrect(false);
        mcq.replaceOptions(List.of(o1, o2));
        return mcqRepository.saveAndFlush(mcq);
    }

    private void saveSnapshotWithOneOption(
            UUID assessmentId,
            UUID sourceMcqId,
            BigDecimal marks,
            UUID mediaFileId) {
        AssessmentQuestionSnapshot snap = new AssessmentQuestionSnapshot();
        snap.setAssessmentId(assessmentId);
        snap.setSourceMcqId(sourceMcqId);
        snap.setQuestionOrder(0);
        snap.setMarks(marks);
        snap.setNegativeMarks(BigDecimal.ZERO);
        snap.setPromptMarkdown(mediaFileId != null ? "Snap ![img](file:" + mediaFileId + ")" : "Snap prompt");
        snap.setDifficulty(McqDifficulty.MEDIUM);
        snap.setSelectionMode(McqSelectionMode.SINGLE);
        AssessmentOptionSnapshot opt = new AssessmentOptionSnapshot();
        opt.setOptionOrder(0);
        opt.setLabelMarkdown("True");
        opt.setCorrect(true);
        snap.replaceOptions(List.of(opt));
        AssessmentQuestionSnapshot saved = snapshotRepository.saveAndFlush(snap);
        if (mediaFileId != null) {
            snapshotMediaRefRepository.saveAndFlush(new AssessmentQuestionMediaRef(
                    new AssessmentQuestionMediaRefId(saved.getId(), mediaFileId)));
        }
    }
}
