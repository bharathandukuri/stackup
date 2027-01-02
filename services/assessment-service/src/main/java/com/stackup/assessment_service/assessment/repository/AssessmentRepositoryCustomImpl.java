package com.stackup.assessment_service.assessment.repository;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.ResultReleasePolicy;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Repository
public class AssessmentRepositoryCustomImpl implements AssessmentRepositoryCustom {

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "createdAt", "a.created_at",
            "updatedAt", "a.updated_at",
            "startsAt", "a.starts_at",
            "title", "LOWER(a.title)",
            "durationMinutes", "a.duration_minutes");

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public AssessmentRepositoryCustomImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Page<AssessmentSummaryRow> findSummaryPage(AssessmentFilter filter, Pageable pageable) {
        StringBuilder whereClause = new StringBuilder(" WHERE 1=1");
        MapSqlParameterSource params = new MapSqlParameterSource();

        if (filter.status() != null) {
            whereClause.append(" AND a.status = :status");
            params.addValue("status", filter.status().name());
        }

        if (filter.windowState() != null) {
            switch (filter.windowState()) {
                case UNSCHEDULED -> whereClause.append(" AND (a.starts_at IS NULL OR a.ends_at IS NULL)");
                case UPCOMING -> whereClause.append(" AND a.starts_at IS NOT NULL AND a.ends_at IS NOT NULL AND a.starts_at > NOW()");
                case LIVE -> whereClause.append(" AND a.starts_at IS NOT NULL AND a.ends_at IS NOT NULL AND a.starts_at <= NOW() AND a.ends_at > NOW()");
                case ENDED -> whereClause.append(" AND a.starts_at IS NOT NULL AND a.ends_at IS NOT NULL AND a.ends_at <= NOW()");
            }
        }

        if (filter.search() != null && !filter.search().isBlank()) {
            String escaped = escapeLikePattern(filter.search().trim().toLowerCase(Locale.ROOT));
            whereClause.append(" AND LOWER(a.title) LIKE :searchPattern ESCAPE '\\'");
            params.addValue("searchPattern", "%" + escaped + "%");
        }

        String countSql = "SELECT COUNT(*) FROM assessments a" + whereClause;
        Long totalObj = jdbcTemplate.queryForObject(countSql, params, Long.class);
        long totalElements = totalObj != null ? totalObj : 0L;
        if (totalElements == 0L) {
            return new PageImpl<>(List.of(), pageable, 0L);
        }

        Sort.Order primaryOrder = pageable.getSort().stream().findFirst().orElse(null);
        String sortColumn = primaryOrder != null
                ? SORT_COLUMNS.getOrDefault(primaryOrder.getProperty(), "a.created_at")
                : "a.created_at";
        String sortDir = primaryOrder != null && primaryOrder.isAscending() ? "ASC" : "DESC";

        params.addValue("limit", pageable.getPageSize());
        params.addValue("offset", pageable.getOffset());

        String dataSql = """
                SELECT
                    a.id,
                    a.title,
                    a.status,
                    a.duration_minutes,
                    a.starts_at,
                    a.ends_at,
                    a.published_at,
                    a.archived_at,
                    a.result_release_policy,
                    a.results_release_at,
                    a.results_released_at,
                    a.lock_version,
                    a.created_at,
                    a.updated_at,
                    CASE
                        WHEN a.status = 'DRAFT'
                            THEN (SELECT COUNT(*) FROM assessment_questions aq WHERE aq.assessment_id = a.id)
                        ELSE (SELECT COUNT(*) FROM assessment_question_snapshots aqs WHERE aqs.assessment_id = a.id)
                    END AS question_count,
                    CASE
                        WHEN a.status = 'DRAFT'
                            THEN (SELECT COALESCE(SUM(aq.marks), 0.00) FROM assessment_questions aq WHERE aq.assessment_id = a.id)
                        ELSE (SELECT COALESCE(SUM(aqs.marks), 0.00) FROM assessment_question_snapshots aqs WHERE aqs.assessment_id = a.id)
                    END AS total_marks
                FROM assessments a
                """ + whereClause + " ORDER BY " + sortColumn + " " + sortDir + ", a.id DESC LIMIT :limit OFFSET :offset";

        List<AssessmentSummaryRow> rows = jdbcTemplate.query(dataSql, params, (rs, rowNum) -> {
            OffsetDateTime startsAt = rs.getObject("starts_at", OffsetDateTime.class);
            OffsetDateTime endsAt = rs.getObject("ends_at", OffsetDateTime.class);
            OffsetDateTime publishedAt = rs.getObject("published_at", OffsetDateTime.class);
            OffsetDateTime archivedAt = rs.getObject("archived_at", OffsetDateTime.class);
            OffsetDateTime resultsReleaseAt = rs.getObject("results_release_at", OffsetDateTime.class);
            OffsetDateTime resultsReleasedAt = rs.getObject("results_released_at", OffsetDateTime.class);
            return new AssessmentSummaryRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("title"),
                    AssessmentStatus.valueOf(rs.getString("status")),
                    rs.getInt("duration_minutes"),
                    startsAt != null ? startsAt.toInstant() : null,
                    endsAt != null ? endsAt.toInstant() : null,
                    publishedAt != null ? publishedAt.toInstant() : null,
                    archivedAt != null ? archivedAt.toInstant() : null,
                    ResultReleasePolicy.valueOf(rs.getString("result_release_policy")),
                    resultsReleaseAt != null ? resultsReleaseAt.toInstant() : null,
                    resultsReleasedAt != null ? resultsReleasedAt.toInstant() : null,
                    rs.getInt("question_count"),
                    rs.getBigDecimal("total_marks"),
                    rs.getLong("lock_version"),
                    rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                    rs.getObject("updated_at", OffsetDateTime.class).toInstant());
        });

        return new PageImpl<>(rows, pageable, totalElements);
    }

    @Override
    public List<AssessmentDraftQuestionRow> findDraftQuestions(UUID assessmentId) {
        String questionsSql = """
                SELECT
                    aq.id AS question_id,
                    aq.mcq_id,
                    m.topic_id,
                    t.name AS topic_name,
                    aq.question_order,
                    aq.marks,
                    aq.negative_marks,
                    m.prompt_markdown,
                    m.explanation_markdown,
                    m.difficulty,
                    m.selection_mode,
                    m.status AS mcq_status
                FROM assessment_questions aq
                JOIN mcqs m ON m.id = aq.mcq_id
                JOIN topics t ON t.id = m.topic_id
                WHERE aq.assessment_id = :assessmentId
                ORDER BY aq.question_order ASC
                """;

        List<DraftQuestionHeader> headers = jdbcTemplate.query(
                questionsSql,
                new MapSqlParameterSource("assessmentId", assessmentId),
                (rs, rowNum) -> new DraftQuestionHeader(
                        rs.getObject("question_id", UUID.class),
                        rs.getObject("mcq_id", UUID.class),
                        rs.getObject("topic_id", UUID.class),
                        rs.getString("topic_name"),
                        rs.getInt("question_order"),
                        rs.getBigDecimal("marks"),
                        rs.getBigDecimal("negative_marks"),
                        rs.getString("prompt_markdown"),
                        rs.getString("explanation_markdown"),
                        McqDifficulty.valueOf(rs.getString("difficulty")),
                        McqSelectionMode.valueOf(rs.getString("selection_mode")),
                        McqStatus.valueOf(rs.getString("mcq_status"))));

        if (headers.isEmpty()) {
            return List.of();
        }

        List<UUID> mcqIds = headers.stream().map(DraftQuestionHeader::mcqId).toList();
        String optionsSql = """
                SELECT
                    id,
                    mcq_id,
                    option_order,
                    label_markdown,
                    is_correct
                FROM mcq_options
                WHERE mcq_id IN (:mcqIds)
                ORDER BY mcq_id ASC, option_order ASC
                """;

        Map<UUID, List<AssessmentDraftQuestionRow.DraftOptionRow>> optionsByMcqId = new LinkedHashMap<>();
        jdbcTemplate.query(
                optionsSql,
                new MapSqlParameterSource("mcqIds", mcqIds),
                rs -> {
                    UUID mcqId = rs.getObject("mcq_id", UUID.class);
                    optionsByMcqId
                            .computeIfAbsent(mcqId, ignored -> new ArrayList<>())
                            .add(new AssessmentDraftQuestionRow.DraftOptionRow(
                                    rs.getObject("id", UUID.class),
                                    rs.getInt("option_order"),
                                    rs.getString("label_markdown"),
                                    rs.getBoolean("is_correct")));
                });

        return headers.stream()
                .map(h -> new AssessmentDraftQuestionRow(
                        h.questionId(),
                        h.mcqId(),
                        h.topicId(),
                        h.topicName(),
                        h.questionOrder(),
                        h.marks(),
                        h.negativeMarks(),
                        h.promptMarkdown(),
                        h.explanationMarkdown(),
                        h.difficulty(),
                        h.selectionMode(),
                        h.mcqStatus(),
                        List.copyOf(optionsByMcqId.getOrDefault(h.mcqId(), List.of()))))
                .toList();
    }

    @Override
    public Long replaceDraftQuestions(
            UUID assessmentId,
            long expectedLockVersion,
            List<DraftQuestionCommand> items) {
        String bumpSql = """
                UPDATE assessments
                SET lock_version = lock_version + 1,
                    updated_at = NOW()
                WHERE id = :assessmentId
                  AND status = 'DRAFT'
                  AND lock_version = :expectedLockVersion
                RETURNING lock_version
                """;

        List<Long> newVersions = jdbcTemplate.query(
                bumpSql,
                new MapSqlParameterSource()
                        .addValue("assessmentId", assessmentId)
                        .addValue("expectedLockVersion", expectedLockVersion),
                (rs, rowNum) -> rs.getLong("lock_version"));

        if (newVersions.isEmpty()) {
            return null;
        }

        // Delete existing child rows before inserting new order indices so uq_assessment_questions_order
        // never fails when swapping or reordering items.
        jdbcTemplate.update(
                "DELETE FROM assessment_questions WHERE assessment_id = :assessmentId",
                new MapSqlParameterSource("assessmentId", assessmentId));

        if (items != null && !items.isEmpty()) {
            String insertSql = """
                    INSERT INTO assessment_questions (
                        id,
                        assessment_id,
                        mcq_id,
                        question_order,
                        marks,
                        negative_marks
                    )
                    VALUES (
                        :id,
                        :assessmentId,
                        :mcqId,
                        :questionOrder,
                        :marks,
                        :negativeMarks
                    )
                    """;

            MapSqlParameterSource[] batch = new MapSqlParameterSource[items.size()];
            for (int i = 0; i < items.size(); i++) {
                DraftQuestionCommand item = items.get(i);
                batch[i] = new MapSqlParameterSource()
                        .addValue("id", UUID.randomUUID())
                        .addValue("assessmentId", assessmentId)
                        .addValue("mcqId", item.mcqId())
                        .addValue("questionOrder", i)
                        .addValue("marks", item.marks() != null ? item.marks() : BigDecimal.ONE)
                        .addValue("negativeMarks", item.negativeMarks() != null ? item.negativeMarks() : BigDecimal.ZERO);
            }
            jdbcTemplate.batchUpdate(insertSql, batch);
        }

        return newVersions.getFirst();
    }

    private static String escapeLikePattern(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    private record DraftQuestionHeader(
            UUID questionId,
            UUID mcqId,
            UUID topicId,
            String topicName,
            int questionOrder,
            BigDecimal marks,
            BigDecimal negativeMarks,
            String promptMarkdown,
            String explanationMarkdown,
            McqDifficulty difficulty,
            McqSelectionMode selectionMode,
            McqStatus mcqStatus) {
    }
}
