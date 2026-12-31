package com.stackup.assessment_service.attempt.service;

import com.stackup.assessment_service.assessment.model.AssessmentOptionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.attempt.model.AnswerGradingStatus;
import com.stackup.assessment_service.attempt.model.AttemptAnswer;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class McqQuestionTypeHandlerAndScoringTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final McqQuestionTypeHandler handler = new McqQuestionTypeHandler(objectMapper);
    private final AttemptScoringService scoringService = new AttemptScoringService(List.of(handler));

    @Test
    void validatesOptionOwnershipDuplicatesSingleSelectionAndAllowsClearedEmptySelection() {
        UUID opt1 = UUID.randomUUID();
        UUID opt2 = UUID.randomUUID();
        AssessmentQuestionSnapshot single = snapshot(
                McqSelectionMode.SINGLE, "2.00", "0.50",
                List.of(option(opt1, true), option(opt2, false)));

        // Valid single selection
        String normalizedSingle = handler.validateAndNormalizeAnswer(
                single, objectMapper.readTree("{\"selectedOptionIds\":[\"" + opt1 + "\"]}"));
        assertThat(normalizedSingle).contains(opt1.toString());

        // Valid cleared selection
        String normalizedEmpty = handler.validateAndNormalizeAnswer(
                single, objectMapper.readTree("{\"selectedOptionIds\":[]}"));
        assertThat(normalizedEmpty).isEqualTo("{\"selectedOptionIds\":[]}");

        // Rejects option ID not belonging to question
        UUID foreignOpt = UUID.randomUUID();
        assertThatThrownBy(() -> handler.validateAndNormalizeAnswer(
                single, objectMapper.readTree("{\"selectedOptionIds\":[\"" + foreignOpt + "\"]}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not belong");

        // Rejects duplicate option IDs
        AssessmentQuestionSnapshot multi = snapshot(
                McqSelectionMode.MULTI, "4.00", "1.00",
                List.of(option(opt1, true), option(opt2, true)));
        assertThatThrownBy(() -> handler.validateAndNormalizeAnswer(
                multi, objectMapper.readTree("{\"selectedOptionIds\":[\"" + opt1 + "\",\"" + opt1 + "\"]}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate");

        // Rejects >1 selection for SINGLE
        assertThatThrownBy(() -> handler.validateAndNormalizeAnswer(
                single, objectMapper.readTree("{\"selectedOptionIds\":[\"" + opt1 + "\",\"" + opt2 + "\"]}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at most one");
    }

    @Test
    void scoresCorrectWrongPartialMultiUnansweredClearedNegativeMarksAndClampsTotalAtZero() {
        UUID s1OptA = UUID.randomUUID();
        UUID s1OptB = UUID.randomUUID();
        AssessmentQuestionSnapshot qSingle = snapshot(
                McqSelectionMode.SINGLE, "2.00", "0.50",
                List.of(option(s1OptA, true), option(s1OptB, false)));

        UUID mOptA = UUID.randomUUID();
        UUID mOptB = UUID.randomUUID();
        UUID mOptC = UUID.randomUUID();
        AssessmentQuestionSnapshot qMulti = snapshot(
                McqSelectionMode.MULTI, "4.00", "1.25",
                List.of(option(mOptA, true), option(mOptB, true), option(mOptC, false)));

        UUID q3OptA = UUID.randomUUID();
        AssessmentQuestionSnapshot qUnanswered = snapshot(
                McqSelectionMode.SINGLE, "3.00", "1.00",
                List.of(option(q3OptA, true)));

        UUID q4OptA = UUID.randomUUID();
        AssessmentQuestionSnapshot qCleared = snapshot(
                McqSelectionMode.SINGLE, "1.00", "0.25",
                List.of(option(q4OptA, true)));

        // Single correct: +2.00
        QuestionScoreResult singleCorrect = handler.score(
                qSingle, answer(qSingle.getId(), List.of(s1OptA)));
        assertThat(singleCorrect.gradingStatus()).isEqualTo(AnswerGradingStatus.GRADED);
        assertThat(singleCorrect.marksAwarded()).isEqualByComparingTo("2.00");

        // Single wrong: -0.50
        QuestionScoreResult singleWrong = handler.score(
                qSingle, answer(qSingle.getId(), List.of(s1OptB)));
        assertThat(singleWrong.marksAwarded()).isEqualByComparingTo("-0.50");

        // Multi all-or-nothing exact match: +4.00
        QuestionScoreResult multiExact = handler.score(
                qMulti, answer(qMulti.getId(), List.of(mOptB, mOptA)));
        assertThat(multiExact.marksAwarded()).isEqualByComparingTo("4.00");

        // Multi partial selection (missing mOptB): -1.25 (all-or-nothing)
        QuestionScoreResult multiPartial = handler.score(
                qMulti, answer(qMulti.getId(), List.of(mOptA)));
        assertThat(multiPartial.marksAwarded()).isEqualByComparingTo("-1.25");

        // Multi with extra wrong option: -1.25
        QuestionScoreResult multiExtraWrong = handler.score(
                qMulti, answer(qMulti.getId(), List.of(mOptA, mOptB, mOptC)));
        assertThat(multiExtraWrong.marksAwarded()).isEqualByComparingTo("-1.25");

        // Unanswered (null): 0.00
        QuestionScoreResult unansweredRes = handler.score(qUnanswered, null);
        assertThat(unansweredRes.marksAwarded()).isEqualByComparingTo("0.00");

        // Cleared (empty selection): 0.00
        QuestionScoreResult clearedRes = handler.score(
                qCleared, answer(qCleared.getId(), List.of()));
        assertThat(clearedRes.marksAwarded()).isEqualByComparingTo("0.00");

        // Full attempt scoring: positive (+2.00) + negative (-1.25) + unanswered (0) + cleared (0) = +0.75
        var positiveSummary = scoringService.scoreAttempt(
                List.of(qSingle, qMulti, qUnanswered, qCleared),
                List.of(
                        answer(qSingle.getId(), List.of(s1OptA)),
                        answer(qMulti.getId(), List.of(mOptA)),
                        answer(qCleared.getId(), List.of())));
        assertThat(positiveSummary.totalScore()).isEqualByComparingTo("0.75");
        assertThat(positiveSummary.maxScore()).isEqualByComparingTo("10.00");

        // Total below zero is clamped at 0.00: (-0.50) + (-1.25) = -1.75 -> clamped to 0.00
        var clampedSummary = scoringService.scoreAttempt(
                List.of(qSingle, qMulti),
                List.of(
                        answer(qSingle.getId(), List.of(s1OptB)),
                        answer(qMulti.getId(), List.of(mOptA))));
        assertThat(clampedSummary.totalScore()).isEqualByComparingTo("0.00");
        assertThat(clampedSummary.maxScore()).isEqualByComparingTo("6.00");
    }

    private AssessmentQuestionSnapshot snapshot(
            McqSelectionMode mode,
            String marks,
            String negativeMarks,
            List<AssessmentOptionSnapshot> options) {
        AssessmentQuestionSnapshot snap = new AssessmentQuestionSnapshot();
        snap.setId(UUID.randomUUID());
        snap.setAssessmentId(UUID.randomUUID());
        snap.setSourceMcqId(UUID.randomUUID());
        snap.setQuestionOrder(0);
        snap.setMarks(new BigDecimal(marks));
        snap.setNegativeMarks(new BigDecimal(negativeMarks));
        snap.setPromptMarkdown("Question?");
        snap.setDifficulty(McqDifficulty.MEDIUM);
        snap.setSelectionMode(mode);
        snap.replaceOptions(options);
        return snap;
    }

    private AssessmentOptionSnapshot option(UUID id, boolean correct) {
        AssessmentOptionSnapshot opt = new AssessmentOptionSnapshot();
        opt.setId(id);
        opt.setOptionOrder(0);
        opt.setLabelMarkdown("Choice");
        opt.setCorrect(correct);
        return opt;
    }

    private AttemptAnswer answer(UUID snapshotId, List<UUID> selected) {
        AttemptAnswer a = new AttemptAnswer();
        a.setId(UUID.randomUUID());
        a.setQuestionSnapshotId(snapshotId);
        a.setQuestionType(QuestionType.MCQ);
        a.setAnswerPayload(objectMapper.writeValueAsString(new McqAnswerPayload(selected)));
        a.setSessionEpoch(1L);
        a.setClientSeq(1L);
        return a;
    }
}
