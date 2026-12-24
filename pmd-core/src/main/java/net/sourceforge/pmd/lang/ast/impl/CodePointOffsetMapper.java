/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.ast.impl;

import java.util.Arrays;

import net.sourceforge.pmd.annotation.InternalApi;
import net.sourceforge.pmd.lang.ast.AstInfo;
import net.sourceforge.pmd.lang.document.TextRegion;
import net.sourceforge.pmd.util.DataMap;
import net.sourceforge.pmd.util.DataMap.DataKey;

/**
 * Maps 0-based Unicode code-point offsets (produced by ANTLR 4 {@code CharStreams}
 * and Rhino) to 0-based UTF-16 {@code char} offsets expected by
 * {@link net.sourceforge.pmd.lang.document.TextDocument}.
 *
 * <p>Files containing only BMP characters share a zero-allocation singleton whose
 * conversion is an O(1) identity return. Files with supplementary characters store
 * only the sorted code-point indices of valid surrogate pairs and resolve offsets
 * via binary search.
 *
 * <p>Internal API — compatibility may change without notice.
 */
@InternalApi
public final class CodePointOffsetMapper {

    private static final int[] EMPTY_INTS = new int[0];
    private static final CodePointOffsetMapper NO_SURROGATES = new CodePointOffsetMapper(EMPTY_INTS);
    private static final DataKey<?, CodePointOffsetMapper> AST_CACHE_KEY =
        DataMap.simpleDataKey("pmd.codePointOffsetMapper");

    private final int[] surrogateCodePoints;

    private CodePointOffsetMapper(int[] surrogateCodePoints) {
        this.surrogateCodePoints = surrogateCodePoints;
    }

    /**
     * Builds a mapper for the given UTF-16 character sequence.
     */
    public static CodePointOffsetMapper of(CharSequence text) {
        int len = text.length();
        int count = 0;
        int i = 0;
        while (i < len - 1) {
            if (Character.isSurrogatePair(text.charAt(i), text.charAt(i + 1))) {
                count++;
                i += 2;
            } else {
                i++;
            }
        }
        if (count == 0) {
            return NO_SURROGATES;
        }
        int[] positions = new int[count];
        int cp = 0;
        int outIdx = 0;
        i = 0;
        while (i < len) {
            if (i + 1 < len && Character.isSurrogatePair(text.charAt(i), text.charAt(i + 1))) {
                positions[outIdx++] = cp;
                i += 2;
            } else {
                i++;
            }
            cp++;
        }
        return new CodePointOffsetMapper(positions);
    }

    /**
     * Returns a mapper cached on the given {@link AstInfo}'s text document.
     */
    public static CodePointOffsetMapper forAst(AstInfo<?> astInfo) {
        return astInfo.getUserMap().computeIfAbsent(
            AST_CACHE_KEY, () -> of(astInfo.getTextDocument().getText()));
    }

    /**
     * Converts a 0-based Unicode code-point offset to a 0-based UTF-16 {@code char} offset.
     */
    public int toUtf16Offset(int codePointOffset) {
        if (codePointOffset <= 0 || surrogateCodePoints.length == 0) {
            return codePointOffset;
        }
        int idx = Arrays.binarySearch(surrogateCodePoints, codePointOffset);
        int extra = idx >= 0 ? idx : -idx - 1;
        return codePointOffset + extra;
    }

    /**
     * Creates a {@link TextRegion} in UTF-16 offsets from half-open code-point offsets
     * {@code [startCp, endCp)}.
     */
    public TextRegion regionFromCodePoints(int startCp, int endCp) {
        int start = toUtf16Offset(startCp);
        int end = toUtf16Offset(Math.max(startCp, endCp));
        return TextRegion.fromBothOffsets(start, end);
    }
}
