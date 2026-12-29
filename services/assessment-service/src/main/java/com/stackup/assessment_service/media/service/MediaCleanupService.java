package com.stackup.assessment_service.media.service;

import com.stackup.assessment_service.media.config.MediaProperties;
import com.stackup.assessment_service.media.repository.StoredFileRepository;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.OrphanCandidate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class MediaCleanupService {

    private static final Logger log = LoggerFactory.getLogger(MediaCleanupService.class);
    private static final int BATCH_SIZE = 100;
    private static final int STRAY_LOOKUP_BATCH_SIZE = 500;

    static final Pattern STORAGE_KEY_PATTERN = Pattern.compile(
            "^[0-9a-f]{2}/[0-9a-f]{2}/[0-9a-f]{64}-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(?:png|jpg|gif|webp)$");
    static final Pattern TEMP_FILE_PATTERN = Pattern.compile(
            "^(?:[0-9a-f]{2}/[0-9a-f]{2}/)?\\.upload-[A-Za-z0-9._-]+\\.tmp$");

    private final StoredFileRepository storedFileRepository;
    private final MediaStorageBackend mediaStorageBackend;
    private final List<MediaUsageGuard> usageGuards;
    private final MediaProperties mediaProperties;
    private final TransactionTemplate transactionTemplate;

    @Autowired
    public MediaCleanupService(
            StoredFileRepository storedFileRepository,
            MediaStorageBackend mediaStorageBackend,
            List<MediaUsageGuard> usageGuards,
            MediaProperties mediaProperties,
            PlatformTransactionManager transactionManager) {
        this.storedFileRepository = storedFileRepository;
        this.mediaStorageBackend = mediaStorageBackend;
        this.usageGuards = usageGuards == null ? List.of() : List.copyOf(usageGuards);
        this.mediaProperties = mediaProperties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public MediaCleanupService(
            StoredFileRepository storedFileRepository,
            MediaStorageBackend mediaStorageBackend,
            MediaUsageGuard mediaUsageGuard,
            MediaProperties mediaProperties,
            PlatformTransactionManager transactionManager) {
        this(
                storedFileRepository,
                mediaStorageBackend,
                mediaUsageGuard == null ? List.of() : List.of(mediaUsageGuard),
                mediaProperties,
                transactionManager);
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

        cleanupStrayFilesBefore(cutoff);
        return cleanedCount;
    }

    /**
     * Fallback disk sweep for orphaned files or temp upload leftovers that match
     * managed naming patterns, have no database row, and are older than {@code cutoff}.
     */
    public StrayFileSweepResult cleanupStrayFilesBefore(Instant cutoff) {
        List<String> candidates = mediaStorageBackend.listFilesModifiedBefore(cutoff);
        if (candidates.isEmpty()) {
            return new StrayFileSweepResult(0, 0, mediaProperties.strayFileCleanupDryRun());
        }

        List<String> storageKeyCandidates = new ArrayList<>();
        List<String> tempCandidates = new ArrayList<>();
        for (String relativePath : candidates) {
            if (STORAGE_KEY_PATTERN.matcher(relativePath).matches()) {
                storageKeyCandidates.add(relativePath);
            } else if (TEMP_FILE_PATTERN.matcher(relativePath).matches()) {
                tempCandidates.add(relativePath);
            }
        }

        Set<String> backedStorageKeys = new HashSet<>();
        for (int i = 0; i < storageKeyCandidates.size(); i += STRAY_LOOKUP_BATCH_SIZE) {
            List<String> batch = storageKeyCandidates.subList(
                    i,
                    Math.min(i + STRAY_LOOKUP_BATCH_SIZE, storageKeyCandidates.size()));
            backedStorageKeys.addAll(storedFileRepository.findExistingStorageKeys(batch));
        }

        List<String> strayFiles = new ArrayList<>(tempCandidates);
        for (String candidate : storageKeyCandidates) {
            if (!backedStorageKeys.contains(candidate)) {
                strayFiles.add(candidate);
            }
        }

        boolean dryRun = mediaProperties.strayFileCleanupDryRun();
        int deletedCount = 0;
        for (String strayPath : strayFiles) {
            if (dryRun) {
                log.info("[DRY-RUN] Would delete stray media file {}", strayPath);
                continue;
            }
            try {
                if (mediaStorageBackend.deleteIfExists(strayPath)) {
                    log.info("Deleted stray media file {}", strayPath);
                    deletedCount++;
                }
            } catch (RuntimeException ex) {
                log.warn("Failed to delete stray physical media file {}", strayPath, ex);
            }
        }

        return new StrayFileSweepResult(strayFiles.size(), deletedCount, dryRun);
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
                    .filter(id -> !isFileInUse(id))
                    .toList();

            if (unreferencedIds.isEmpty()) {
                return new BatchDeletionResult(candidates.size(), List.of(), last.lastUsedAt(), last.id());
            }

            List<String> deletedKeys = storedFileRepository.deleteUnreferencedByIdsBefore(unreferencedIds, cutoff);
            return new BatchDeletionResult(candidates.size(), deletedKeys, last.lastUsedAt(), last.id());
        });

        return result != null ? result : new BatchDeletionResult(0, List.of(), null, null);
    }

    private boolean isFileInUse(UUID fileId) {
        for (MediaUsageGuard guard : usageGuards) {
            if (guard.isFileInUse(fileId)) {
                return true;
            }
        }
        return false;
    }

    private void deletePhysicalFileBestEffort(String storageKey) {
        try {
            if (mediaStorageBackend.deleteIfExists(storageKey)) {
                log.info("Deleted orphaned physical media file {}", storageKey);
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to delete orphaned physical media file {}", storageKey, ex);
        }
    }

    public record StrayFileSweepResult(int candidateCount, int deletedCount, boolean dryRun) {
    }

    private record BatchDeletionResult(
            int candidateCount,
            List<String> deletedStorageKeys,
            OffsetDateTime lastCursorTs,
            UUID lastCursorId
    ) {
    }
}
