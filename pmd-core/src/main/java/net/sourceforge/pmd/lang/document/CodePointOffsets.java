/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.document;

import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Converts code point offsets into char (UTF-16) offsets for a document.
 * Some parsers (ANTLR, Rhino) report positions as code point indexes,
 * while {@link TextDocument} offsets are char indexes. The two only
 * differ after a supplementary character (eg most emoji), which is one
 * code point but two chars.
 *
 * <p>The code point positions of supplementary characters are computed
 * once per document and cached, so converting an offset is a binary
 * search instead of a scan from the start of the document.
 */
final class CodePointOffsets {

    private static final Map<TextDocument, int[]> SUPPLEMENTARY_POSITIONS = new WeakHashMap<>();

    private CodePointOffsets() {
    }

    static int charOffset(TextDocument document, int codePointOffset) {
        int[] supplementary = supplementaryPositions(document);
        int codePointCount = document.getLength() - supplementary.length;
        if (codePointOffset < 0 || codePointOffset > codePointCount) {
            throw new IndexOutOfBoundsException(
                "Code point offset " + codePointOffset + " out of range [0, " + codePointCount + "]");
        }
        // each supplementary character before the offset adds one extra char
        int idx = Arrays.binarySearch(supplementary, codePointOffset);
        int supplementaryBefore = idx >= 0 ? idx : ~idx;
        return codePointOffset + supplementaryBefore;
    }

    private static int[] supplementaryPositions(TextDocument document) {
        synchronized (SUPPLEMENTARY_POSITIONS) {
            int[] positions = SUPPLEMENTARY_POSITIONS.get(document);
            if (positions == null) {
                positions = computeSupplementaryPositions(document.getText());
                SUPPLEMENTARY_POSITIONS.put(document, positions);
            }
            return positions;
        }
    }

    private static int[] computeSupplementaryPositions(CharSequence text) {
        int[] positions = new int[16];
        int count = 0;
        int codePointOffset = 0;
        int i = 0;
        while (i < text.length()) {
            if (Character.isHighSurrogate(text.charAt(i))
                    && i + 1 < text.length()
                    && Character.isLowSurrogate(text.charAt(i + 1))) {
                if (count == positions.length) {
                    positions = Arrays.copyOf(positions, count * 2);
                }
                positions[count++] = codePointOffset;
                i++; // skip the low surrogate
            }
            i++;
            codePointOffset++;
        }
        return Arrays.copyOf(positions, count);
    }
}
