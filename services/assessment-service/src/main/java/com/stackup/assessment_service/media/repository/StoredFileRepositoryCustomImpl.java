package com.stackup.assessment_service.media.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Repository
public class StoredFileRepositoryCustomImpl implements StoredFileRepositoryCustom {

    private static final String UPSERT_STORED_FILE_SQL = """
            INSERT INTO stored_files (
                id,
                sha256_hash,
                storage_key,
                content_type,
                byte_size,
                original_filename,
                width,
                height,
                created_by,
                created_at,
                last_used_at
            )
            VALUES (
                :id,
                :sha256Hash,
                :storageKey,
                :contentType,
                :byteSize,
                :originalFilename,
                :width,
                :height,
                :createdBy,
                NOW(),
                NOW()
            )
            ON CONFLICT (sha256_hash)
            DO UPDATE SET last_used_at = NOW()
            RETURNING
                id,
                sha256_hash,
                storage_key,
                content_type,
                byte_size,
                original_filename,
                width,
                height,
                created_at,
                last_used_at
            """;

    private static final String LOCK_CANDIDATES_FIRST_SQL = """
            SELECT id, storage_key, last_used_at
            FROM stored_files
            WHERE last_used_at < :cutoff
              AND NOT EXISTS (
                  SELECT 1 FROM mcq_media_refs r WHERE r.file_id = stored_files.id
              )
              AND NOT EXISTS (
                  SELECT 1 FROM assessment_question_media_refs ar WHERE ar.file_id = stored_files.id
              )
            ORDER BY last_used_at ASC, id ASC
            FOR UPDATE SKIP LOCKED
            LIMIT :limit
            """;

    private static final String LOCK_CANDIDATES_AFTER_CURSOR_SQL = """
            SELECT id, storage_key, last_used_at
            FROM stored_files
            WHERE last_used_at < :cutoff
              AND (last_used_at > :cursorTs OR (last_used_at = :cursorTs AND id > :cursorId))
              AND NOT EXISTS (
                  SELECT 1 FROM mcq_media_refs r WHERE r.file_id = stored_files.id
              )
              AND NOT EXISTS (
                  SELECT 1 FROM assessment_question_media_refs ar WHERE ar.file_id = stored_files.id
              )
            ORDER BY last_used_at ASC, id ASC
            FOR UPDATE SKIP LOCKED
            LIMIT :limit
            """;

    private static final String LOCK_BY_IDS_SQL = """
            SELECT id
            FROM stored_files
            WHERE id IN (:ids)
            ORDER BY id ASC
            FOR UPDATE
            """;

    private static final String TOUCH_BY_IDS_SQL = """
            UPDATE stored_files
            SET last_used_at = NOW()
            WHERE id IN (:ids)
            """;

    private static final String DELETE_BY_IDS_SQL = """
            DELETE FROM stored_files
            WHERE id IN (:ids)
              AND last_used_at < :cutoff
              AND NOT EXISTS (
                  SELECT 1 FROM mcq_media_refs r WHERE r.file_id = stored_files.id
              )
              AND NOT EXISTS (
                  SELECT 1 FROM assessment_question_media_refs ar WHERE ar.file_id = stored_files.id
              )
            RETURNING storage_key
            """;

    private static final String DELETE_UNREFERENCED_BY_IDS_SQL = """
            DELETE FROM stored_files
            WHERE id IN (:ids)
              AND NOT EXISTS (
                  SELECT 1 FROM mcq_media_refs r WHERE r.file_id = stored_files.id
              )
              AND NOT EXISTS (
                  SELECT 1 FROM assessment_question_media_refs ar WHERE ar.file_id = stored_files.id
              )
            RETURNING storage_key
            """;

    private static final String FIND_EXISTING_STORAGE_KEYS_SQL = """
            SELECT storage_key
            FROM stored_files
            WHERE storage_key IN (:storageKeys)
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public StoredFileRepositoryCustomImpl(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public UpsertedStoredFile upsertStoredFile(UpsertStoredFileCommand command) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", command.candidateId())
                .addValue("sha256Hash", command.sha256Hash())
                .addValue("storageKey", command.storageKey())
                .addValue("contentType", command.contentType())
                .addValue("byteSize", command.byteSize())
                .addValue("originalFilename", command.originalFilename())
                .addValue("width", command.width())
                .addValue("height", command.height())
                .addValue("createdBy", command.createdBy());

        return jdbcTemplate.queryForObject(UPSERT_STORED_FILE_SQL, params, StoredFileRepositoryCustomImpl::mapUpsertedRow);
    }

    @Override
    public List<OrphanCandidate> lockOrphanCandidatesBefore(
            Instant cutoff,
            OffsetDateTime cursorTs,
            UUID cursorId,
            int limit) {
        OffsetDateTime cutoffOffset = OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC);
        MapSqlParameterSource selectParams = new MapSqlParameterSource()
                .addValue("cutoff", cutoffOffset)
                .addValue("limit", limit);

        String sql;
        if (cursorTs == null) {
            sql = LOCK_CANDIDATES_FIRST_SQL;
        } else {
            sql = LOCK_CANDIDATES_AFTER_CURSOR_SQL;
            selectParams.addValue("cursorTs", cursorTs);
            selectParams.addValue("cursorId", cursorId);
        }

        return jdbcTemplate.query(
                sql,
                selectParams,
                (rs, rowNum) -> new OrphanCandidate(
                        rs.getObject("id", UUID.class),
                        rs.getString("storage_key"),
                        rs.getObject("last_used_at", OffsetDateTime.class)));
    }

    @Override
    public Set<UUID> lockByIdsForUpdate(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        List<UUID> sortedUnique = ids.stream().filter(java.util.Objects::nonNull).distinct().sorted().toList();
        if (sortedUnique.isEmpty()) {
            return Set.of();
        }
        List<UUID> locked = jdbcTemplate.queryForList(
                LOCK_BY_IDS_SQL,
                new MapSqlParameterSource("ids", sortedUnique),
                UUID.class);
        return new LinkedHashSet<>(locked);
    }

    @Override
    public Set<UUID> lockAndTouchExistingFileIds(Collection<UUID> ids) {
        Set<UUID> locked = lockByIdsForUpdate(ids);
        if (locked.isEmpty()) {
            return Set.of();
        }
        jdbcTemplate.update(
                TOUCH_BY_IDS_SQL,
                new MapSqlParameterSource("ids", locked));
        return locked;
    }

    @Override
    public List<String> deleteUnreferencedByIdsBefore(Collection<UUID> ids, Instant cutoff) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource deleteParams = new MapSqlParameterSource()
                .addValue("ids", ids)
                .addValue("cutoff", OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC));
        return jdbcTemplate.queryForList(DELETE_BY_IDS_SQL, deleteParams, String.class);
    }

    @Override
    public List<String> deleteUnreferencedByIds(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return jdbcTemplate.queryForList(
                DELETE_UNREFERENCED_BY_IDS_SQL,
                new MapSqlParameterSource("ids", ids),
                String.class);
    }

    @Override
    public Set<String> findExistingStorageKeys(Collection<String> storageKeys) {
        if (storageKeys == null || storageKeys.isEmpty()) {
            return Set.of();
        }
        List<String> existing = jdbcTemplate.queryForList(
                FIND_EXISTING_STORAGE_KEYS_SQL,
                new MapSqlParameterSource("storageKeys", storageKeys),
                String.class);
        return new LinkedHashSet<>(existing);
    }

    private static UpsertedStoredFile mapUpsertedRow(ResultSet rs, int rowNum) throws SQLException {
        return new UpsertedStoredFile(
                rs.getObject("id", UUID.class),
                rs.getString("sha256_hash"),
                rs.getString("storage_key"),
                rs.getString("content_type"),
                rs.getLong("byte_size"),
                rs.getString("original_filename"),
                rs.getObject("width", Integer.class),
                rs.getObject("height", Integer.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("last_used_at", OffsetDateTime.class).toInstant());
    }
}
