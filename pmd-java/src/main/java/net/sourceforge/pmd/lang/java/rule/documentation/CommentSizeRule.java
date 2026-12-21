/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.documentation;

import static net.sourceforge.pmd.properties.NumericConstraints.positive;

import net.sourceforge.pmd.lang.document.Chars;
import net.sourceforge.pmd.lang.document.TextPos2d;
import net.sourceforge.pmd.lang.java.ast.ASTCompilationUnit;
import net.sourceforge.pmd.lang.java.ast.JavaComment;
import net.sourceforge.pmd.lang.java.ast.JavaNode;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.properties.PropertyFactory;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * A rule to manage those who just can't shut up...
 *
 * @author Brian Remedios
 */
public class CommentSizeRule extends AbstractJavaRulechainRule {

    public static final PropertyDescriptor<Integer> MAX_LINES
        = PropertyFactory.intProperty("maxLines")
                         .desc("Maximum lines")
                         .require(positive()).defaultValue(6).build();

    public static final PropertyDescriptor<Integer> MAX_LINE_LENGTH
        = PropertyFactory.intProperty("maxLineLength")
                         .desc("Maximum line length")
                         .require(positive()).defaultValue(80).build();

    public CommentSizeRule() {
        super(ASTCompilationUnit.class);
        definePropertyDescriptor(MAX_LINES);
        definePropertyDescriptor(MAX_LINE_LENGTH);
    }


    @Override
    public Object visit(ASTCompilationUnit cUnit, Object data) {
        RuleContext ctx = (RuleContext) data;

        // Comments that make up the file header (e.g. a license/copyright header)
        // appear before the first declaration and are not subject to the limits,
        // see #6270.
        TextPos2d firstCodePos = firstCodeTokenStart(cUnit);

        for (JavaComment comment : cUnit.getComments()) {
            if (firstCodePos != null
                && comment.getReportLocation().getEndPos().compareTo(firstCodePos) <= 0) {
                continue;
            }

            if (hasTooManyLines(comment)) {
                ctx.at(comment).reportWithArgs("Too many lines");
            }

            reportLinesTooLong(ctx, comment);
        }

        return null;
    }

    /**
     * Start position of the first code token of the compilation unit, or {@code null}
     * if the file has no declaration. Any comment ending before this position is
     * considered part of the file header.
     */
    private static TextPos2d firstCodeTokenStart(ASTCompilationUnit cUnit) {
        if (cUnit.getNumChildren() == 0) {
            return null;
        }
        JavaNode firstDecl = cUnit.getChild(0);
        return firstDecl.getFirstToken().getReportLocation().getStartPos();
    }

    private static boolean hasRealText(Chars line) {
        return !JavaComment.removeCommentMarkup(line).isEmpty();
    }

    private boolean hasTooManyLines(JavaComment comment) {

        int firstLineWithText = -1;
        int lastLineWithText;
        int lineNumberWithinComment = 0;
        int maxLines = getProperty(MAX_LINES);
        for (Chars line : comment.getText().lines()) {
            if (hasRealText(line)) {
                lastLineWithText = lineNumberWithinComment;
                if (firstLineWithText == -1) {
                    firstLineWithText = lineNumberWithinComment;
                }
                if (lastLineWithText - firstLineWithText + 1 > maxLines) {
                    return true;
                }
            }
            lineNumberWithinComment++;
        }
        return false;
    }

    private void reportLinesTooLong(RuleContext ctx, JavaComment comment) {

        int maxLength = getProperty(MAX_LINE_LENGTH);

        int lineNumber = comment.getReportLocation().getStartLine();
        for (Chars line : comment.getFilteredLines(true)) {
            if (line.length() > maxLength) {
                ctx.atLine(lineNumber).reportWithArgs("Line too long");
            }
            lineNumber++;
        }
    }

}
