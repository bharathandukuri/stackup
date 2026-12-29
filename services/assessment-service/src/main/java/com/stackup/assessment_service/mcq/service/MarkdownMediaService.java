package com.stackup.assessment_service.mcq.service;

import com.stackup.assessment_service.media.config.MediaProperties;
import com.stackup.assessment_service.media.service.MediaStorageService;
import com.stackup.assessment_service.media.service.StoredFileInfo;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Block;
import org.commonmark.node.Code;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.LinkReferenceDefinition;
import org.commonmark.node.Node;
import org.commonmark.node.SourceSpan;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Range;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class MarkdownMediaService {

    private static final String UPLOAD_PREFIX = "upload://";
    private static final String FILE_PREFIX = "file:";

    private final Parser markdownParser;
    private final MediaStorageService mediaStorageService;
    private final MediaProperties mediaProperties;

    public MarkdownMediaService(
            MediaStorageService mediaStorageService,
            MediaProperties mediaProperties) {
        this.markdownParser = Parser.builder()
                .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
                .build();
        this.mediaStorageService = mediaStorageService;
        this.mediaProperties = mediaProperties;
    }

    public ProcessedMarkdownResult processForStorage(
            List<String> fields,
            List<MultipartFile> uploadedImages,
            Map<String, String> mediaManifest,
            UUID actorUserId) {
        List<List<ImageReference>> refsPerField = fields.stream()
                .map(this::extractImageReferencesWithOriginalOffsets)
                .toList();

        Map<String, MultipartFile> availableUploads = indexUploadedFiles(uploadedImages);
        Map<String, String> manifest = mediaManifest == null ? Map.of() : mediaManifest;

        Set<String> requiredUploadKeys = new LinkedHashSet<>();
        Set<String> usedPartNames = new LinkedHashSet<>();
        Set<UUID> existingFileIdsToVerify = new LinkedHashSet<>();
        String publicUrlPrefixWithSlash = normalizedPublicUrlPrefixWithSlash();

        for (List<ImageReference> refs : refsPerField) {
            for (ImageReference ref : refs) {
                String url = ref.url().trim();
                if (url.startsWith(UPLOAD_PREFIX)) {
                    String key = url.substring(UPLOAD_PREFIX.length()).trim();
                    if (key.isEmpty()) {
                        throw new IllegalArgumentException("Upload image placeholder cannot be empty");
                    }
                    String targetFilename = manifest.getOrDefault(key, key);
                    if (!availableUploads.containsKey(targetFilename)) {
                        throw new IllegalArgumentException("Missing uploaded image file for key: " + key);
                    }
                    requiredUploadKeys.add(key);
                    usedPartNames.add(targetFilename);
                } else if (url.startsWith(FILE_PREFIX)) {
                    UUID existingId = parseUuidStrict(url.substring(FILE_PREFIX.length()), url);
                    existingFileIdsToVerify.add(existingId);
                } else if (url.startsWith(publicUrlPrefixWithSlash)) {
                    UUID existingId = parseUuidStrict(
                            url.substring(publicUrlPrefixWithSlash.length()), url);
                    existingFileIdsToVerify.add(existingId);
                }
            }
        }

        // Reject dangling uploaded images or unused manifest mappings before writing anything to disk or DB.
        for (String manifestKey : manifest.keySet()) {
            if (!requiredUploadKeys.contains(manifestKey)) {
                throw new IllegalArgumentException("Unreferenced mediaManifest entry: " + manifestKey);
            }
        }
        for (String uploadedName : availableUploads.keySet()) {
            if (!usedPartNames.contains(uploadedName)) {
                throw new IllegalArgumentException("Unreferenced uploaded image file: " + uploadedName);
            }
        }

        if (!existingFileIdsToVerify.isEmpty()) {
            Set<UUID> persistedIds = mediaStorageService.findExistingFileIds(existingFileIdsToVerify);
            for (UUID requiredId : existingFileIdsToVerify) {
                if (!persistedIds.contains(requiredId)) {
                    throw new IllegalArgumentException("Referenced media file does not exist: " + requiredId);
                }
            }
        }

        Map<String, StoredFileInfo> storedByUploadKey = new LinkedHashMap<>();
        for (String uploadKey : requiredUploadKeys) {
            String filename = manifest.getOrDefault(uploadKey, uploadKey);
            MultipartFile part = availableUploads.get(filename);
            StoredFileInfo stored = mediaStorageService.storeImage(part, actorUserId);
            storedByUploadKey.put(uploadKey, stored);
        }

        if (!existingFileIdsToVerify.isEmpty()) {
            mediaStorageService.touchLastUsedAt(existingFileIdsToVerify);
        }

        Set<UUID> allReferencedFileIds = new LinkedHashSet<>(existingFileIdsToVerify);
        storedByUploadKey.values().forEach(info -> allReferencedFileIds.add(info.id()));

        List<String> rewrittenFields = new ArrayList<>(fields.size());
        for (int i = 0; i < fields.size(); i++) {
            String field = fields.get(i);
            List<ImageReference> refs = refsPerField.get(i);
            if (field == null || refs.isEmpty()) {
                rewrittenFields.add(field);
                continue;
            }
            List<TextReplacement> replacements = new ArrayList<>();
            for (ImageReference ref : refs) {
                String url = ref.url().trim();
                if (url.startsWith(UPLOAD_PREFIX)) {
                    String key = url.substring(UPLOAD_PREFIX.length()).trim();
                    StoredFileInfo info = storedByUploadKey.get(key);
                    replacements.add(new TextReplacement(ref.startOffset(), ref.endOffset(), FILE_PREFIX + info.id()));
                } else if (url.startsWith(publicUrlPrefixWithSlash)) {
                    UUID existingId = parseUuidStrict(
                            url.substring(publicUrlPrefixWithSlash.length()), url);
                    replacements.add(new TextReplacement(ref.startOffset(), ref.endOffset(), FILE_PREFIX + existingId));
                }
            }
            rewrittenFields.add(applyReplacements(field, replacements));
        }

        return new ProcessedMarkdownResult(rewrittenFields, allReferencedFileIds);
    }

    public Set<UUID> extractExistingFileIds(List<String> fields) {
        if (fields == null || fields.isEmpty()) {
            return Set.of();
        }
        String publicUrlPrefixWithSlash = normalizedPublicUrlPrefixWithSlash();
        Set<UUID> existingIds = new LinkedHashSet<>();
        for (String field : fields) {
            for (ImageReference ref : extractImageReferencesWithOriginalOffsets(field)) {
                String url = ref.url().trim();
                if (url.startsWith(FILE_PREFIX)) {
                    existingIds.add(parseUuidStrict(url.substring(FILE_PREFIX.length()), url));
                } else if (url.startsWith(publicUrlPrefixWithSlash)) {
                    existingIds.add(parseUuidStrict(
                            url.substring(publicUrlPrefixWithSlash.length()), url));
                }
            }
        }
        return existingIds;
    }

    public Set<UUID> extractReferencedFileIds(List<String> canonicalFields) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (String field : canonicalFields) {
            for (ImageReference ref : extractImageReferencesWithOriginalOffsets(field)) {
                String url = ref.url().trim();
                if (url.startsWith(FILE_PREFIX)) {
                    ids.add(parseUuidStrict(url.substring(FILE_PREFIX.length()), url));
                }
            }
        }
        return ids;
    }

    public String expandForResponse(String canonicalMarkdown) {
        if (canonicalMarkdown == null || canonicalMarkdown.isBlank()) {
            return canonicalMarkdown;
        }
        List<ImageReference> refs = extractImageReferencesWithOriginalOffsets(canonicalMarkdown);
        if (refs.isEmpty()) {
            return canonicalMarkdown;
        }

        List<TextReplacement> replacements = new ArrayList<>();
        for (ImageReference ref : refs) {
            String url = ref.url().trim();
            if (url.startsWith(FILE_PREFIX)) {
                UUID fileId = parseUuidStrict(url.substring(FILE_PREFIX.length()), url);
                replacements.add(new TextReplacement(
                        ref.startOffset(),
                        ref.endOffset(),
                        mediaProperties.buildPublicUrl(fileId)));
            }
        }
        return applyReplacements(canonicalMarkdown, replacements);
    }

    private List<ImageReference> extractImageReferencesWithOriginalOffsets(String original) {
        if (original == null || original.isEmpty()) {
            return List.of();
        }
        NormalizedText normalized = normalizeWithOffsetMap(original);
        List<ImageReference> refs = extractImageReferences(normalized.text());
        if (normalized.origOffsets() == null || refs.isEmpty()) {
            return refs;
        }
        return refs.stream()
                .map(ref -> new ImageReference(
                        normalized.toOriginal(ref.startOffset()),
                        normalized.toOriginal(ref.endOffset()),
                        ref.url()))
                .toList();
    }

    List<ImageReference> extractImageReferences(String markdown) {
        if (markdown == null || markdown.isEmpty()) {
            return List.of();
        }
        Node document = markdownParser.parse(markdown);
        List<ImageReference> collected = new ArrayList<>();
        Set<String> imageReferencedLabels = new LinkedHashSet<>();
        Map<String, LinkReferenceDefinition> referenceDefinitions = new HashMap<>();

        document.accept(new AbstractVisitor() {
            private int inlineHtmlCodeDepth = 0;

            @Override
            public void visit(FencedCodeBlock fencedCodeBlock) {
                // Deliberately ignored: fenced code blocks must not contribute image references.
            }

            @Override
            public void visit(IndentedCodeBlock indentedCodeBlock) {
                // Deliberately ignored: indented code blocks must not contribute image references.
            }

            @Override
            public void visit(Code code) {
                // Deliberately ignored: inline code spans must not contribute image references.
            }

            @Override
            public void visit(LinkReferenceDefinition def) {
                if (def.getLabel() != null) {
                    referenceDefinitions.putIfAbsent(normalizeReferenceLabel(def.getLabel()), def);
                }
            }

            @Override
            public void visit(Image image) {
                ImageDestinationSpan inlineSpan = locateInlineImageDestination(markdown, image);
                if (inlineSpan != null) {
                    collected.add(new ImageReference(inlineSpan.start(), inlineSpan.end(), inlineSpan.url()));
                } else {
                    String refLabel = locateImageReferenceLabel(markdown, image);
                    if (refLabel != null) {
                        imageReferencedLabels.add(normalizeReferenceLabel(refLabel));
                    }
                }
                visitChildren(image);
            }

            @Override
            public void visit(HtmlBlock htmlBlock) {
                inlineHtmlCodeDepth = 0;
                List<SourceSpan> spans = htmlBlock.getSourceSpans();
                if (spans.isEmpty()) {
                    return;
                }
                int start = spans.getFirst().getInputIndex();
                int end = Math.min(markdown.length(), spans.getLast().getInputIndex() + spans.getLast().getLength());
                if (start < 0 || start >= end) {
                    return;
                }
                String fragment = markdown.substring(start, end);
                extractHtmlImgSources(fragment, start, collected);
            }

            @Override
            public void visit(HtmlInline htmlInline) {
                List<SourceSpan> spans = htmlInline.getSourceSpans();
                if (spans.isEmpty()) {
                    return;
                }
                int start = spans.getFirst().getInputIndex();
                int end = Math.min(markdown.length(), spans.getLast().getInputIndex() + spans.getLast().getLength());
                if (start < 0 || start >= end) {
                    return;
                }
                String fragment = markdown.substring(start, end);
                inlineHtmlCodeDepth = updateInlineCodeDepthAndInspectImg(fragment, start, inlineHtmlCodeDepth, collected);
            }

            @Override
            protected void visitChildren(Node parent) {
                if (parent instanceof Block) {
                    inlineHtmlCodeDepth = 0;
                }
                super.visitChildren(parent);
                if (parent instanceof Block) {
                    inlineHtmlCodeDepth = 0;
                }
            }
        });

        for (String label : imageReferencedLabels) {
            LinkReferenceDefinition def = referenceDefinitions.get(label);
            if (def != null) {
                ImageDestinationSpan defSpan = locateLinkReferenceDefinitionDestination(markdown, def);
                if (defSpan != null) {
                    collected.add(new ImageReference(defSpan.start(), defSpan.end(), defSpan.url()));
                }
            }
        }

        // Deduplicate identical source spans if nested structures emit the same offset pair
        Map<Long, ImageReference> uniqueBySpan = new LinkedHashMap<>();
        for (ImageReference ref : collected) {
            long key = (((long) ref.startOffset()) << 32) | (ref.endOffset() & 0xFFFFFFFFL);
            uniqueBySpan.putIfAbsent(key, ref);
        }
        return List.copyOf(uniqueBySpan.values());
    }

    private void extractHtmlImgSources(String fragment, int baseOffset, List<ImageReference> out) {
        org.jsoup.parser.Parser htmlParser = org.jsoup.parser.Parser.htmlParser().setTrackPosition(true);
        Document shell = Document.createShell("");
        List<org.jsoup.nodes.Node> nodes = htmlParser.parseFragmentInput(fragment, shell.body(), "");
        Element wrapper = shell.body();
        wrapper.insertChildren(0, nodes);

        Elements imgs = wrapper.select("img[src]");
        for (Element img : imgs) {
            if (img.closest("pre, code") != null) {
                continue;
            }
            addTrackedImgSrcAttribute(img, fragment, baseOffset, out);
        }
    }

    private int updateInlineCodeDepthAndInspectImg(
            String fragment,
            int baseOffset,
            int currentDepth,
            List<ImageReference> out) {
        String trimmedLower = fragment.trim().toLowerCase(Locale.ROOT);
        if (trimmedLower.startsWith("</pre") || trimmedLower.startsWith("</code")) {
            return Math.max(0, currentDepth - 1);
        }

        org.jsoup.parser.Parser htmlParser = org.jsoup.parser.Parser.htmlParser().setTrackPosition(true);
        Document shell = Document.createShell("");
        List<org.jsoup.nodes.Node> nodes = htmlParser.parseFragmentInput(fragment, shell.body(), "");
        int nextDepth = currentDepth;
        boolean selfClosing = trimmedLower.endsWith("/>");

        for (org.jsoup.nodes.Node node : nodes) {
            if (node instanceof Element el) {
                String tag = el.normalName();
                if (("pre".equals(tag) || "code".equals(tag)) && !selfClosing) {
                    nextDepth++;
                    continue;
                }
                if (nextDepth == 0 && "img".equals(tag) && el.hasAttr("src")) {
                    addTrackedImgSrcAttribute(el, fragment, baseOffset, out);
                }
            }
        }
        return nextDepth;
    }

    private void addTrackedImgSrcAttribute(
            Element img,
            String fragment,
            int baseOffset,
            List<ImageReference> out) {
        Attribute srcAttr = img.attribute("src");
        if (srcAttr == null) {
            return;
        }
        Range valueRange = srcAttr.sourceRange().valueRange();
        if (!valueRange.isTracked()) {
            return;
        }
        int start = valueRange.startPos();
        int end = valueRange.endPos();
        if (start < 0 || end > fragment.length() || start >= end) {
            return;
        }
        if (end - start >= 2) {
            char first = fragment.charAt(start);
            char last = fragment.charAt(end - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                start++;
                end--;
            }
        }
        if (start >= end) {
            return;
        }
        out.add(new ImageReference(baseOffset + start, baseOffset + end, srcAttr.getValue()));
    }

    private static ImageDestinationSpan locateInlineImageDestination(String markdown, Image image) {
        List<SourceSpan> spans = image.getSourceSpans();
        if (spans.isEmpty()) {
            return null;
        }
        int spanStart = spans.getFirst().getInputIndex();
        int spanEnd = Math.min(markdown.length(), spans.getLast().getInputIndex() + spans.getLast().getLength());
        if (spanStart < 0 || spanStart + 2 >= spanEnd || markdown.charAt(spanStart) != '!') {
            return null;
        }

        int altClose = skipBracketedText(markdown, spanStart + 1, spanEnd);
        if (altClose < 0 || altClose + 1 >= spanEnd || markdown.charAt(altClose + 1) != '(') {
            return null;
        }

        int cursor = skipAsciiWhitespace(markdown, altClose + 2, spanEnd);
        if (cursor >= spanEnd) {
            return null;
        }

        if (markdown.charAt(cursor) == '<') {
            int destStart = cursor + 1;
            int destEnd = destStart;
            while (destEnd < spanEnd) {
                char c = markdown.charAt(destEnd);
                if (c == '\\' && destEnd + 1 < spanEnd) {
                    destEnd += 2;
                    continue;
                }
                if (c == '>') {
                    return new ImageDestinationSpan(destStart, destEnd, image.getDestination());
                }
                destEnd++;
            }
            return null;
        }

        int destStart = cursor;
        int destEnd = destStart;
        int parenDepth = 0;
        while (destEnd < spanEnd) {
            char c = markdown.charAt(destEnd);
            if (c == '\\' && destEnd + 1 < spanEnd) {
                destEnd += 2;
                continue;
            }
            if (c == '(') {
                parenDepth++;
            } else if (c == ')') {
                if (parenDepth == 0) {
                    break;
                }
                parenDepth--;
            } else if (Character.isWhitespace(c)) {
                break;
            }
            destEnd++;
        }
        if (destEnd <= destStart) {
            return null;
        }
        return new ImageDestinationSpan(destStart, destEnd, image.getDestination());
    }

    private static String locateImageReferenceLabel(String markdown, Image image) {
        List<SourceSpan> spans = image.getSourceSpans();
        if (spans.isEmpty()) {
            return null;
        }
        int spanStart = spans.getFirst().getInputIndex();
        int spanEnd = Math.min(markdown.length(), spans.getLast().getInputIndex() + spans.getLast().getLength());
        if (spanStart < 0 || spanStart + 2 >= spanEnd || markdown.charAt(spanStart) != '!') {
            return null;
        }
        int altClose = skipBracketedText(markdown, spanStart + 1, spanEnd);
        if (altClose < 0) {
            return null;
        }
        if (altClose + 1 < spanEnd && markdown.charAt(altClose + 1) == '[') {
            int refClose = skipBracketedText(markdown, altClose + 1, spanEnd);
            if (refClose > altClose + 2) {
                return markdown.substring(altClose + 2, refClose);
            }
        }
        return markdown.substring(spanStart + 2, altClose);
    }

    private static ImageDestinationSpan locateLinkReferenceDefinitionDestination(
            String markdown,
            LinkReferenceDefinition def) {
        List<SourceSpan> spans = def.getSourceSpans();
        if (spans.isEmpty()) {
            return null;
        }
        int spanStart = spans.getFirst().getInputIndex();
        int spanEnd = Math.min(markdown.length(), spans.getLast().getInputIndex() + spans.getLast().getLength());
        if (spanStart < 0 || spanStart >= spanEnd) {
            return null;
        }
        int openBracket = markdown.indexOf('[', spanStart);
        if (openBracket < 0 || openBracket >= spanEnd) {
            return null;
        }
        int closeBracket = skipBracketedText(markdown, openBracket, spanEnd);
        if (closeBracket < 0 || closeBracket + 1 >= spanEnd || markdown.charAt(closeBracket + 1) != ':') {
            return null;
        }
        int cursor = skipAsciiWhitespace(markdown, closeBracket + 2, spanEnd);
        if (cursor >= spanEnd) {
            return null;
        }
        if (markdown.charAt(cursor) == '<') {
            int destStart = cursor + 1;
            int destEnd = destStart;
            while (destEnd < spanEnd && markdown.charAt(destEnd) != '>') {
                if (markdown.charAt(destEnd) == '\\' && destEnd + 1 < spanEnd) {
                    destEnd += 2;
                    continue;
                }
                destEnd++;
            }
            return destEnd < spanEnd ? new ImageDestinationSpan(destStart, destEnd, def.getDestination()) : null;
        }
        int destStart = cursor;
        int destEnd = destStart;
        while (destEnd < spanEnd && !Character.isWhitespace(markdown.charAt(destEnd))) {
            destEnd++;
        }
        return destEnd > destStart ? new ImageDestinationSpan(destStart, destEnd, def.getDestination()) : null;
    }

    private static int skipBracketedText(String text, int openBracketIndex, int limit) {
        if (openBracketIndex >= limit || text.charAt(openBracketIndex) != '[') {
            return -1;
        }
        int depth = 1;
        int i = openBracketIndex + 1;
        while (i < limit) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < limit) {
                i += 2;
                continue;
            }
            if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
            i++;
        }
        return -1;
    }

    private static int skipAsciiWhitespace(String text, int start, int limit) {
        int i = start;
        while (i < limit && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i;
    }

    private static String normalizeReferenceLabel(String label) {
        return label.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private Map<String, MultipartFile> indexUploadedFiles(List<MultipartFile> uploadedImages) {
        Map<String, MultipartFile> byFilename = new LinkedHashMap<>();
        if (uploadedImages == null) {
            return byFilename;
        }
        for (MultipartFile file : uploadedImages) {
            if (file == null) {
                continue;
            }
            String filename = file.getOriginalFilename();
            if (filename == null || filename.isBlank()) {
                throw new IllegalArgumentException("Each uploaded image part must include an original filename");
            }
            if (byFilename.containsKey(filename)) {
                throw new IllegalArgumentException("Duplicate uploaded image filename: " + filename);
            }
            byFilename.put(filename, file);
        }
        return byFilename;
    }

    private String normalizedPublicUrlPrefixWithSlash() {
        String prefix = mediaProperties.publicUrlPrefix();
        if (prefix.endsWith("/")) {
            return prefix;
        }
        return prefix + "/";
    }

    private static UUID parseUuidStrict(String rawId, String originalUrl) {
        if (rawId == null || rawId.isBlank()) {
            throw new IllegalArgumentException("Invalid media reference: " + originalUrl);
        }
        try {
            return UUID.fromString(rawId.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid media file UUID in reference: " + originalUrl, ex);
        }
    }

    private static String applyReplacements(String original, List<TextReplacement> replacements) {
        if (replacements.isEmpty()) {
            return original;
        }
        List<TextReplacement> sorted = replacements.stream()
                .sorted(Comparator.comparingInt(TextReplacement::startOffset).reversed())
                .toList();
        StringBuilder sb = new StringBuilder(original);
        int lastStart = Integer.MAX_VALUE;
        for (TextReplacement rep : sorted) {
            if (rep.endOffset() > lastStart) {
                continue;
            }
            sb.replace(rep.startOffset(), rep.endOffset(), rep.replacement());
            lastStart = rep.startOffset();
        }
        return sb.toString();
    }

    private static NormalizedText normalizeWithOffsetMap(String original) {
        if (original == null || original.indexOf('\r') < 0) {
            return new NormalizedText(original, null);
        }
        int len = original.length();
        StringBuilder sb = new StringBuilder(len);
        int[] origOffsets = new int[len + 1];
        int normIdx = 0;
        for (int i = 0; i < len; i++) {
            char c = original.charAt(i);
            if (c == '\r') {
                origOffsets[normIdx++] = i;
                sb.append('\n');
                if (i + 1 < len && original.charAt(i + 1) == '\n') {
                    i++;
                }
            } else {
                origOffsets[normIdx++] = i;
                sb.append(c);
            }
        }
        origOffsets[normIdx] = len;
        return new NormalizedText(sb.toString(), origOffsets);
    }

    private record NormalizedText(String text, int[] origOffsets) {
        int toOriginal(int normalizedOffset) {
            if (origOffsets == null) {
                return normalizedOffset;
            }
            int clamped = Math.max(0, Math.min(normalizedOffset, origOffsets.length - 1));
            return origOffsets[clamped];
        }
    }

    public record ProcessedMarkdownResult(
            List<String> rewrittenFields,
            Set<UUID> referencedFileIds
    ) {
    }

    record ImageReference(int startOffset, int endOffset, String url) {
    }

    private record ImageDestinationSpan(int start, int end, String url) {
    }

    private record TextReplacement(int startOffset, int endOffset, String replacement) {
    }
}
