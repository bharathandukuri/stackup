package com.stackup.assessment_service.media.service;

import com.stackup.assessment_service.media.config.MediaProperties;
import com.stackup.assessment_service.media.repository.StoredFileRepository;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.OrphanCandidate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class MediaCleanupService {

    private static final Logger log = LoggerFactory.getLogger(MediaCleanupService.class);
    private static final int BATCH_SIZE = 100;

    private final StoredFileRepository storedFileRepository;
    private final MediaStorageBackend mediaStorageBackend;
    private final MediaUsageGuard mediaUsageGuard;
    private final MediaProperties mediaProperties;
    private final TransactionTemplate transactionTemplate;

    public MediaCleanupService(
            StoredFileRepository storedFileRepository,
            MediaStorageBackend mediaStorageBackend,
            MediaUsageGuard mediaUsageGuard,
            MediaProperties mediaProperties,
            PlatformTransactionManager transactionManager) {
        this.storedFileRepository = storedFileRepository;
        this.mediaStorageBackend = mediaStorageBackend;
        this.mediaUsageGuard = mediaUsageGuard;
        this.mediaProperties = mediaProperties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public int cleanupOrphans() {
        return cleanupOrphansBefore(Instant.now().minus(mediaProperties.orphanGracePeriod()));
    }

    public int cleanupOrphansBefore(Instant cutoff) {
        int cleanedCount = 0;
        OffsetDateTime cursorTs = null;
        UUID cursorId = null;

        while (true) {
            BatchDeletionResult batch = deleteBatchInTransaction(cutoff, cursorTs, cursorId);
            if (batch.candidateCount() == 0) {
                break;
            }

            // Physical files are deleted ONLY after the DB transaction above has committed.
            for (String storageKey : batch.deletedStorageKeys()) {
                deletePhysicalFileBestEffort(storageKey);
            }
            cleanedCount += batch.deletedStorageKeys().size();

            if (batch.candidateCount() < BATCH_SIZE) {
                break;
            }
            cursorTs = batch.lastCursorTs();
            cursorId = batch.lastCursorId();
        }

        return cleanedCount;
    }

    private BatchDeletionResult deleteBatchInTransaction(
            Instant cutoff,
            OffsetDateTime cursorTs,
            UUID cursorId) {
        BatchDeletionResult result = transactionTemplate.execute(status -> {
            List<OrphanCandidate> candidates = storedFileRepository.lockOrphanCandidatesBefore(
                    cutoff,
                    cursorTs,
                    cursorId,
                    BATCH_SIZE);

            if (candidates.isEmpty()) {
                return new BatchDeletionResult(0, List.of(), null, null);
            }

            OrphanCandidate last = candidates.getLast();
            List<UUID> unreferencedIds = candidates.stream()
                    .map(OrphanCandidate::id)
                    .filter(id -> !mediaUsageGuard.isFileInUse(id))
                    .toList();

            if (unreferencedIds.isEmpty()) {
                return new BatchDeletionResult(candidates.size(), List.of(), last.lastUsedAt(), last.id());
            }

            List<String> deletedKeys = storedFileRepository.deleteUnreferencedByIdsBefore(unreferencedIds, cutoff);
            return new BatchDeletionResult(candidates.size(), deletedKeys, last.lastUsedAt(), last.id());
        });

        return result != null ? result : new BatchDeletionResult(0, List.of(), null, null);
    }

    private void deletePhysicalFileBestEffort(String storageKey) {
        try {
            mediaStorageBackend.deleteIfExists(storageKey);
        } catch (RuntimeException ex) {
            log.warn("Failed to delete orphaned physical media file {}", storageKey, ex);
        }
    }

    private record BatchDeletionResult(
            int candidateCount,
            List<String> deletedStorageKeys,
            OffsetDateTime lastCursorTs,
            UUID lastCursorId
    ) {
    }
}
