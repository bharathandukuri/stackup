package com.stackup.assessment_service.media;

import com.stackup.assessment_service.media.exception.MediaStorageException;
import com.stackup.assessment_service.media.repository.StoredFileRepository;
import com.stackup.assessment_service.media.service.MediaCleanupService;
import com.stackup.assessment_service.media.service.MediaStorageService;
import com.stackup.assessment_service.media.service.StoredFileInfo;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MediaStorageIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MediaStorageService mediaStorageService;

    @Autowired
    private MediaCleanupService mediaCleanupService;

    @Autowired
    private StoredFileRepository storedFileRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void storesDeduplicatesRefreshesLastUsedAtAndServesPublicMedia() throws Exception {
        User admin = createAdmin("media-admin@example.com");
        byte[] webpBytes = validWebp(200, 120);

        StoredFileInfo first = mediaStorageService.storeImage(webpBytes, "diagram.webp", "image/webp", admin.getId());
        assertThat(first.deduplicated()).isFalse();
        assertThat(first.contentType()).isEqualTo("image/webp");
        assertThat(first.width()).isEqualTo(200);
        assertThat(first.height()).isEqualTo(120);
        assertThat(first.storageKey()).contains(first.sha256Hash() + "-" + first.id() + ".webp");
        assertThat(first.publicUrl()).isEqualTo("/api/media/" + first.id());

        Path diskPath = Path.of(mediaProperties.storageDir(), first.storageKey());
        assertThat(Files.isRegularFile(diskPath)).isTrue();
        assertThat(Files.readAllBytes(diskPath)).isEqualTo(webpBytes);

        // Set last_used_at into the past, then re-upload same content -> deduplicated + last_used_at refreshed
        Instant oldInstant = Instant.now().minus(2, ChronoUnit.HOURS);
        jdbcTemplate.update(
                "UPDATE stored_files SET last_used_at = ? WHERE id = ?",
                Timestamp.from(oldInstant),
                first.id());

        StoredFileInfo second = mediaStorageService.storeImage(webpBytes, "renamed.webp", "image/webp", admin.getId());
        assertThat(second.deduplicated()).isTrue();
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.storageKey()).isEqualTo(first.storageKey());
        assertThat(second.lastUsedAt()).isAfter(oldInstant.plus(1, ChronoUnit.HOURS));
        assertThat(storedFileRepository.count()).isEqualTo(1L);

        // Cleanup skips the recently reused file
        assertThat(mediaCleanupService.cleanupOrphans()).isZero();
        assertThat(storedFileRepository.findById(first.id())).isPresent();
        assertThat(Files.isRegularFile(diskPath)).isTrue();

        // Public GET /media/{id} serves bytes + ETag + 304 + immutable cache
        mockMvc.perform(get("/media/{id}", first.id()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/webp"))
                .andExpect(header().string(HttpHeaders.ETAG, "\"" + first.sha256Hash() + "\""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=31536000, public, immutable"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(webpBytes));

        mockMvc.perform(get("/media/{id}", first.id())
                        .header(HttpHeaders.IF_NONE_MATCH, "\"" + first.sha256Hash() + "\""))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.ETAG, "\"" + first.sha256Hash() + "\""));
    }

    @Test
    void concurrentUploadsWithIdenticalContentDeduplicateSafely() throws Exception {
        User admin = createAdmin("media-race@example.com");
        byte[] pngBytes = validPng(120, 80);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<StoredFileInfo> uploadTask = () -> {
                ready.countDown();
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return mediaStorageService.storeImage(pngBytes, "concurrent.png", "image/png", admin.getId());
            };

            Future<StoredFileInfo> firstFuture = pool.submit(uploadTask);
            Future<StoredFileInfo> secondFuture = pool.submit(uploadTask);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            StoredFileInfo first = firstFuture.get(10, TimeUnit.SECONDS);
            StoredFileInfo second = secondFuture.get(10, TimeUnit.SECONDS);

            assertThat(first.id()).isEqualTo(second.id());
            assertThat(first.storageKey()).isEqualTo(second.storageKey());
            assertThat(List.of(first.deduplicated(), second.deduplicated()))
                    .containsExactlyInAnyOrder(false, true);
            assertThat(storedFileRepository.count()).isEqualTo(1L);
            assertThat(Files.isRegularFile(Path.of(mediaProperties.storageDir(), first.storageKey()))).isTrue();
        }
    }

    @Test
    void transactionRollbackAfterFileWriteDeletesNewlyWrittenFileButPreservesExistingDeduplicatedFile()
            throws Exception {
        User admin = createAdmin("media-rollback@example.com");
        byte[] newPng = validPng(64, 64);
        AtomicReference<Path> writtenFileRef = new AtomicReference<>();

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            StoredFileInfo stored = mediaStorageService.storeImage(newPng, "rollback.png", "image/png", admin.getId());
            Path path = Path.of(mediaProperties.storageDir(), stored.storageKey());
            assertThat(Files.isRegularFile(path)).isTrue();
            writtenFileRef.set(path);
            throw new IllegalStateException("Abort outer transaction after media write");
        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Abort outer transaction");

        assertThat(storedFileRepository.count()).isZero();
        assertThat(writtenFileRef.get()).isNotNull();
        assertThat(Files.exists(writtenFileRef.get())).isFalse();

        // Conversely, rolling back after deduplicating onto an already-committed file must NOT delete it
        byte[] committedPng = validPng(90, 90);
        StoredFileInfo committed = mediaStorageService.storeImage(committedPng, "kept.png", "image/png", admin.getId());
        Path keptPath = Path.of(mediaProperties.storageDir(), committed.storageKey());
        assertThat(Files.isRegularFile(keptPath)).isTrue();

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            StoredFileInfo reused = mediaStorageService.storeImage(committedPng, "reused.png", "image/png", admin.getId());
            assertThat(reused.deduplicated()).isTrue();
            assertThat(reused.id()).isEqualTo(committed.id());
            throw new IllegalStateException("Abort transaction that reused existing file");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(storedFileRepository.findById(committed.id())).isPresent();
        assertThat(Files.isRegularFile(keptPath)).isTrue();
    }

    @Test
    void failedPhysicalWriteRollsBackDatabaseTransaction() throws Exception {
        User admin = createAdmin("media-iofail@example.com");
        byte[] pngBytes = validPng(48, 48);
        String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pngBytes));

        // Create a regular file where the 2-char shard directory must be created, causing disk write to fail.
        Path storageRoot = Path.of(mediaProperties.storageDir());
        Files.createDirectories(storageRoot);
        Path blockingShardFile = storageRoot.resolve(sha256.substring(0, 2));
        Files.writeString(blockingShardFile, "blocker");

        try {
            assertThatThrownBy(() -> mediaStorageService.storeImage(pngBytes, "fail.png", "image/png", admin.getId()))
                    .isInstanceOf(MediaStorageException.class);
            assertThat(storedFileRepository.count()).isZero();
        } finally {
            Files.deleteIfExists(blockingShardFile);
        }
    }

    @Test
    void cleanupDeletesOldOrphanAfterCommitAndReuploadUsesNewObjectKey() {
        User admin = createAdmin("media-cleanup@example.com");
        byte[] pngBytes = validPng(110, 70);

        StoredFileInfo original = mediaStorageService.storeImage(pngBytes, "orphan.png", "image/png", admin.getId());
        Path originalPath = Path.of(mediaProperties.storageDir(), original.storageKey());
        assertThat(Files.isRegularFile(originalPath)).isTrue();

        jdbcTemplate.update(
                "UPDATE stored_files SET last_used_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(3, ChronoUnit.HOURS)),
                original.id());

        int deleted = mediaCleanupService.cleanupOrphans();
        assertThat(deleted).isEqualTo(1);
        assertThat(storedFileRepository.findById(original.id())).isEmpty();
        assertThat(Files.exists(originalPath)).isFalse();

        // Re-uploading the same image gets a fresh UUID and distinct storageKey
        StoredFileInfo reuploaded = mediaStorageService.storeImage(pngBytes, "orphan.png", "image/png", admin.getId());
        assertThat(reuploaded.deduplicated()).isFalse();
        assertThat(reuploaded.id()).isNotEqualTo(original.id());
        assertThat(reuploaded.storageKey()).isNotEqualTo(original.storageKey());
        assertThat(Files.isRegularFile(Path.of(mediaProperties.storageDir(), reuploaded.storageKey()))).isTrue();
    }

    @Test
    void uploadMatchingExistingRowWithMissingDiskFileRewritesFileToDisk() throws Exception {
        User admin = createAdmin("media-heal@example.com");
        byte[] pngBytes = validPng(150, 90);

        StoredFileInfo original = mediaStorageService.storeImage(pngBytes, "healed.png", "image/png", admin.getId());
        Path diskPath = Path.of(mediaProperties.storageDir(), original.storageKey());
        assertThat(Files.isRegularFile(diskPath)).isTrue();

        // Simulate missing physical file while DB metadata row still exists
        Files.delete(diskPath);
        assertThat(Files.exists(diskPath)).isFalse();

        StoredFileInfo reuploaded = mediaStorageService.storeImage(pngBytes, "healed-again.png", "image/png", admin.getId());
        assertThat(reuploaded.deduplicated()).isTrue();
        assertThat(reuploaded.id()).isEqualTo(original.id());
        assertThat(reuploaded.storageKey()).isEqualTo(original.storageKey());
        assertThat(Files.isRegularFile(diskPath)).isTrue();
        assertThat(Files.readAllBytes(diskPath)).isEqualTo(pngBytes);

        mockMvc.perform(get("/media/{id}", original.id()))
                .andExpect(status().isOk())
                .andExpect(content().bytes(pngBytes));
    }

    @Test
    void strayDiskSweepDryRunLeavesFilesUntouchedUntilDisabledAndIgnoresUnrecognizedFiles() throws Exception {
        User admin = createAdmin("stray-disk@example.com");
        byte[] pngBytes = validPng(100, 100);
        StoredFileInfo backed = mediaStorageService.storeImage(pngBytes, "backed.png", "image/png", admin.getId());
        Path backedPath = Path.of(mediaProperties.storageDir(), backed.storageKey());

        UUID orphanUuid = UUID.randomUUID();
        String strayKey = "ab/cd/" + "f".repeat(64) + "-" + orphanUuid + ".png";
        Path strayPath = Path.of(mediaProperties.storageDir(), strayKey);
        Files.createDirectories(strayPath.getParent());
        Files.write(strayPath, pngBytes);

        Path unrelatedPath = Path.of(mediaProperties.storageDir(), "custom-note.txt");
        Files.writeString(unrelatedPath, "keep me");

        Instant staleMtime = Instant.now().minus(3, ChronoUnit.HOURS);
        Files.setLastModifiedTime(backedPath, java.nio.file.attribute.FileTime.from(staleMtime));
        Files.setLastModifiedTime(strayPath, java.nio.file.attribute.FileTime.from(staleMtime));
        Files.setLastModifiedTime(unrelatedPath, java.nio.file.attribute.FileTime.from(staleMtime));

        // Default config has strayFileCleanupDryRun = true -> detects stray candidate without deleting it
        assertThat(mediaProperties.strayFileCleanupDryRun()).isTrue();
        var dryResult = mediaCleanupService.cleanupStrayFilesBefore(Instant.now().minus(1, ChronoUnit.HOURS));
        assertThat(dryResult.dryRun()).isTrue();
        assertThat(dryResult.candidateCount()).isEqualTo(1);
        assertThat(dryResult.deletedCount()).isZero();
        assertThat(Files.isRegularFile(strayPath)).isTrue();
        assertThat(Files.isRegularFile(backedPath)).isTrue();
        assertThat(Files.isRegularFile(unrelatedPath)).isTrue();

        // Active mode (dryRun = false) deletes ONLY matching unbacked stray file, preserving DB-backed & unrelated files
        com.stackup.assessment_service.media.config.MediaProperties activeProps =
                new com.stackup.assessment_service.media.config.MediaProperties(
                        mediaProperties.storageDir(),
                        mediaProperties.publicUrlPrefix(),
                        mediaProperties.maxFileSize(),
                        mediaProperties.maxImageWidth(),
                        mediaProperties.maxImageHeight(),
                        mediaProperties.maxImagePixels(),
                        mediaProperties.orphanGracePeriod(),
                        mediaProperties.cleanupCron(),
                        false);
        com.stackup.assessment_service.media.service.MediaCleanupService activeCleanupService =
                new com.stackup.assessment_service.media.service.MediaCleanupService(
                        storedFileRepository,
                        new com.stackup.assessment_service.media.service.LocalMediaStorageBackend(activeProps),
                        List.of(id -> false),
                        activeProps,
                        transactionTemplate.getTransactionManager());
        var activeResult = activeCleanupService.cleanupStrayFilesBefore(Instant.now().minus(1, ChronoUnit.HOURS));
        assertThat(activeResult.dryRun()).isFalse();
        assertThat(activeResult.candidateCount()).isEqualTo(1);
        assertThat(activeResult.deletedCount()).isEqualTo(1);
        assertThat(Files.exists(strayPath)).isFalse();
        assertThat(Files.isRegularFile(backedPath)).isTrue();
        assertThat(Files.isRegularFile(unrelatedPath)).isTrue();
    }

    private User createAdmin(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setFullName("Media Admin");
        user.setRole(Role.ADMIN);
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setEmailVerifiedAt(Instant.now());
        return userRepository.saveAndFlush(user);
    }

    private static byte[] validPng(int width, int height) {
        return new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D,
                'I', 'H', 'D', 'R',
                (byte) (width >>> 24), (byte) (width >>> 16), (byte) (width >>> 8), (byte) width,
                (byte) (height >>> 24), (byte) (height >>> 16), (byte) (height >>> 8), (byte) height,
                8, 2, 0, 0, 0
        };
    }

    private static byte[] validWebp(int width, int height) {
        int wMinus1 = width - 1;
        int hMinus1 = height - 1;
        return new byte[]{
                'R', 'I', 'F', 'F', 22, 0, 0, 0, 'W', 'E', 'B', 'P',
                'V', 'P', '8', 'X', 10, 0, 0, 0,
                0x00, 0x00, 0x00, 0x00,
                (byte) (wMinus1 & 0xFF), (byte) ((wMinus1 >>> 8) & 0xFF), (byte) ((wMinus1 >>> 16) & 0xFF),
                (byte) (hMinus1 & 0xFF), (byte) ((hMinus1 >>> 8) & 0xFF), (byte) ((hMinus1 >>> 16) & 0xFF)
        };
    }
}
