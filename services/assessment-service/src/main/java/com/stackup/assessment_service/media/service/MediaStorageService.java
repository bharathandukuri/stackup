package com.stackup.assessment_service.media.service;

import com.stackup.assessment_service.common.exception.ResourceNotFoundException;
import com.stackup.assessment_service.media.config.MediaProperties;
import com.stackup.assessment_service.media.exception.MediaStorageException;
import com.stackup.assessment_service.media.model.StoredFile;
import com.stackup.assessment_service.media.repository.StoredFileRepository;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.UpsertStoredFileCommand;
import com.stackup.assessment_service.media.repository.StoredFileRepositoryCustom.UpsertedStoredFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Service
public class MediaStorageService {

    private static final Logger log = LoggerFactory.getLogger(MediaStorageService.class);

    private final ImageValidationService imageValidationService;
    private final MediaStorageBackend mediaStorageBackend;
    private final StoredFileRepository storedFileRepository;
    private final MediaProperties mediaProperties;

    public MediaStorageService(
            ImageValidationService imageValidationService,
            MediaStorageBackend mediaStorageBackend,
            StoredFileRepository storedFileRepository,
            MediaProperties mediaProperties) {
        this.imageValidationService = imageValidationService;
        this.mediaStorageBackend = mediaStorageBackend;
        this.storedFileRepository = storedFileRepository;
        this.mediaProperties = mediaProperties;
    }

    @Transactional
    public StoredFileInfo storeImage(MultipartFile file, UUID actorUserId) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Image file cannot be empty");
        }
        try {
            return storeImage(
                    file.getBytes(),
                    file.getOriginalFilename(),
                    file.getContentType(),
                    actorUserId);
        } catch (IOException ex) {
            throw new MediaStorageException("Failed to read uploaded image stream", ex);
        }
    }

    @Transactional
    public StoredFileInfo storeImage(
            byte[] bytes,
            String originalFilename,
            String declaredContentType,
            UUID actorUserId) {
        ValidatedImage validated = imageValidationService.validate(bytes, originalFilename, declaredContentType);

        UUID candidateId = UUID.randomUUID();
        String candidateStorageKey = buildStorageKey(validated.sha256Hash(), candidateId, validated.extension());

        UpsertedStoredFile row = storedFileRepository.upsertStoredFile(new UpsertStoredFileCommand(
                candidateId,
                validated.sha256Hash(),
                candidateStorageKey,
                validated.contentType(),
                validated.byteSize(),
                validated.originalFilename(),
                validated.width(),
                validated.height(),
                actorUserId));
        if (row == null) {
            throw new MediaStorageException("Failed to persist stored_files metadata");
        }

        boolean createdNewRow = candidateId.equals(row.id());
        if (createdNewRow || !mediaStorageBackend.exists(row.storageKey())) {
            registerRollbackCleanup(row.storageKey());
            mediaStorageBackend.writeAtomically(row.storageKey(), validated.bytes());
        }

        return new StoredFileInfo(
                row.id(),
                row.sha256Hash(),
                row.storageKey(),
                row.contentType(),
                row.byteSize(),
                row.originalFilename(),
                row.width(),
                row.height(),
                row.createdAt(),
                row.lastUsedAt(),
                !createdNewRow,
                mediaProperties.buildPublicUrl(row.id()));
    }

    @Transactional(readOnly = true)
    public StoredFile getStoredFileOrThrow(UUID id) {
        return storedFileRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Media file not found"));
    }

    public Resource loadResourceOrThrow(StoredFile file) {
        return mediaStorageBackend.loadAsResource(file.getStorageKey())
                .orElseThrow(() -> new ResourceNotFoundException("Media file content not found"));
    }

    @Transactional
    public Set<UUID> findExistingFileIds(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        return storedFileRepository.lockByIdsForUpdate(ids);
    }

    @Transactional
    public Set<UUID> lockStoredFilesByIds(Collection<UUID> ids) {
        return storedFileRepository.lockByIdsForUpdate(ids);
    }

    @Transactional
    public Set<UUID> lockAndTouchExistingFileIds(Collection<UUID> ids) {
        return storedFileRepository.lockAndTouchExistingFileIds(ids);
    }

    @Transactional
    public int touchLastUsedAt(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return storedFileRepository.touchLastUsedAt(ids);
    }

    private void registerRollbackCleanup(String storageKey) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try {
                        boolean deleted = mediaStorageBackend.deleteIfExists(storageKey);
                        if (deleted) {
                            log.debug("Deleted physical file {} after transaction rollback", storageKey);
                        }
                    } catch (RuntimeException ex) {
                        log.warn("Failed to delete physical file {} after transaction rollback", storageKey, ex);
                    }
                }
            }
        });
    }

    static String buildStorageKey(String sha256Hash, UUID fileId, String extension) {
        return sha256Hash.substring(0, 2)
                + "/"
                + sha256Hash.substring(2, 4)
                + "/"
                + sha256Hash
                + "-"
                + fileId
                + "."
                + extension;
    }
}
