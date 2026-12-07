/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.renderers.internal.sarif;

import java.io.File;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Paths;

import net.sourceforge.pmd.lang.document.FileId;

/**
 * Converts file names into URIs suitable for {@link SarifLog.ArtifactLocation#getUri()}.
 * Shared between the PMD and the CPD SARIF renderers.
 */
public final class SarifFileUris {

    private SarifFileUris() {
        // utility class
    }

    /**
     * Determines the URI of a file. If the display name is an absolute path,
     * the absolute file URI of the file is used. Otherwise, the display name
     * is converted into a relative URI.
     *
     * @param fileId      the file
     * @param displayName the display name of the file, as it would be reported
     */
    public static String determineFileUri(FileId fileId, String displayName) {
        if (Paths.get(displayName).isAbsolute()) {
            return fileId.getUriString();
        }
        return convertToUri(displayName);
    }

    /**
     * Converts a relative file name into a relative URI reference.
     */
    public static String convertToUri(String fileName) {
        String uriPath = fileName.replace(File.separatorChar, '/');
        // A colon in the first segment would otherwise be interpreted as a URI scheme.
        int colon = uriPath.indexOf(':');
        int slash = uriPath.indexOf('/');
        if (colon >= 0 && (slash < 0 || colon < slash)) {
            uriPath = "./" + uriPath;
        }
        try {
            return new URI(null, null, uriPath, null).toASCIIString();
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Invalid file name: " + fileName, e);
        }
    }
}
