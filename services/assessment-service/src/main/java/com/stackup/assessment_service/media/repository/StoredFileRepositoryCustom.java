package com.stackup.assessment_service.media.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface StoredFileRepositoryCustom {

    UpsertedStoredFile upsertStoredFile(UpsertStoredFileCommand command);

    List<OrphanCandidate> lockOrphanCandidatesBefore(
            Instant cutoff,
            OffsetDateTime cursorTs,
            UUID cursorId,
            int limit);

    List<String> deleteUnreferencedByIdsBefore(Collection<UUID> ids, Instant cutoff);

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
