package com.stackup.assessment_service.media.service;

import com.stackup.assessment_service.media.repository.StoredFileRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class MediaDeletionService {

    private static final Logger log = LoggerFactory.getLogger(MediaDeletionService.class);

    private final StoredFileRepository storedFileRepository;
    private final MediaStorageBackend mediaStorageBackend;
    private final List<MediaUsageGuard> usageGuards;

    public MediaDeletionService(
            StoredFileRepository storedFileRepository,
            MediaStorageBackend mediaStorageBackend,
            List<MediaUsageGuard> usageGuards) {
        this.storedFileRepository = storedFileRepository;
        this.mediaStorageBackend = mediaStorageBackend;
        this.usageGuards = usageGuards == null ? List.of() : List.copyOf(usageGuards);
    }

    /**
     * Immediately removes metadata rows for candidate files that have no remaining
     * references while holding sorted {@code FOR UPDATE} row locks, then deletes
     * the corresponding physical files only after the transaction commits.
     */
    @Transactional
    public int deleteIfUnreferencedImmediately(Collection<UUID> candidateFileIds) {
        if (candidateFileIds == null || candidateFileIds.isEmpty()) {
            return 0;
        }

        List<UUID> sortedCandidates = candidateFileIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        if (sortedCandidates.isEmpty()) {
            return 0;
        }

        Set<UUID> lockedExisting = storedFileRepository.lockByIdsForUpdate(sortedCandidates);
        if (lockedExisting.isEmpty()) {
            return 0;
        }

        List<UUID> unreferencedIds = lockedExisting.stream()
                .filter(id -> !isInUseByAnyModule(id))
                .toList();
        if (unreferencedIds.isEmpty()) {
            return 0;
        }

        List<String> deletedKeys = storedFileRepository.deleteUnreferencedByIds(unreferencedIds);
        if (!deletedKeys.isEmpty()) {
            registerAfterCommitPhysicalDeletion(deletedKeys);
        }
        return deletedKeys.size();
    }

    private boolean isInUseByAnyModule(UUID fileId) {
        for (MediaUsageGuard guard : usageGuards) {
            if (guard.isFileInUse(fileId)) {
                return true;
            }
        }
        return false;
    }

    private void registerAfterCommitPhysicalDeletion(List<String> deletedKeys) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deletePhysicalFilesBestEffort(deletedKeys);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    deletePhysicalFilesBestEffort(deletedKeys);
                }
            }
        });
    }

    private void deletePhysicalFilesBestEffort(List<String> storageKeys) {
        for (String storageKey : storageKeys) {
            try {
                boolean deleted = mediaStorageBackend.deleteIfExists(storageKey);
                if (deleted) {
                    log.info("Deleted unreferenced media file {}", storageKey);
                }
            } catch (RuntimeException ex) {
                log.warn("Failed to delete unreferenced physical media file {} after commit", storageKey, ex);
            }
        }
    }
}
