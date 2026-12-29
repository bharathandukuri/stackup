package com.stackup.assessment_service.media.service;

import com.stackup.assessment_service.media.exception.MediaStorageException;
import com.stackup.assessment_service.media.repository.StoredFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaDeletionServiceTest {

    @Mock
    private StoredFileRepository storedFileRepository;

    @Mock
    private MediaStorageBackend mediaStorageBackend;

    @Test
    void deletesPhysicalFileOnlyOnCommitAndSwallowsDiskFailureAfterCommit() {
        UUID fileId = UUID.randomUUID();
        String storageKey = "12/34/" + "a".repeat(64) + "-" + fileId + ".png";

        when(storedFileRepository.lockByIdsForUpdate(List.of(fileId))).thenReturn(Set.of(fileId));
        when(storedFileRepository.deleteUnreferencedByIds(List.of(fileId))).thenReturn(List.of(storageKey));
        doThrow(new MediaStorageException("Simulated disk unlink failure"))
                .when(mediaStorageBackend).deleteIfExists(storageKey);

        MediaDeletionService service = new MediaDeletionService(
                storedFileRepository,
                mediaStorageBackend,
                List.of(id -> false));

        TransactionSynchronizationManager.initSynchronization();
        try {
            int deletedRows = service.deleteIfUnreferencedImmediately(List.of(fileId));
            assertThat(deletedRows).isEqualTo(1);
            verify(mediaStorageBackend, never()).deleteIfExists(storageKey);

            // Committed completion executes disk delete and logs warning without throwing on failure
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            }
            verify(mediaStorageBackend).deleteIfExists(storageKey);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void doesNotDeletePhysicalFileOnRollbackOrWhenSecondaryGuardReportsInUse() {
        UUID fileId = UUID.randomUUID();
        String storageKey = "12/34/" + "b".repeat(64) + "-" + fileId + ".png";

        when(storedFileRepository.lockByIdsForUpdate(List.of(fileId))).thenReturn(Set.of(fileId));

        // Guard blocks deletion
        MediaDeletionService guardedService = new MediaDeletionService(
                storedFileRepository,
                mediaStorageBackend,
                List.of(id -> false, id -> id.equals(fileId)));
        assertThat(guardedService.deleteIfUnreferencedImmediately(List.of(fileId))).isZero();
        verify(storedFileRepository, never()).deleteUnreferencedByIds(List.of(fileId));

        // Rollback skips physical deletion
        when(storedFileRepository.deleteUnreferencedByIds(List.of(fileId))).thenReturn(List.of(storageKey));
        MediaDeletionService rollbackService = new MediaDeletionService(
                storedFileRepository,
                mediaStorageBackend,
                List.of(id -> false));

        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(rollbackService.deleteIfUnreferencedImmediately(List.of(fileId))).isEqualTo(1);
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            verify(mediaStorageBackend, never()).deleteIfExists(storageKey);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
