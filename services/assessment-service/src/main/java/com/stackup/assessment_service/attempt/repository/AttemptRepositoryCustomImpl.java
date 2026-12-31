package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.dto.AdminAttemptFilterStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Repository
public class AttemptRepositoryCustomImpl implements AttemptRepositoryCustom {

    private static final String COMBINED_CTE = """
            WITH combined AS (
                SELECT a.id AS attempt_id,
                       a.assessment_id,
                       a.user_id,
                       a.candidate_email,
                       u.full_name AS candidate_name,
                       a.attempt_number,
                       a.status AS status,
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
                       a.max_score,
                       0 AS sort_group,
                       a.started_at AS sort_time
                FROM attempts a
                LEFT JOIN users u ON u.id = a.user_id
                WHERE a.assessment_id = :assessmentId

                UNION ALL

                SELECT NULL::uuid AS attempt_id,
                       i.assessment_id,
                       u.id AS user_id,
                       LOWER(i.email) AS candidate_email,
                       u.full_name AS candidate_name,
                       NULL::int AS attempt_number,
                       'NOT_STARTED' AS status,
                       NULL::timestamptz AS started_at,
                       NULL::timestamptz AS deadline_at,
                       NULL::timestamptz AS submitted_at,
                       NULL::timestamptz AS finalized_at,
                       NULL::timestamptz AS terminated_at,
                       NULL::uuid AS terminated_by,
                       NULL::text AS termination_reason,
                       NULL::timestamptz AS reset_at,
                       NULL::uuid AS reset_by,
                       NULL::numeric(10, 2) AS score,
                       NULL::numeric(10, 2) AS max_score,
                       1 AS sort_group,
                       i.invited_at AS sort_time
                FROM assessment_invitations i
                LEFT JOIN users u ON LOWER(u.email) = LOWER(i.email)
                WHERE i.assessment_id = :assessmentId
                  AND i.revoked_at IS NULL
                  AND NOT EXISTS (
                      SELECT 1
                      FROM attempts a2
                      WHERE a2.assessment_id = i.assessment_id
                        AND LOWER(a2.candidate_email) = LOWER(i.email)
                  )
            )
            """;

    private static final RowMapper<AdminAttemptSummaryRow> ROW_MAPPER = (rs, rowNum) ->
            new AdminAttemptSummaryRow(
                    rs.getObject("attempt_id", UUID.class),
                    rs.getObject("assessment_id", UUID.class),
                    rs.getObject("user_id", UUID.class),
                    rs.getString("candidate_email"),
                    rs.getString("candidate_name"),
                    rs.getObject("attempt_number", Integer.class),
                    AdminAttemptFilterStatus.valueOf(rs.getString("status")),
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
                    rs.getObject("max_score", BigDecimal.class));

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
            AdminAttemptFilterStatus status,
            String search,
            Pageable pageable) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("assessmentId", assessmentId);
        String where = buildWhereClause(status, search, params);

        String countSql = COMBINED_CTE + " SELECT COUNT(*) FROM combined c " + where;
        Long total = jdbcTemplate.queryForObject(countSql, params, Long.class);
        long totalElements = total != null ? total : 0L;
        if (totalElements == 0L) {
            return new PageImpl<>(List.of(), pageable, 0L);
        }

        params.addValue("limit", pageable.getPageSize());
        params.addValue("offset", pageable.getOffset());

        String dataSql = COMBINED_CTE + """
                SELECT c.*
                FROM combined c
                """ + where + """
                ORDER BY c.sort_group ASC, c.sort_time DESC, c.attempt_number DESC NULLS LAST, c.candidate_email ASC
                LIMIT :limit OFFSET :offset
                """;

        List<AdminAttemptSummaryRow> rows = jdbcTemplate.query(dataSql, params, ROW_MAPPER);
        return new PageImpl<>(rows, pageable, totalElements);
    }

    @Override
    public List<AdminAttemptSummaryRow> findAdminAttemptsForExport(
            UUID assessmentId,
            AdminAttemptFilterStatus status,
            String search) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("assessmentId", assessmentId);
        String where = buildWhereClause(status, search, params);

        String sql = COMBINED_CTE + """
                SELECT c.*
                FROM combined c
                """ + where + """
                ORDER BY c.sort_group ASC, c.sort_time DESC, c.attempt_number DESC NULLS LAST, c.candidate_email ASC
                """;
        return jdbcTemplate.query(sql, params, ROW_MAPPER);
    }

    @Override
    public AdminAttemptCounts findAdminAttemptCounts(UUID assessmentId) {
        String sql = COMBINED_CTE + """
                SELECT c.status, COUNT(*) AS cnt
                FROM combined c
                GROUP BY c.status
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("assessmentId", assessmentId);

        Map<AdminAttemptFilterStatus, Long> counts = new EnumMap<>(AdminAttemptFilterStatus.class);
        jdbcTemplate.query(sql, params, rs -> {
            AdminAttemptFilterStatus st = AdminAttemptFilterStatus.valueOf(rs.getString("status"));
            counts.put(st, rs.getLong("cnt"));
        });

        return new AdminAttemptCounts(
                counts.getOrDefault(AdminAttemptFilterStatus.NOT_STARTED, 0L),
                counts.getOrDefault(AdminAttemptFilterStatus.IN_PROGRESS, 0L),
                counts.getOrDefault(AdminAttemptFilterStatus.SUBMITTED, 0L),
                counts.getOrDefault(AdminAttemptFilterStatus.EXPIRED, 0L),
                counts.getOrDefault(AdminAttemptFilterStatus.STOPPED, 0L),
                counts.getOrDefault(AdminAttemptFilterStatus.TERMINATED, 0L),
                counts.getOrDefault(AdminAttemptFilterStatus.RESET, 0L));
    }

    private static String buildWhereClause(
            AdminAttemptFilterStatus status,
            String search,
            MapSqlParameterSource params) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
        if (status != null) {
            where.append(" AND c.status = :status ");
            params.addValue("status", status.name());
        }
        if (search != null && !search.isBlank()) {
            String escaped = search.trim()
                    .toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\")
                    .replace("%", "\\%")
                    .replace("_", "\\_");
            where.append(" AND (LOWER(c.candidate_email) LIKE :search ESCAPE '\\' OR LOWER(COALESCE(c.candidate_name, '')) LIKE :search ESCAPE '\\') ");
            params.addValue("search", "%" + escaped + "%");
        }
        return where.toString();
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }
}
