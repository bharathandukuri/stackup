package com.stackup.assessment_service.media.service;

import com.stackup.assessment_service.media.config.MediaProperties;
import com.stackup.assessment_service.media.exception.MediaStorageException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@Component
public class LocalMediaStorageBackend implements MediaStorageBackend {

    private final Path rootDir;

    public LocalMediaStorageBackend(MediaProperties mediaProperties) {
        this.rootDir = Path.of(mediaProperties.storageDir()).toAbsolutePath().normalize();
    }

    @Override
    public void writeAtomically(String storageKey, byte[] bytes) {
        Path target = resolveSafePath(storageKey);
        Path tempFile = null;
        boolean moved = false;
        try {
            Files.createDirectories(target.getParent());
            tempFile = Files.createTempFile(target.getParent(), ".upload-", ".tmp");
            writeTempFile(tempFile, bytes);
            atomicRename(tempFile, target);
            moved = true;
        } catch (IOException ex) {
            throw new MediaStorageException("Failed to persist media file: " + storageKey, ex);
        } finally {
            if (!moved && tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                    // Best-effort cleanup of abandoned temp upload
                }
            }
        }
    }

    @Override
    public Optional<Resource> loadAsResource(String storageKey) {
        Path target = resolveSafePath(storageKey);
        if (!Files.isRegularFile(target) || !Files.isReadable(target)) {
            return Optional.empty();
        }
        return Optional.of(new FileSystemResource(target));
    }

    @Override
    public boolean exists(String storageKey) {
        Path target = resolveSafePath(storageKey);
        return Files.isRegularFile(target);
    }

    @Override
    public boolean deleteIfExists(String storageKey) {
        Path target = resolveSafePath(storageKey);
        try {
            return Files.deleteIfExists(target);
        } catch (IOException ex) {
            throw new MediaStorageException("Failed to delete media file: " + storageKey, ex);
        }
    }

    @Override
    public List<String> listFilesModifiedBefore(Instant cutoff) {
        if (!Files.exists(rootDir)) {
            return List.of();
        }
        List<String> matches = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(rootDir)) {
            walk.filter(Files::isRegularFile).forEach(file -> {
                try {
                    if (Files.getLastModifiedTime(file).toInstant().isBefore(cutoff)) {
                        String relative = rootDir.relativize(file).toString().replace('\\', '/');
                        matches.add(relative);
                    }
                } catch (IOException ex) {
                    throw new MediaStorageException("Failed to inspect media file timestamp: " + file, ex);
                }
            });
        } catch (IOException ex) {
            throw new MediaStorageException("Failed to scan media directory: " + rootDir, ex);
        }
        return matches;
    }

    protected void writeTempFile(Path tempFile, byte[] bytes) throws IOException {
        Files.write(tempFile, bytes);
    }

    protected void atomicRename(Path tempFile, Path target) throws IOException {
        try {
            Files.move(tempFile, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    Path resolveSafePath(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            throw new IllegalArgumentException("Storage key must not be blank");
        }
        Path resolved = rootDir.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootDir) || resolved.equals(rootDir)) {
            throw new IllegalArgumentException("Invalid media storage key");
        }
        return resolved;
    }
}
