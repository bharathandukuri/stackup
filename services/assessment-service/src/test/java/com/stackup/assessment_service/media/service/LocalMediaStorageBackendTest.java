package com.stackup.assessment_service.media.service;

import com.stackup.assessment_service.media.config.MediaProperties;
import com.stackup.assessment_service.media.exception.MediaStorageException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalMediaStorageBackendTest {

    @TempDir
    Path tempDir;

    private MediaProperties properties() {
        return new MediaProperties(
                tempDir.toString(),
                "/api/media",
                DataSize.ofMegabytes(5),
                8192,
                8192,
                25_000_000L,
                Duration.ofHours(1),
                "0 0 * * * *");
    }

    @Test
    void writeAtomicallyWritesBytesAndLeavesNoTempFiles() throws IOException {
        LocalMediaStorageBackend backend = new LocalMediaStorageBackend(properties());
        byte[] payload = new byte[]{1, 2, 3, 4, 5};
        String storageKey = "ab/cd/sample-file.png";

        backend.writeAtomically(storageKey, payload);

        Path target = tempDir.resolve(storageKey);
        assertThat(Files.readAllBytes(target)).isEqualTo(payload);
        try (var siblings = Files.list(target.getParent())) {
            List<String> names = siblings.map(path -> path.getFileName().toString()).toList();
            assertThat(names).containsExactly("sample-file.png");
        }
        assertThat(backend.exists(storageKey)).isTrue();
        assertThat(backend.loadAsResource(storageKey)).isPresent();
        assertThat(backend.deleteIfExists(storageKey)).isTrue();
        assertThat(backend.exists(storageKey)).isFalse();
    }

    @Test
    void failedTempWriteOrRenameNeverExposesPartialTargetOrStrayTempFile() throws IOException {
        LocalMediaStorageBackend failingWriteBackend = new LocalMediaStorageBackend(properties()) {
            @Override
            protected void writeTempFile(Path tempFile, byte[] bytes) throws IOException {
                Files.write(tempFile, new byte[]{1, 2});
                throw new IOException("Simulated disk write failure");
            }
        };

        String storageKey = "ef/12/partial-test.png";
        assertThatThrownBy(() -> failingWriteBackend.writeAtomically(storageKey, new byte[]{1, 2, 3, 4}))
                .isInstanceOf(MediaStorageException.class);

        Path parent = tempDir.resolve("ef/12");
        assertThat(Files.exists(parent.resolve("partial-test.png"))).isFalse();
        try (var siblings = Files.list(parent)) {
            assertThat(siblings.count()).isZero();
        }

        LocalMediaStorageBackend failingRenameBackend = new LocalMediaStorageBackend(properties()) {
            @Override
            protected void atomicRename(Path tempFile, Path target) throws IOException {
                throw new IOException("Simulated rename failure");
            }
        };

        assertThatThrownBy(() -> failingRenameBackend.writeAtomically(storageKey, new byte[]{1, 2, 3, 4}))
                .isInstanceOf(MediaStorageException.class);

        assertThat(Files.exists(parent.resolve("partial-test.png"))).isFalse();
        try (var siblings = Files.list(parent)) {
            assertThat(siblings.count()).isZero();
        }
    }

    @Test
    void listFilesModifiedBeforeReturnsOnlyStaleRelativePaths() throws IOException {
        LocalMediaStorageBackend backend = new LocalMediaStorageBackend(properties());
        Instant now = Instant.now();

        String staleKey = "11/22/stale.png";
        String freshKey = "11/22/fresh.png";
        backend.writeAtomically(staleKey, new byte[]{1, 2});
        backend.writeAtomically(freshKey, new byte[]{3, 4});

        Files.setLastModifiedTime(tempDir.resolve(staleKey), FileTime.from(now.minus(Duration.ofHours(2))));
        Files.setLastModifiedTime(tempDir.resolve(freshKey), FileTime.from(now.minus(Duration.ofMinutes(5))));

        List<String> stale = backend.listFilesModifiedBefore(now.minus(Duration.ofHours(1)));
        assertThat(stale).containsExactly(staleKey);
    }

    @Test
    void rejectsPathTraversalStorageKeys() {
        LocalMediaStorageBackend backend = new LocalMediaStorageBackend(properties());

        assertThatThrownBy(() -> backend.writeAtomically("../escape.png", new byte[]{1}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> backend.exists("/etc/passwd"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
