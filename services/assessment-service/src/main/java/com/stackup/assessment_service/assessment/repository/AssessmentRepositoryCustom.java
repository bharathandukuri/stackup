package com.stackup.assessment_service.assessment.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface AssessmentRepositoryCustom {

    Page<AssessmentSummaryRow> findSummaryPage(AssessmentFilter filter, Pageable pageable);

    List<AssessmentDraftQuestionRow> findDraftQuestions(UUID assessmentId);

    /**
     * Replaces all draft questions for an assessment (clearing existing rows first so reordering
     * never violates {@code uq_assessment_questions_order}) and explicitly increments
     * {@code lock_version} when the expected version matches.
     *
     * @return updated {@code lock_version}, or {@code null} when the version check failed
     */
    Long replaceDraftQuestions(UUID assessmentId, long expectedLockVersion, List<DraftQuestionCommand> items);

    record DraftQuestionCommand(
            UUID mcqId,
            BigDecimal marks,
            BigDecimal negativeMarks) {
    }
}
