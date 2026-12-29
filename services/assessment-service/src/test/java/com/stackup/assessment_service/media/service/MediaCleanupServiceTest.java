package com.stackup.assessment_service.media.service;

import com.stackup.assessment_service.media.config.MediaProperties;
import com.stackup.assessment_service.media.repository.StoredFileRepository;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.OrphanCandidate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.util.unit.DataSize;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaCleanupServiceTest {

    @Mock
    private StoredFileRepository storedFileRepository;

    @Mock
    private MediaStorageBackend mediaStorageBackend;

    @Mock
    private MediaUsageGuard mediaUsageGuard;

    @Mock
    private PlatformTransactionManager transactionManager;

    private final MediaProperties mediaProperties = new MediaProperties(
            "./.data/media-test",
            "/api/media",
            DataSize.ofMegabytes(5),
            8192,
            8192,
            25_000_000L,
            Duration.ofHours(1),
            "0 0 * * * *");

    @Test
    void deletesPhysicalFileOnlyAfterDatabaseCommit() {
        UUID orphanId = UUID.randomUUID();
        String storageKey = "aa/bb/" + "c".repeat(64) + "-" + orphanId + ".png";
        OffsetDateTime staleAt = OffsetDateTime.now(ZoneOffset.UTC).minusHours(3);

        TransactionStatus txStatus = new SimpleTransactionStatus();
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenReturn(txStatus);

        when(storedFileRepository.lockOrphanCandidatesBefore(any(Instant.class), any(), any(), anyInt()))
                .thenReturn(List.of(new OrphanCandidate(orphanId, storageKey, staleAt)));
        when(mediaUsageGuard.isFileInUse(orphanId)).thenReturn(false);
        when(storedFileRepository.deleteUnreferencedByIdsBefore(any(), any(Instant.class)))
                .thenReturn(List.of(storageKey));

        MediaCleanupService cleanupService = new MediaCleanupService(
                storedFileRepository,
                mediaStorageBackend,
                mediaUsageGuard,
                mediaProperties,
                transactionManager);

        int cleaned = cleanupService.cleanupOrphansBefore(Instant.now());
        assertThat(cleaned).isEqualTo(1);

        InOrder order = inOrder(storedFileRepository, transactionManager, mediaStorageBackend);
        order.verify(storedFileRepository).deleteUnreferencedByIdsBefore(any(), any(Instant.class));
        order.verify(transactionManager).commit(txStatus);
        order.verify(mediaStorageBackend).deleteIfExists(storageKey);
    }

    @Test
    void doesNotDeletePhysicalFileWhenDatabaseCommitFails() {
        UUID orphanId = UUID.randomUUID();
        String storageKey = "aa/bb/" + "d".repeat(64) + "-" + orphanId + ".png";
        OffsetDateTime staleAt = OffsetDateTime.now(ZoneOffset.UTC).minusHours(3);

        TransactionStatus txStatus = new SimpleTransactionStatus();
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenReturn(txStatus);

        when(storedFileRepository.lockOrphanCandidatesBefore(any(Instant.class), any(), any(), anyInt()))
                .thenReturn(List.of(new OrphanCandidate(orphanId, storageKey, staleAt)));
        when(mediaUsageGuard.isFileInUse(orphanId)).thenReturn(false);
        when(storedFileRepository.deleteUnreferencedByIdsBefore(any(), any(Instant.class)))
                .thenReturn(List.of(storageKey));
        doThrow(new RuntimeException("Simulated DB commit failure"))
                .when(transactionManager).commit(txStatus);

        MediaCleanupService cleanupService = new MediaCleanupService(
                storedFileRepository,
                mediaStorageBackend,
                mediaUsageGuard,
                mediaProperties,
                transactionManager);

        assertThatThrownBy(() -> cleanupService.cleanupOrphansBefore(Instant.now()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Simulated DB commit failure");

        verify(mediaStorageBackend, never()).deleteIfExists(anyString());
    }
}
