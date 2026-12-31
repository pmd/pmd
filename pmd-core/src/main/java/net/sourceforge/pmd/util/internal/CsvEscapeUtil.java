/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.util.internal;

import org.apache.commons.lang3.StringEscapeUtils;

/**
 * @since 7.19.0
 */
public final class CsvEscapeUtil {
    private CsvEscapeUtil() {}

    /**
     * Escape a CSV column. Makes potential formula-sensitive characters safe. Always quotes the column.
     * @param s
     * @return
     * @since 7.29.0
     */
    public static String quoteAndEscapeCsvColumn(String s) {
        if (s == null) {
            s = "";
        }

        if (startsWithFormula(s)) {
            s = "'" + s;
        }

        String escapeCsv = StringEscapeUtils.escapeCsv(s);
        if (!escapeCsv.isEmpty() && escapeCsv.charAt(0) == '"') {
            return escapeCsv;
        }
        return "\"" + escapeCsv + "\"";
    }

    /**
     * Whether a spreadsheet might interpret the value as a formula: it starts with one of the
     * formula-sensitive characters {@code = + - @}. Leading whitespace is skipped, as some
     * spreadsheets trim it on import. Tab and CR are formula triggers themselves (see OWASP CSV injection).
     */
    private static boolean startsWithFormula(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\t' || c == '\r') {
                return true;
            }
            if (!Character.isWhitespace(c) && !Character.isSpaceChar(c)) {
                return c == '=' || c == '+' || c == '-' || c == '@';
            }
        }
        return false;
    }
}
