package com.stackup.assessment_service.mcq.service;

import com.stackup.assessment_service.media.config.MediaProperties;
import com.stackup.assessment_service.media.service.MediaStorageService;
import com.stackup.assessment_service.media.service.StoredFileInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.unit.DataSize;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MarkdownMediaServiceTest {

    @Mock
    private MediaStorageService mediaStorageService;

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
    void extractsAndRewritesMarkdownAndHtmlImgsWhileIgnoringCodeBlocksAndNonImgAttrs() {
        MarkdownMediaService service = new MarkdownMediaService(mediaStorageService, mediaProperties);

        UUID existingId = UUID.randomUUID();
        UUID uploadedId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        when(mediaStorageService.findExistingFileIds(Set.of(existingId))).thenReturn(Set.of(existingId));
        MockMultipartFile uploadPart = new MockMultipartFile(
                "images",
                "diagram.png",
                "image/png",
                new byte[]{1, 2, 3, 4});

        when(mediaStorageService.storeImage(uploadPart, actorId)).thenReturn(new StoredFileInfo(
                uploadedId,
                "a".repeat(64),
                "aa/aa/" + "a".repeat(64) + "-" + uploadedId + ".png",
                "image/png",
                4L,
                "diagram.png",
                10,
                10,
                Instant.now(),
                Instant.now(),
                false,
                "/api/media/" + uploadedId));

        String markdown = """
                Question with math $a^2 + b^2 = c^2$ and external ![ext](https://cdn.example.com/e.png).

                Upload MD: ![chart](upload://diag) and reuse <img src="upload://diag" alt="copy">!

                Existing URL: <img src='/api/media/%s' width="120" /> and [doc link](file:%s) and <a href="file:%s">link</a>.

                Non-src attrs ignored: <img srcset="file:bad" src="https://example.com/ok.png"><source src="file:bad">

                Inline code ignored: `![c](upload://ignored)` and `<img src="file:not-a-uuid">`.

                ```markdown
                ![fenced](upload://ignored)
                <img src="file:also-ignored">
                ```

                <pre>
                  <img src="upload://ignored-in-pre">
                </pre>
                """.formatted(existingId, existingId, existingId);

        MarkdownMediaService.ProcessedMarkdownResult result = service.processForStorage(
                List.of(markdown),
                List.of(uploadPart),
                Map.of("diag", "diagram.png"),
                actorId);

        verify(mediaStorageService, times(1)).storeImage(uploadPart, actorId);
        verify(mediaStorageService).touchLastUsedAt(Set.of(existingId));

        String stored = result.rewrittenFields().getFirst();
        assertThat(result.referencedFileIds()).containsExactlyInAnyOrder(existingId, uploadedId);
        assertThat(stored).contains("![chart](file:" + uploadedId + ")");
        assertThat(stored).contains("<img src=\"file:" + uploadedId + "\" alt=\"copy\">");
        assertThat(stored).contains("<img src='file:" + existingId + "' width=\"120\" />");
        assertThat(stored).contains("https://cdn.example.com/e.png");
        assertThat(stored).contains("$a^2 + b^2 = c^2$");
        assertThat(stored).contains("`![c](upload://ignored)`");
        assertThat(stored).contains("<img src=\"file:also-ignored\">");
        assertThat(stored).contains("<img src=\"upload://ignored-in-pre\">");

        String expanded = service.expandForResponse(stored);
        assertThat(expanded).contains("![chart](/api/media/" + uploadedId + ")");
        assertThat(expanded).contains("<img src=\"/api/media/" + uploadedId + "\" alt=\"copy\">");
        assertThat(expanded).contains("<img src='/api/media/" + existingId + "' width=\"120\" />");
        assertThat(expanded).contains("`![c](upload://ignored)`");
        assertThat(expanded).contains("<img src=\"file:also-ignored\">");
        assertThat(expanded).contains("[doc link](file:" + existingId + ")");
    }

    @Test
    void rejectsMissingFileIdMissingUploadPartAndUnreferencedUploadBeforeStoring() {
        MarkdownMediaService service = new MarkdownMediaService(mediaStorageService, mediaProperties);
        UUID missingId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        when(mediaStorageService.findExistingFileIds(Set.of(missingId))).thenReturn(Set.of());

        assertThatThrownBy(() -> service.processForStorage(
                List.of("![missing](file:" + missingId + ")"),
                List.of(),
                Map.of(),
                actorId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not exist");

        assertThatThrownBy(() -> service.processForStorage(
                List.of("<img src=\"upload://missing\">"),
                List.of(),
                Map.of(),
                actorId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Missing uploaded image");

        MockMultipartFile unusedPart = new MockMultipartFile(
                "images",
                "unused.png",
                "image/png",
                new byte[]{1, 2});
        assertThatThrownBy(() -> service.processForStorage(
                List.of("Plain text question"),
                List.of(unusedPart),
                Map.of(),
                actorId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unreferenced uploaded image");

        verify(mediaStorageService, never()).storeImage(any(org.springframework.web.multipart.MultipartFile.class), eq(actorId));
    }

    @Test
    void rewritingPreservesRestOfTextByteIdenticallyAcrossComplexMarkdownCrlfAndNonAscii() {
        MarkdownMediaService service = new MarkdownMediaService(mediaStorageService, mediaProperties);

        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        MockMultipartFile file1 = new MockMultipartFile("images", "img1.png", "image/png", new byte[]{1, 2});
        MockMultipartFile file2 = new MockMultipartFile("images", "img2.webp", "image/webp", new byte[]{3, 4});

        when(mediaStorageService.storeImage(file1, actorId)).thenReturn(new StoredFileInfo(
                id1, "a".repeat(64), "aa/aa/1.png", "image/png", 2L, "img1.png",
                10, 10, Instant.now(), Instant.now(), false, "/api/media/" + id1));
        when(mediaStorageService.storeImage(file2, actorId)).thenReturn(new StoredFileInfo(
                id2, "b".repeat(64), "bb/bb/2.webp", "image/webp", 2L, "img2.webp",
                20, 20, Instant.now(), Instant.now(), false, "/api/media/" + id2));

        String template = String.join("\r\n",
                "Title with non-ASCII: 日本語 • Ω≈ç√∫ • naïve café — ₹500",
                "",
                "Same image twice: ![first](%s) and <img src=\"%s\" alt=\"second\">.",
                "",
                "Reference image: ![ref diagram][diagRef]",
                "",
                "- List item ![bullet](%s)",
                "  1. Nested item <img src='%s' width='80'/>",
                "",
                "| Col A | Col B |",
                "| --- | --- |",
                "| ![t1](%s) | <img src=\"%s\"> |",
                "",
                "Inline code untouched: `![inline](upload://fake)` and `<img src=\"upload://fake2\">`.",
                "",
                "```markdown",
                "![fenced](upload://fake)",
                "<img src=\"file:not-a-uuid\">",
                "```",
                "",
                "[diagRef]: %s",
                "");

        String input = template.formatted(
                "upload://img1",
                "upload://img1",
                "upload://img1",
                "upload://img2",
                "upload://img1",
                "upload://img2",
                "upload://img2");

        String expectedStored = template.formatted(
                "file:" + id1,
                "file:" + id1,
                "file:" + id1,
                "file:" + id2,
                "file:" + id1,
                "file:" + id2,
                "file:" + id2);

        String expectedExpanded = template.formatted(
                "/api/media/" + id1,
                "/api/media/" + id1,
                "/api/media/" + id1,
                "/api/media/" + id2,
                "/api/media/" + id1,
                "/api/media/" + id2,
                "/api/media/" + id2);

        MarkdownMediaService.ProcessedMarkdownResult result = service.processForStorage(
                List.of(input),
                List.of(file1, file2),
                Map.of("img1", "img1.png", "img2", "img2.webp"),
                actorId);

        String actualStored = result.rewrittenFields().getFirst();
        assertThat(actualStored.getBytes(StandardCharsets.UTF_8))
                .isEqualTo(expectedStored.getBytes(StandardCharsets.UTF_8));

        String actualExpanded = service.expandForResponse(actualStored);
        assertThat(actualExpanded.getBytes(StandardCharsets.UTF_8))
                .isEqualTo(expectedExpanded.getBytes(StandardCharsets.UTF_8));
    }
}
