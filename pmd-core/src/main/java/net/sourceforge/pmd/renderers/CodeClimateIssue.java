/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.renderers;

import com.google.gson.annotations.SerializedName;

/**
 * Structure for the Code Climate Issue spec
 * (https://github.com/codeclimate/platform/blob/master/spec/analyzers/SPEC.md#issues)
 *
 * @deprecated Since 7.22.0. This class is an implementation detail of CodeClimateRenderer. It will be internalized in a future release.
 */
@Deprecated
public class CodeClimateIssue {
    public String type;
    /**
     * @deprecated Since 7.22.0.
     */
    @SuppressWarnings("PMD.FieldNamingConventions")
    @Deprecated
    @SerializedName("check_name")
    public String check_name; // SUPPRESS CHECKSTYLE underscore is required per codeclimate format
    public String description;
    public Content content;
    public String[] categories;
    public Location location;
    public String severity;
    /**
     * @deprecated Since 7.22.0.
     */
    @SuppressWarnings("PMD.FieldNamingConventions")
    @Deprecated
    @SerializedName("remediation_points")
    public int remediation_points; // SUPPRESS CHECKSTYLE underscore is required per codeclimate format

    public CodeClimateIssue() {
        type = "issue"; // the default type for PMD violations when reporting as code climate
    }

    /**
     * Location structure
     */
    public static class Location {
        public String path;
        public Lines lines;

        private static final class Lines {
            public int begin;
            public int end;
        }

        public Location(String path, int beginLine, int endLine) {
            this.path = path;
            this.lines = new Lines();
            lines.begin = beginLine;
            lines.end = endLine;
        }
    }

    /**
     * Content structure
     */
    public static class Content {
        public String body;

        Content() {
            // The renderer supplies formatted Markdown with line breaks.
        }

        /**
         * Strip out all newlines from the body
         *
         * @param body The text to compose the content from
         */
        public Content(String body) {
            this.body = body.replace(System.lineSeparator(), " ");
        }
    }
}
