package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.model.QuestionType;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Repository
public class AttemptAnswerRepositoryCustomImpl implements AttemptAnswerRepositoryCustom {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public AttemptAnswerRepositoryCustomImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public UpsertAnswerOutcome upsertAnswerIfNewer(
            UUID attemptId,
            UUID questionSnapshotId,
            QuestionType questionType,
            String answerPayloadJson,
            long sessionEpoch,
            long clientSeq,
            Instant now) {
        String upsertSql = """
                INSERT INTO attempt_answers (
                    id, attempt_id, assessment_id, question_snapshot_id,
                    question_type, answer_payload, session_epoch, client_seq,
                    grading_status, marks_awarded, updated_at
                )
                SELECT
                    :id,
                    a.id,
                    a.assessment_id,
                    s.id,
                    :questionType,
                    CAST(:answerPayloadJson AS jsonb),
                    :sessionEpoch,
                    :clientSeq,
                    'PENDING',
                    NULL,
                    :now
                FROM attempts a
                JOIN assessment_question_snapshots s
                  ON s.id = :questionSnapshotId
                 AND s.assessment_id = a.assessment_id
                WHERE a.id = :attemptId
                ON CONFLICT (attempt_id, question_snapshot_id) DO UPDATE
                SET question_type = EXCLUDED.question_type,
                    answer_payload = EXCLUDED.answer_payload,
                    session_epoch = EXCLUDED.session_epoch,
                    client_seq = EXCLUDED.client_seq,
                    grading_status = 'PENDING',
                    marks_awarded = NULL,
                    updated_at = EXCLUDED.updated_at
                WHERE (attempt_answers.session_epoch, attempt_answers.client_seq)
                    < (EXCLUDED.session_epoch, EXCLUDED.client_seq)
                RETURNING attempt_answers.id
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", UUID.randomUUID())
                .addValue("attemptId", attemptId)
                .addValue("questionSnapshotId", questionSnapshotId)
                .addValue("questionType", questionType.name())
                .addValue("answerPayloadJson", answerPayloadJson)
                .addValue("sessionEpoch", sessionEpoch)
                .addValue("clientSeq", clientSeq)
                .addValue("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC));

        List<UUID> returnedIds = jdbcTemplate.query(
                upsertSql,
                params,
                (rs, rowNum) -> rs.getObject("id", UUID.class));
        if (!returnedIds.isEmpty()) {
            return UpsertAnswerOutcome.APPLIED;
        }

        String belongsSql = """
                SELECT EXISTS (
                    SELECT 1
                    FROM attempts a
                    JOIN assessment_question_snapshots s
                      ON s.id = :questionSnapshotId
                     AND s.assessment_id = a.assessment_id
                    WHERE a.id = :attemptId
                )
                """;
        Boolean belongs = jdbcTemplate.queryForObject(
                belongsSql,
                new MapSqlParameterSource()
                        .addValue("attemptId", attemptId)
                        .addValue("questionSnapshotId", questionSnapshotId),
                Boolean.class);
        return Boolean.TRUE.equals(belongs)
                ? UpsertAnswerOutcome.STALE_OR_DUPLICATE
                : UpsertAnswerOutcome.QUESTION_NOT_IN_ASSESSMENT;
    }

    @Override
    public boolean matchesExistingAnswer(
            UUID attemptId,
            UUID questionSnapshotId,
            long sessionEpoch,
            long clientSeq,
            String answerPayloadJson) {
        String sql = """
                SELECT EXISTS (
                    SELECT 1
                    FROM attempt_answers
                    WHERE attempt_id = :attemptId
                      AND question_snapshot_id = :questionSnapshotId
                      AND session_epoch = :sessionEpoch
                      AND client_seq = :clientSeq
                      AND answer_payload = CAST(:answerPayloadJson AS jsonb)
                )
                """;
        Boolean matches = jdbcTemplate.queryForObject(
                sql,
                new MapSqlParameterSource()
                        .addValue("attemptId", attemptId)
                        .addValue("questionSnapshotId", questionSnapshotId)
                        .addValue("sessionEpoch", sessionEpoch)
                        .addValue("clientSeq", clientSeq)
                        .addValue("answerPayloadJson", answerPayloadJson),
                Boolean.class);
        return Boolean.TRUE.equals(matches);
    }

    @Override
    public int batchUpdateGradingResults(List<AnswerGradingUpdate> updates, Instant now) {
        if (updates.isEmpty()) {
            return 0;
        }
        String sql = """
                UPDATE attempt_answers
                SET grading_status = :gradingStatus,
                    marks_awarded = :marksAwarded,
                    updated_at = :now
                WHERE id = :answerId
                """;
        OffsetDateTime utcNow = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        SqlParameterSource[] batchParams = updates.stream()
                .map(u -> new MapSqlParameterSource()
                        .addValue("answerId", u.answerId())
                        .addValue("gradingStatus", u.gradingStatus().name())
                        .addValue("marksAwarded", u.marksAwarded())
                        .addValue("now", utcNow))
                .toArray(SqlParameterSource[]::new);
        int[] counts = jdbcTemplate.batchUpdate(sql, batchParams);
        int total = 0;
        for (int c : counts) {
            total += c;
        }
        return total;
    }

    @Override
    public int countAnsweredByAttemptId(UUID attemptId) {
        String sql = """
                SELECT COUNT(*)
                FROM attempt_answers aa
                JOIN attempts a ON a.id = aa.attempt_id
                WHERE aa.attempt_id = :attemptId
                  AND aa.assessment_id = a.assessment_id
                  AND aa.question_type = 'MCQ'
                  AND jsonb_array_length(COALESCE(aa.answer_payload->'selectedOptionIds', '[]'::jsonb)) > 0
                """;
        Integer count = jdbcTemplate.queryForObject(
                sql,
                new MapSqlParameterSource("attemptId", attemptId),
                Integer.class);
        return count != null ? count : 0;
    }
}
