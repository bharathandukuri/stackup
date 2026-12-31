package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class InvitationEmailOutboxRepositoryCustomImpl implements InvitationEmailOutboxRepositoryCustom {

    private static final String NO_NEWER_ACTIVE_OUTBOX_GUARD = """
            AND NOT EXISTS (
                SELECT 1
                FROM invitation_email_outbox newer
                WHERE newer.invitation_id = :invitationId
                  AND newer.id <> :outboxId
                  AND newer.status IN ('PENDING', 'PROCESSING')
                  AND newer.created_at > (SELECT cur.created_at FROM invitation_email_outbox cur WHERE cur.id = :outboxId)
            )
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public InvitationEmailOutboxRepositoryCustomImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<ClaimedOutboxItem> claimNextBatch(
            String workerId,
            int batchSize,
            Instant now,
            Instant leaseUntil) {
        String sql = """
                WITH candidates AS (
                    SELECT id
                    FROM invitation_email_outbox
                    WHERE (status = 'PENDING' AND next_attempt_at <= :now)
                       OR (status = 'PROCESSING' AND lease_until <= :now)
                    ORDER BY created_at ASC, id ASC
                    FOR UPDATE SKIP LOCKED
                    LIMIT :batchSize
                )
                UPDATE invitation_email_outbox o
                SET status = 'PROCESSING',
                    locked_by = :workerId,
                    locked_at = :now,
                    lease_until = :leaseUntil,
                    updated_at = :now
                FROM candidates c
                WHERE o.id = c.id
                RETURNING
                    o.id,
                    o.invitation_id,
                    o.assessment_id,
                    o.recipient_email,
                    o.assessment_published_at,
                    o.attempt_count,
                    o.max_attempts
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("workerId", workerId)
                .addValue("batchSize", batchSize)
                .addValue("now", toUtcOffset(now))
                .addValue("leaseUntil", toUtcOffset(leaseUntil));

        return jdbcTemplate.query(sql, params, (rs, rowNum) -> {
            OffsetDateTime publishedAt = rs.getObject("assessment_published_at", OffsetDateTime.class);
            return new ClaimedOutboxItem(
                    rs.getObject("id", UUID.class),
                    rs.getObject("invitation_id", UUID.class),
                    rs.getObject("assessment_id", UUID.class),
                    rs.getString("recipient_email"),
                    publishedAt != null ? publishedAt.toInstant() : null,
                    rs.getInt("attempt_count"),
                    rs.getInt("max_attempts"));
        });
    }

    @Override
    public Optional<OutboxSendContext> findSendContext(UUID outboxId) {
        String sql = """
                SELECT
                    o.id AS outbox_id,
                    o.invitation_id,
                    o.assessment_id,
                    o.recipient_email,
                    o.assessment_published_at AS expected_published_at,
                    i.revoked_at AS invitation_revoked_at,
                    a.status AS assessment_status,
                    a.title AS assessment_title,
                    a.duration_minutes,
                    a.starts_at,
                    a.ends_at,
                    a.published_at AS actual_published_at
                FROM invitation_email_outbox o
                LEFT JOIN assessment_invitations i ON i.id = o.invitation_id
                LEFT JOIN assessments a ON a.id = o.assessment_id
                WHERE o.id = :outboxId
                """;
        List<OutboxSendContext> rows = jdbcTemplate.query(
                sql,
                new MapSqlParameterSource("outboxId", outboxId),
                (rs, rowNum) -> {
                    OffsetDateTime expectedPublishedAt = rs.getObject("expected_published_at", OffsetDateTime.class);
                    OffsetDateTime revokedAt = rs.getObject("invitation_revoked_at", OffsetDateTime.class);
                    String statusRaw = rs.getString("assessment_status");
                    OffsetDateTime startsAt = rs.getObject("starts_at", OffsetDateTime.class);
                    OffsetDateTime endsAt = rs.getObject("ends_at", OffsetDateTime.class);
                    OffsetDateTime actualPublishedAt = rs.getObject("actual_published_at", OffsetDateTime.class);
                    return new OutboxSendContext(
                            rs.getObject("outbox_id", UUID.class),
                            rs.getObject("invitation_id", UUID.class),
                            rs.getObject("assessment_id", UUID.class),
                            rs.getString("recipient_email"),
                            expectedPublishedAt != null ? expectedPublishedAt.toInstant() : null,
                            revokedAt != null ? revokedAt.toInstant() : null,
                            statusRaw != null ? AssessmentStatus.valueOf(statusRaw) : null,
                            rs.getString("assessment_title"),
                            rs.getInt("duration_minutes"),
                            startsAt != null ? startsAt.toInstant() : null,
                            endsAt != null ? endsAt.toInstant() : null,
                            actualPublishedAt != null ? actualPublishedAt.toInstant() : null);
                });
        return rows.stream().findFirst();
    }

    @Override
    public boolean markSentAndUpdateInvitation(
            UUID outboxId,
            String workerId,
            UUID invitationId,
            Instant sentAt) {
        OffsetDateTime utcSentAt = toUtcOffset(sentAt);
        String outboxSql = """
                UPDATE invitation_email_outbox
                SET status = 'SENT',
                    attempt_count = attempt_count + 1,
                    sent_at = :sentAt,
                    locked_by = NULL,
                    locked_at = NULL,
                    lease_until = NULL,
                    last_error = NULL,
                    updated_at = :sentAt
                WHERE id = :outboxId
                  AND status = 'PROCESSING'
                  AND locked_by = :workerId
                """;
        int updated = jdbcTemplate.update(
                outboxSql,
                new MapSqlParameterSource()
                        .addValue("outboxId", outboxId)
                        .addValue("workerId", workerId)
                        .addValue("sentAt", utcSentAt));
        if (updated == 0) {
            return false;
        }

        String invitationSql = """
                UPDATE assessment_invitations
                SET delivery_status = 'SENT',
                    last_sent_at = :sentAt,
                    last_delivery_error = NULL,
                    updated_at = :sentAt
                WHERE id = :invitationId
                """;
        jdbcTemplate.update(
                invitationSql,
                new MapSqlParameterSource()
                        .addValue("invitationId", invitationId)
                        .addValue("sentAt", utcSentAt));
        return true;
    }

    @Override
    public boolean markRetryAndUpdateInvitation(
            UUID outboxId,
            String workerId,
            UUID invitationId,
            int attemptCount,
            Instant nextAttemptAt,
            String error,
            Instant now) {
        OffsetDateTime utcNow = toUtcOffset(now);
        String outboxSql = """
                UPDATE invitation_email_outbox
                SET status = 'PENDING',
                    attempt_count = :attemptCount,
                    next_attempt_at = :nextAttemptAt,
                    locked_by = NULL,
                    locked_at = NULL,
                    lease_until = NULL,
                    last_error = :error,
                    updated_at = :now
                WHERE id = :outboxId
                  AND status = 'PROCESSING'
                  AND locked_by = :workerId
                """;
        int updated = jdbcTemplate.update(
                outboxSql,
                new MapSqlParameterSource()
                        .addValue("outboxId", outboxId)
                        .addValue("workerId", workerId)
                        .addValue("attemptCount", attemptCount)
                        .addValue("nextAttemptAt", toUtcOffset(nextAttemptAt))
                        .addValue("error", error)
                        .addValue("now", utcNow));
        if (updated == 0) {
            return false;
        }

        String invitationSql = """
                UPDATE assessment_invitations
                SET last_delivery_error = :error,
                    updated_at = :now
                WHERE id = :invitationId
                  AND delivery_status = 'PENDING'
                """ + NO_NEWER_ACTIVE_OUTBOX_GUARD;
        jdbcTemplate.update(
                invitationSql,
                new MapSqlParameterSource()
                        .addValue("invitationId", invitationId)
                        .addValue("outboxId", outboxId)
                        .addValue("error", error)
                        .addValue("now", utcNow));
        return true;
    }

    @Override
    public boolean markFailedAndUpdateInvitation(
            UUID outboxId,
            String workerId,
            UUID invitationId,
            int attemptCount,
            String error,
            Instant now) {
        OffsetDateTime utcNow = toUtcOffset(now);
        String outboxSql = """
                UPDATE invitation_email_outbox
                SET status = 'FAILED',
                    attempt_count = :attemptCount,
                    locked_by = NULL,
                    locked_at = NULL,
                    lease_until = NULL,
                    last_error = :error,
                    updated_at = :now
                WHERE id = :outboxId
                  AND status = 'PROCESSING'
                  AND locked_by = :workerId
                """;
        int updated = jdbcTemplate.update(
                outboxSql,
                new MapSqlParameterSource()
                        .addValue("outboxId", outboxId)
                        .addValue("workerId", workerId)
                        .addValue("attemptCount", attemptCount)
                        .addValue("error", error)
                        .addValue("now", utcNow));
        if (updated == 0) {
            return false;
        }

        String invitationSql = """
                UPDATE assessment_invitations
                SET delivery_status = 'FAILED',
                    last_delivery_error = :error,
                    updated_at = :now
                WHERE id = :invitationId
                """ + NO_NEWER_ACTIVE_OUTBOX_GUARD;
        jdbcTemplate.update(
                invitationSql,
                new MapSqlParameterSource()
                        .addValue("invitationId", invitationId)
                        .addValue("outboxId", outboxId)
                        .addValue("error", error)
                        .addValue("now", utcNow));
        return true;
    }

    @Override
    public boolean markSkippedAndUpdateInvitationIfPending(
            UUID outboxId,
            String workerId,
            UUID invitationId,
            InvitationDeliveryStatus targetDeliveryStatus,
            String reason,
            Instant now) {
        OffsetDateTime utcNow = toUtcOffset(now);
        String outboxSql = """
                UPDATE invitation_email_outbox
                SET status = 'SKIPPED',
                    locked_by = NULL,
                    locked_at = NULL,
                    lease_until = NULL,
                    last_error = :reason,
                    updated_at = :now
                WHERE id = :outboxId
                  AND status = 'PROCESSING'
                  AND locked_by = :workerId
                """;
        int updated = jdbcTemplate.update(
                outboxSql,
                new MapSqlParameterSource()
                        .addValue("outboxId", outboxId)
                        .addValue("workerId", workerId)
                        .addValue("reason", reason)
                        .addValue("now", utcNow));
        if (updated == 0) {
            return false;
        }

        String invitationSql = """
                UPDATE assessment_invitations
                SET delivery_status = :targetDeliveryStatus,
                    last_delivery_error = :reason,
                    updated_at = :now
                WHERE id = :invitationId
                  AND delivery_status = 'PENDING'
                """ + NO_NEWER_ACTIVE_OUTBOX_GUARD;
        jdbcTemplate.update(
                invitationSql,
                new MapSqlParameterSource()
                        .addValue("invitationId", invitationId)
                        .addValue("outboxId", outboxId)
                        .addValue("targetDeliveryStatus", targetDeliveryStatus.name())
                        .addValue("reason", reason)
                        .addValue("now", utcNow));
        return true;
    }

    @Override
    public int renewLeases(
            Collection<UUID> outboxIds,
            String workerId,
            Instant now,
            Instant leaseUntil) {
        if (outboxIds.isEmpty()) {
            return 0;
        }
        String sql = """
                UPDATE invitation_email_outbox
                SET lease_until = :leaseUntil,
                    updated_at = :now
                WHERE id IN (:outboxIds)
                  AND status = 'PROCESSING'
                  AND locked_by = :workerId
                  AND lease_until > :now
                """;
        return jdbcTemplate.update(
                sql,
                new MapSqlParameterSource()
                        .addValue("outboxIds", outboxIds)
                        .addValue("workerId", workerId)
                        .addValue("now", toUtcOffset(now))
                        .addValue("leaseUntil", toUtcOffset(leaseUntil)));
    }

    @Override
    public boolean renewSingleLease(
            UUID outboxId,
            String workerId,
            Instant now,
            Instant leaseUntil) {
        String sql = """
                UPDATE invitation_email_outbox
                SET lease_until = :leaseUntil,
                    updated_at = :now
                WHERE id = :outboxId
                  AND status = 'PROCESSING'
                  AND locked_by = :workerId
                  AND lease_until > :now
                """;
        int updated = jdbcTemplate.update(
                sql,
                new MapSqlParameterSource()
                        .addValue("outboxId", outboxId)
                        .addValue("workerId", workerId)
                        .addValue("now", toUtcOffset(now))
                        .addValue("leaseUntil", toUtcOffset(leaseUntil)));
        return updated == 1;
    }

    @Override
    public int skipPendingByAssessmentId(UUID assessmentId, String reason, Instant now) {
        String sql = """
                UPDATE invitation_email_outbox
                SET status = 'SKIPPED',
                    last_error = :reason,
                    updated_at = :now
                WHERE assessment_id = :assessmentId
                  AND status = 'PENDING'
                """;
        return jdbcTemplate.update(
                sql,
                new MapSqlParameterSource()
                        .addValue("assessmentId", assessmentId)
                        .addValue("reason", reason)
                        .addValue("now", toUtcOffset(now)));
    }

    @Override
    public int skipPendingByInvitationId(UUID invitationId, String reason, Instant now) {
        String sql = """
                UPDATE invitation_email_outbox
                SET status = 'SKIPPED',
                    last_error = :reason,
                    updated_at = :now
                WHERE invitation_id = :invitationId
                  AND status = 'PENDING'
                """;
        return jdbcTemplate.update(
                sql,
                new MapSqlParameterSource()
                        .addValue("invitationId", invitationId)
                        .addValue("reason", reason)
                        .addValue("now", toUtcOffset(now)));
    }

    private static OffsetDateTime toUtcOffset(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
