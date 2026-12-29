package com.stackup.assessment_service.media.service;

import org.springframework.core.io.Resource;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MediaStorageBackend {

    void writeAtomically(String storageKey, byte[] bytes);

    Optional<Resource> loadAsResource(String storageKey);

    boolean exists(String storageKey);

    boolean deleteIfExists(String storageKey);

    default List<String> listFilesModifiedBefore(Instant cutoff) {
        return List.of();
    }
}
