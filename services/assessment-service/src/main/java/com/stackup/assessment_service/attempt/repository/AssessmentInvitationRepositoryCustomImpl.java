package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.model.ResultReleasePolicy;
import com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AssessmentInvitationRepositoryCustomImpl implements AssessmentInvitationRepositoryCustom {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public AssessmentInvitationRepositoryCustomImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Page<AssessmentInvitationRow> findInvitationPage(
            UUID assessmentId,
            InvitationFilter filter,
            Pageable pageable) {
        StringBuilder whereClause = new StringBuilder(" WHERE i.assessment_id = :assessmentId");
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("assessmentId", assessmentId);

        if (filter.status() == InvitationActiveFilter.ACTIVE) {
            whereClause.append(" AND i.revoked_at IS NULL");
        } else if (filter.status() == InvitationActiveFilter.REVOKED) {
            whereClause.append(" AND i.revoked_at IS NOT NULL");
        }

        if (filter.deliveryStatus() != null) {
            whereClause.append(" AND i.delivery_status = :deliveryStatus");
            params.addValue("deliveryStatus", filter.deliveryStatus().name());
        }

        if (filter.search() != null && !filter.search().isBlank()) {
            String escaped = escapeLikePattern(filter.search().trim().toLowerCase(Locale.ROOT));
            whereClause.append(
                    " AND (LOWER(i.email) LIKE :searchPattern ESCAPE '\\'"
                            + " OR LOWER(COALESCE(u.full_name, '')) LIKE :searchPattern ESCAPE '\\')");
            params.addValue("searchPattern", "%" + escaped + "%");
        }

        String fromSql = """
                FROM assessment_invitations i
                LEFT JOIN users u ON LOWER(u.email) = LOWER(i.email)
                """;

        Long totalObj = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) " + fromSql + whereClause,
                params,
                Long.class);
        long totalElements = totalObj != null ? totalObj : 0L;
        if (totalElements == 0L) {
            return new PageImpl<>(List.of(), pageable, 0L);
        }

        params.addValue("limit", pageable.getPageSize());
        params.addValue("offset", pageable.getOffset());

        String dataSql = """
                SELECT
                    i.id,
                    i.assessment_id,
                    i.email,
                    u.id AS user_id,
                    u.full_name AS user_full_name,
                    u.email_verified AS user_email_verified,
                    i.delivery_status,
                    i.last_delivery_error,
                    i.invited_at,
                    i.last_sent_at,
                    i.revoked_at
                """ + fromSql + whereClause
                + " ORDER BY i.invited_at DESC, LOWER(i.email) ASC, i.id DESC LIMIT :limit OFFSET :offset";

        List<AssessmentInvitationRow> rows = jdbcTemplate.query(dataSql, params, (rs, rowNum) -> {
            OffsetDateTime invitedAt = rs.getObject("invited_at", OffsetDateTime.class);
            OffsetDateTime lastSentAt = rs.getObject("last_sent_at", OffsetDateTime.class);
            OffsetDateTime revokedAt = rs.getObject("revoked_at", OffsetDateTime.class);
            Boolean emailVerified = rs.getObject("user_email_verified", Boolean.class);
            return new AssessmentInvitationRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("assessment_id", UUID.class),
                    rs.getString("email"),
                    rs.getObject("user_id", UUID.class),
                    rs.getString("user_full_name"),
                    emailVerified,
                    InvitationDeliveryStatus.valueOf(rs.getString("delivery_status")),
                    rs.getString("last_delivery_error"),
                    invitedAt.toInstant(),
                    lastSentAt != null ? lastSentAt.toInstant() : null,
                    revokedAt != null ? revokedAt.toInstant() : null);
        });

        return new PageImpl<>(rows, pageable, totalElements);
    }

    @Override
    public InvitationSummaryCounts countSummaryByAssessmentId(UUID assessmentId) {
        String sql = """
                SELECT
                    COALESCE(SUM(CASE WHEN revoked_at IS NULL THEN 1 ELSE 0 END), 0) AS active_count,
                    COALESCE(SUM(CASE WHEN revoked_at IS NOT NULL THEN 1 ELSE 0 END), 0) AS revoked_count,
                    COALESCE(SUM(CASE WHEN revoked_at IS NULL AND delivery_status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pending_count,
                    COALESCE(SUM(CASE WHEN revoked_at IS NULL AND delivery_status = 'SENT' THEN 1 ELSE 0 END), 0) AS sent_count,
                    COALESCE(SUM(CASE WHEN revoked_at IS NULL AND delivery_status = 'FAILED' THEN 1 ELSE 0 END), 0) AS failed_count,
                    COALESCE(SUM(CASE WHEN revoked_at IS NULL AND delivery_status = 'NOT_SENT' THEN 1 ELSE 0 END), 0) AS not_sent_count
                FROM assessment_invitations
                WHERE assessment_id = :assessmentId
                """;
        MapSqlParameterSource params = new MapSqlParameterSource("assessmentId", assessmentId);
        return jdbcTemplate.queryForObject(sql, params, (rs, rowNum) -> new InvitationSummaryCounts(
                rs.getLong("active_count"),
                rs.getLong("revoked_count"),
                rs.getLong("pending_count"),
                rs.getLong("sent_count"),
                rs.getLong("failed_count"),
                rs.getLong("not_sent_count")));
    }

    @Override
    public Page<CandidateInvitationRow> findCandidateInvitationsPage(
            String normalizedEmail,
            Pageable pageable) {
        String cleanEmail = normalizedEmail.trim().toLowerCase(Locale.ROOT);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("email", cleanEmail);

        String baseFrom = """
                FROM assessment_invitations i
                JOIN assessments a ON a.id = i.assessment_id
                WHERE LOWER(i.email) = :email
                  AND i.revoked_at IS NULL
                  AND a.status = 'PUBLISHED'
                """;

        Long totalObj = jdbcTemplate.queryForObject("SELECT COUNT(*) " + baseFrom, params, Long.class);
        long totalElements = totalObj != null ? totalObj : 0L;
        if (totalElements == 0L) {
            return new PageImpl<>(List.of(), pageable, 0L);
        }

        params.addValue("limit", pageable.getPageSize());
        params.addValue("offset", pageable.getOffset());

        String dataSql = """
                SELECT
                    a.id AS assessment_id,
                    a.title,
                    a.description,
                    a.duration_minutes,
                    a.starts_at,
                    a.ends_at,
                    i.invited_at,
                    a.result_release_policy,
                    a.results_release_at,
                    a.results_released_at,
                    a.stopped_at
                """ + baseFrom + """
                ORDER BY
                    CASE
                        WHEN a.starts_at IS NOT NULL AND a.ends_at IS NOT NULL AND a.starts_at <= NOW() AND a.ends_at > NOW() THEN 0
                        WHEN a.starts_at IS NOT NULL AND a.starts_at > NOW() THEN 1
                        ELSE 2
                    END ASC,
                    a.starts_at ASC NULLS LAST,
                    i.invited_at DESC
                LIMIT :limit OFFSET :offset
                """;

        List<CandidateInvitationRow> rows = jdbcTemplate.query(dataSql, params, (rs, rowNum) -> {
            OffsetDateTime startsAt = rs.getObject("starts_at", OffsetDateTime.class);
            OffsetDateTime endsAt = rs.getObject("ends_at", OffsetDateTime.class);
            OffsetDateTime invitedAt = rs.getObject("invited_at", OffsetDateTime.class);
            OffsetDateTime resultsReleaseAt = rs.getObject("results_release_at", OffsetDateTime.class);
            OffsetDateTime resultsReleasedAt = rs.getObject("results_released_at", OffsetDateTime.class);
            OffsetDateTime stoppedAt = rs.getObject("stopped_at", OffsetDateTime.class);
            return new CandidateInvitationRow(
                    rs.getObject("assessment_id", UUID.class),
                    rs.getString("title"),
                    rs.getString("description"),
                    rs.getInt("duration_minutes"),
                    startsAt != null ? startsAt.toInstant() : null,
                    endsAt != null ? endsAt.toInstant() : null,
                    invitedAt.toInstant(),
                    ResultReleasePolicy.valueOf(rs.getString("result_release_policy")),
                    resultsReleaseAt != null ? resultsReleaseAt.toInstant() : null,
                    resultsReleasedAt != null ? resultsReleasedAt.toInstant() : null,
                    stoppedAt != null ? stoppedAt.toInstant() : null);
        });

        return new PageImpl<>(rows, pageable, totalElements);
    }

    @Override
    public Optional<CandidatePreflightRow> findCandidatePreflight(UUID assessmentId, String normalizedEmail) {
        String cleanEmail = normalizedEmail.trim().toLowerCase(Locale.ROOT);
        String sql = """
                SELECT
                    a.id AS assessment_id,
                    a.title,
                    a.description,
                    a.instructions_markdown,
                    a.status,
                    a.duration_minutes,
                    a.starts_at,
                    a.ends_at,
                    (SELECT COUNT(*) FROM assessment_question_snapshots aqs WHERE aqs.assessment_id = a.id) AS question_count,
                    (SELECT COALESCE(SUM(aqs.marks), 0.00) FROM assessment_question_snapshots aqs WHERE aqs.assessment_id = a.id) AS total_marks
                FROM assessment_invitations i
                JOIN assessments a ON a.id = i.assessment_id
                WHERE i.assessment_id = :assessmentId
                  AND LOWER(i.email) = :email
                  AND i.revoked_at IS NULL
                  AND a.status = 'PUBLISHED'
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("assessmentId", assessmentId)
                .addValue("email", cleanEmail);

        List<CandidatePreflightRow> rows = jdbcTemplate.query(sql, params, (rs, rowNum) -> {
            OffsetDateTime startsAt = rs.getObject("starts_at", OffsetDateTime.class);
            OffsetDateTime endsAt = rs.getObject("ends_at", OffsetDateTime.class);
            return new CandidatePreflightRow(
                    rs.getObject("assessment_id", UUID.class),
                    rs.getString("title"),
                    rs.getString("description"),
                    rs.getString("instructions_markdown"),
                    AssessmentStatus.valueOf(rs.getString("status")),
                    rs.getInt("duration_minutes"),
                    startsAt != null ? startsAt.toInstant() : null,
                    endsAt != null ? endsAt.toInstant() : null,
                    rs.getInt("question_count"),
                    rs.getBigDecimal("total_marks"));
        });
        return rows.stream().findFirst();
    }

    @Override
    public int markPendingInvitationsNotSentOnUnpublish(UUID assessmentId, String reason, Instant now) {
        String sql = """
                UPDATE assessment_invitations
                SET delivery_status = 'NOT_SENT',
                    last_delivery_error = :reason,
                    updated_at = :now
                WHERE assessment_id = :assessmentId
                  AND revoked_at IS NULL
                  AND delivery_status = 'PENDING'
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("assessmentId", assessmentId)
                .addValue("reason", reason)
                .addValue("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
        return jdbcTemplate.update(sql, params);
    }

    @Override
    public List<UnsentInvitationTarget> findUnsentActiveInvitationsWithoutActiveOutbox(UUID assessmentId) {
        String sql = """
                SELECT i.id, i.email
                FROM assessment_invitations i
                WHERE i.assessment_id = :assessmentId
                  AND i.revoked_at IS NULL
                  AND i.delivery_status IN ('NOT_SENT', 'FAILED')
                  AND NOT EXISTS (
                      SELECT 1
                      FROM invitation_email_outbox o
                      WHERE o.invitation_id = i.id
                        AND o.status IN ('PENDING', 'PROCESSING')
                  )
                ORDER BY i.invited_at ASC, i.id ASC
                """;
        return jdbcTemplate.query(
                sql,
                new MapSqlParameterSource("assessmentId", assessmentId),
                (rs, rowNum) -> new UnsentInvitationTarget(
                        rs.getObject("id", UUID.class),
                        rs.getString("email")));
    }

    @Override
    public int markInvitationsPendingForResend(UUID assessmentId, List<UUID> invitationIds, Instant now) {
        if (invitationIds.isEmpty()) {
            return 0;
        }
        String sql = """
                UPDATE assessment_invitations
                SET delivery_status = 'PENDING',
                    last_delivery_error = NULL,
                    updated_at = :now
                WHERE assessment_id = :assessmentId
                  AND id IN (:invitationIds)
                  AND revoked_at IS NULL
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("assessmentId", assessmentId)
                .addValue("invitationIds", invitationIds)
                .addValue("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
        return jdbcTemplate.update(sql, params);
    }

    private static String escapeLikePattern(String raw) {
        return raw
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
