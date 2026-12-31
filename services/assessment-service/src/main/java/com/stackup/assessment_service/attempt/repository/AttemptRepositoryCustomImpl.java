package com.stackup.assessment_service.attempt.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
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
}
