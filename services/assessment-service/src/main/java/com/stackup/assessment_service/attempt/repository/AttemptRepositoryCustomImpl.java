package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.model.AttemptStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Repository
public class AttemptRepositoryCustomImpl implements AttemptRepositoryCustom {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public AttemptRepositoryCustomImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<UUID> findExpiredInProgressIds(Instant graceCutoff, int limit) {
        String sql = """
                SELECT a.id
                FROM attempts a
                JOIN assessments s ON s.id = a.assessment_id
                LEFT JOIN assessment_stop_markers m ON m.assessment_id = a.assessment_id
                WHERE a.status = 'IN_PROGRESS'
                  AND a.deadline_at <= :graceCutoff
                  AND s.stopped_at IS NULL
                  AND m.assessment_id IS NULL
                ORDER BY a.deadline_at ASC, a.id ASC
                LIMIT :limit
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("graceCutoff", OffsetDateTime.ofInstant(graceCutoff, ZoneOffset.UTC))
                .addValue("limit", Math.max(1, limit));
        return jdbcTemplate.query(sql, params, (rs, rowNum) -> rs.getObject("id", UUID.class));
    }

    @Override
    public Page<AdminAttemptSummaryRow> findAdminAttemptsPage(
            UUID assessmentId,
            AttemptStatus status,
            String search,
            Pageable pageable) {
        StringBuilder where = new StringBuilder(" WHERE a.assessment_id = :assessmentId ");
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("assessmentId", assessmentId);

        if (status != null) {
            where.append(" AND a.status = :status ");
            params.addValue("status", status.name());
        }

        if (search != null && !search.isBlank()) {
            String escaped = search.trim()
                    .toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\")
                    .replace("%", "\\%")
                    .replace("_", "\\_");
            where.append(" AND LOWER(a.candidate_email) LIKE :search ESCAPE '\\' ");
            params.addValue("search", "%" + escaped + "%");
        }

        String countSql = "SELECT COUNT(*) FROM attempts a " + where;
        Long total = jdbcTemplate.queryForObject(countSql, params, Long.class);
        long totalElements = total != null ? total : 0L;
        if (totalElements == 0L) {
            return new PageImpl<>(List.of(), pageable, 0L);
        }

        params.addValue("limit", pageable.getPageSize());
        params.addValue("offset", pageable.getOffset());

        String dataSql = """
                SELECT a.id,
                       a.assessment_id,
                       a.user_id,
                       a.candidate_email,
                       a.attempt_number,
                       a.status,
                       a.started_at,
                       a.deadline_at,
                       a.submitted_at,
                       a.finalized_at,
                       a.terminated_at,
                       a.terminated_by,
                       a.termination_reason,
                       a.reset_at,
                       a.reset_by,
                       a.score,
                       a.max_score
                FROM attempts a
                """ + where + """
                ORDER BY a.started_at DESC, a.attempt_number DESC, a.id DESC
                LIMIT :limit OFFSET :offset
                """;

        List<AdminAttemptSummaryRow> rows = jdbcTemplate.query(dataSql, params, (rs, rowNum) ->
                new AdminAttemptSummaryRow(
                        rs.getObject("id", UUID.class),
                        rs.getObject("assessment_id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getString("candidate_email"),
                        rs.getInt("attempt_number"),
                        AttemptStatus.valueOf(rs.getString("status")),
                        toInstant(rs.getTimestamp("started_at")),
                        toInstant(rs.getTimestamp("deadline_at")),
                        toInstant(rs.getTimestamp("submitted_at")),
                        toInstant(rs.getTimestamp("finalized_at")),
                        toInstant(rs.getTimestamp("terminated_at")),
                        rs.getObject("terminated_by", UUID.class),
                        rs.getString("termination_reason"),
                        toInstant(rs.getTimestamp("reset_at")),
                        rs.getObject("reset_by", UUID.class),
                        rs.getObject("score", BigDecimal.class),
                        rs.getObject("max_score", BigDecimal.class)));

        return new PageImpl<>(rows, pageable, totalElements);
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }
}
