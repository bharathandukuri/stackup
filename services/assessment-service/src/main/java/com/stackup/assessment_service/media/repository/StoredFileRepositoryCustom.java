package com.stackup.assessment_service.media.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface StoredFileRepositoryCustom {

    UpsertedStoredFile upsertStoredFile(UpsertStoredFileCommand command);

    Set<UUID> lockByIdsForUpdate(Collection<UUID> ids);

    Set<UUID> lockAndTouchExistingFileIds(Collection<UUID> ids);

    List<OrphanCandidate> lockOrphanCandidatesBefore(
            Instant cutoff,
            OffsetDateTime cursorTs,
            UUID cursorId,
            int limit);

    List<String> deleteUnreferencedByIdsBefore(Collection<UUID> ids, Instant cutoff);

    List<String> deleteUnreferencedByIds(Collection<UUID> ids);

    Set<String> findExistingStorageKeys(Collection<String> storageKeys);

    record UpsertStoredFileCommand(
            UUID candidateId,
            String sha256Hash,
            String storageKey,
            String contentType,
            long byteSize,
            String originalFilename,
            Integer width,
            Integer height,
            UUID createdBy
    ) {
    }

    record UpsertedStoredFile(
            UUID id,
            String sha256Hash,
            String storageKey,
            String contentType,
            long byteSize,
            String originalFilename,
            Integer width,
            Integer height,
            Instant createdAt,
            Instant lastUsedAt
    ) {
    }

    record OrphanCandidate(UUID id, String storageKey, OffsetDateTime lastUsedAt) {
    }
}
