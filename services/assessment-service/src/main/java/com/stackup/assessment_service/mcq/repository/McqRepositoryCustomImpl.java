package com.stackup.assessment_service.mcq.repository;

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

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Repository
public class McqRepositoryCustomImpl implements McqRepositoryCustom {

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "createdAt", "m.created_at",
            "updatedAt", "m.updated_at",
            "difficulty", "m.difficulty",
            "status", "m.status");

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public McqRepositoryCustomImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Page<McqSummaryRow> findSummaryPage(McqFilter filter, Pageable pageable) {
        StringBuilder whereClause = new StringBuilder(" WHERE 1=1");
        MapSqlParameterSource params = new MapSqlParameterSource();

        if (filter.topicIds() != null && !filter.topicIds().isEmpty()) {
            whereClause.append(" AND m.topic_id IN (:topicIds)");
            params.addValue("topicIds", filter.topicIds());
        } else if (filter.topicIds() != null) {
            return Page.empty(pageable);
        }

        if (filter.difficulty() != null) {
            whereClause.append(" AND m.difficulty = :difficulty");
            params.addValue("difficulty", filter.difficulty().name());
        }
        if (filter.status() != null) {
            whereClause.append(" AND m.status = :status");
            params.addValue("status", filter.status().name());
        }
        if (filter.search() != null && !filter.search().isBlank()) {
            String escaped = escapeLikePattern(filter.search().trim().toLowerCase(Locale.ROOT));
            whereClause.append(" AND LOWER(m.prompt_markdown) LIKE :searchPattern ESCAPE '\\'");
            params.addValue("searchPattern", "%" + escaped + "%");
        }

        String countSql = "SELECT COUNT(*) FROM mcqs m" + whereClause;
        Long totalObj = jdbcTemplate.queryForObject(countSql, params, Long.class);
        long totalElements = totalObj != null ? totalObj : 0L;
        if (totalElements == 0L) {
            return new PageImpl<>(List.of(), pageable, 0L);
        }

        Sort.Order primaryOrder = pageable.getSort().stream().findFirst().orElse(null);
        String sortColumn = primaryOrder != null
                ? SORT_COLUMNS.getOrDefault(primaryOrder.getProperty(), "m.created_at")
                : "m.created_at";
        String sortDir = primaryOrder != null && primaryOrder.isAscending() ? "ASC" : "DESC";

        params.addValue("limit", pageable.getPageSize());
        params.addValue("offset", pageable.getOffset());

        String dataSql = """
                SELECT
                    m.id,
                    m.topic_id,
                    t.name AS topic_name,
                    m.prompt_markdown,
                    m.difficulty,
                    m.selection_mode,
                    m.status,
                    m.lock_version,
                    m.created_at,
                    m.updated_at,
                    (SELECT COUNT(*) FROM mcq_options o WHERE o.mcq_id = m.id) AS option_count
                FROM mcqs m
                JOIN topics t ON t.id = m.topic_id
                """ + whereClause + " ORDER BY " + sortColumn + " " + sortDir + ", m.id DESC LIMIT :limit OFFSET :offset";

        List<McqSummaryRow> rows = jdbcTemplate.query(dataSql, params, (rs, rowNum) -> new McqSummaryRow(
                rs.getObject("id", UUID.class),
                rs.getObject("topic_id", UUID.class),
                rs.getString("topic_name"),
                rs.getString("prompt_markdown"),
                McqDifficulty.valueOf(rs.getString("difficulty")),
                McqSelectionMode.valueOf(rs.getString("selection_mode")),
                McqStatus.valueOf(rs.getString("status")),
                rs.getInt("option_count"),
                rs.getLong("lock_version"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant()));

        return new PageImpl<>(rows, pageable, totalElements);
    }

    @Override
    public List<UUID> lockByIdsForUpdate(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Set<UUID> uniqueIds = new LinkedHashSet<>(ids);
        MapSqlParameterSource params = new MapSqlParameterSource("ids", uniqueIds);
        return jdbcTemplate.query(
                "SELECT id FROM mcqs WHERE id IN (:ids) ORDER BY id ASC FOR UPDATE",
                params,
                (rs, rowNum) -> rs.getObject("id", UUID.class));
    }

    private static String escapeLikePattern(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
