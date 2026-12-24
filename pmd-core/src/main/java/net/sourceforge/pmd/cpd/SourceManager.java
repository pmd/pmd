/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.cpd;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.sourceforge.pmd.internal.util.IOUtil;
import net.sourceforge.pmd.lang.LanguageVersion;
import net.sourceforge.pmd.lang.document.Chars;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.document.FileLocation;
import net.sourceforge.pmd.lang.document.TextDocument;
import net.sourceforge.pmd.lang.document.TextFile;
import net.sourceforge.pmd.lang.document.TextRegion;
import net.sourceforge.pmd.reporting.FileNameRenderer;

/**
 * Maps {@link FileId} to {@link TextDocument}, reusing documents with
 * {@link SoftReference} if they have not been replaced yet.
 */
class SourceManager implements AutoCloseable {

    private final Map<TextFile, SoftReference<TextDocument>> files = new ConcurrentHashMap<>();
    private final Map<FileId, TextFile> fileByPathId = new HashMap<>();
    private final List<TextFile> textFiles;
    private final FileNameRenderer fileNameRenderer;

    /**
     * Creates a source manager, that uses the absolute paths as display names.
     */
    SourceManager(List<? extends TextFile> files) {
        this(files, FileId::getAbsolutePath);
    }

    SourceManager(List<? extends TextFile> files, FileNameRenderer fileNameRenderer) {
        this.fileNameRenderer = fileNameRenderer;
        textFiles = new ArrayList<>(files);
        files.forEach(f -> fileByPathId.put(f.getFileId(), f));
    }


    List<TextFile> getTextFiles() {
        return textFiles;
    }

    boolean isEmpty() {
        return textFiles.isEmpty();
    }

    private TextDocument load(TextFile file) {
        try {
            return TextDocument.create(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    TextDocument get(TextFile file) {
        TextDocument textDocument = files.computeIfAbsent(file, f -> new SoftReference<>(load(f))).get();
        if (textDocument == null) {
            // SoftReference was freed up already, recreate it
            TextDocument doc = load(file);
            files.put(file, new SoftReference<>(doc));
            return doc;
        }
        return textDocument;
    }

    int size() {
        return files.size();
    }


    @Override
    public void close() throws IOException {
        Exception exception = IOUtil.closeAll(textFiles);
        if (exception != null) {
            throw new IOException(exception);
        }
    }

    @SuppressWarnings("PMD.CloseResource")
    Chars getSlice(Mark mark) {
        TextFile textFile = fileByPathId.get(mark.getToken().getFileId());
        assert textFile != null : "No such file " + mark.getToken().getFileId();
        TextDocument doc = get(textFile);
        assert doc != null;
        FileLocation loc = mark.getLocation();
        TextRegion lineRange = doc.createLineRange(loc.getStartLine(), loc.getEndLine());
        return doc.sliceOriginalText(lineRange);
    }

    String getFileDisplayName(FileId fileId) {
        return fileNameRenderer.getDisplayName(fileId);
    }

    LanguageVersion getFileLanguageVersion(FileId fileId) {
        return fileByPathId.get(fileId).getLanguageVersion();
    }
}
