package com.stackup.assessment_service.mcq.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.UUID;

@Repository
public class McqMediaRefRepositoryCustomImpl implements McqMediaRefRepositoryCustom {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public McqMediaRefRepositoryCustomImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void replaceMediaRefs(UUID mcqId, Collection<UUID> fileIds) {
        jdbcTemplate.update(
                "DELETE FROM mcq_media_refs WHERE mcq_id = :mcqId",
                new MapSqlParameterSource("mcqId", mcqId));
        if (fileIds == null || fileIds.isEmpty()) {
            return;
        }
        MapSqlParameterSource[] batch = fileIds.stream()
                .map(fileId -> new MapSqlParameterSource()
                        .addValue("mcqId", mcqId)
                        .addValue("fileId", fileId))
                .toArray(MapSqlParameterSource[]::new);
        jdbcTemplate.batchUpdate(
                "INSERT INTO mcq_media_refs (mcq_id, file_id) VALUES (:mcqId, :fileId) ON CONFLICT DO NOTHING",
                batch);
    }
}
