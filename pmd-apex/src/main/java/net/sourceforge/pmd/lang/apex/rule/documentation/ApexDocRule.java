/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex.rule.documentation;

import static net.sourceforge.pmd.properties.PropertyFactory.booleanProperty;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.checkerframework.checker.nullness.qual.NonNull;

import net.sourceforge.pmd.lang.apex.ast.ASTAnnotation;
import net.sourceforge.pmd.lang.apex.ast.ASTFormalComment;
import net.sourceforge.pmd.lang.apex.ast.ASTMethod;
import net.sourceforge.pmd.lang.apex.ast.ASTModifierNode;
import net.sourceforge.pmd.lang.apex.ast.ASTParameter;
import net.sourceforge.pmd.lang.apex.ast.ASTProperty;
import net.sourceforge.pmd.lang.apex.ast.ASTUserClass;
import net.sourceforge.pmd.lang.apex.ast.ASTUserInterface;
import net.sourceforge.pmd.lang.apex.ast.ApexNode;
import net.sourceforge.pmd.lang.apex.rule.AbstractApexRule;
import net.sourceforge.pmd.lang.rule.RuleTargetSelector;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * Validates ApexDoc comments according to the Salesforce ApexDoc specification.
 * 
 * For more information, see: <a href=
 * "https://developer.salesforce.com/docs/atlas.en-us.258.0.apexcode.meta/apexcode/apex_doc_format.htm">
 * ApexDoc Format Specification</a>
 */
public class ApexDocRule extends AbstractApexRule {

    private static final Pattern FIRST_TAG_PATTERN = Pattern.compile(
            "@(param|return|throws|exception|deprecated|since|see|author|version)\\s", Pattern.CASE_INSENSITIVE);
    private static final Pattern RETURN_PATTERN = Pattern.compile("@return\\s");
    private static final Pattern PARAM_PATTERN = Pattern.compile("@param\\s+(\\w+)\\s");

    private static final String MISSING_COMMENT_MESSAGE = "Missing ApexDoc comment";
    private static final String MISSING_DESCRIPTION_MESSAGE = "Missing ApexDoc main description";
    private static final String MISSING_RETURN_MESSAGE = "Missing ApexDoc @return";
    private static final String UNEXPECTED_RETURN_MESSAGE = "Unexpected ApexDoc @return";
    private static final String MISMATCHED_PARAM_MESSAGE = "Missing or mismatched ApexDoc @param";

    private static final PropertyDescriptor<Boolean> REPORT_PRIVATE_DESCRIPTOR = booleanProperty("reportPrivate")
            .desc("Report private classes, methods and properties").defaultValue(false).build();

    private static final PropertyDescriptor<Boolean> REPORT_PROTECTED_DESCRIPTOR = booleanProperty("reportProtected")
            .desc("Report protected classes, methods and properties").defaultValue(false).build();

    private static final PropertyDescriptor<Boolean> REPORT_MISSING_DESCRIPTION_DESCRIPTOR = booleanProperty(
            "reportMissingDescription").desc("Report missing main description").defaultValue(true).build();

    private static final PropertyDescriptor<Boolean> REPORT_PROPERTY_DESCRIPTOR = booleanProperty("reportProperty")
            .desc("Report properties without comments").defaultValue(true).build();

    public ApexDocRule() {
        definePropertyDescriptor(REPORT_PRIVATE_DESCRIPTOR);
        definePropertyDescriptor(REPORT_PROTECTED_DESCRIPTOR);
        definePropertyDescriptor(REPORT_MISSING_DESCRIPTION_DESCRIPTOR);
        definePropertyDescriptor(REPORT_PROPERTY_DESCRIPTOR);
    }

    @Override
    protected @NonNull RuleTargetSelector buildTargetSelector() {
        return RuleTargetSelector.forTypes(ASTUserClass.class, ASTUserInterface.class, ASTMethod.class,
                ASTProperty.class);
    }

    @Override
    public Object visit(ASTUserClass node, Object data) {
        RuleContext ctx = (RuleContext) data;

        handleClassOrInterface(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTUserInterface node, Object data) {
        RuleContext ctx = (RuleContext) data;

        handleClassOrInterface(node, ctx);
        return null;
    }

    @Override
    public Object visit(ASTMethod node, Object data) {
        RuleContext ctx = (RuleContext) data;

        if (node.getParent() instanceof ASTProperty) {
            // Skip property methods, doc is required on the property itself
            return null;
        }

        ApexDocComment comment = getApexDocComment(node);
        if (comment == null) {
            if (shouldHaveApexDocs(node)) {
                ctx.addViolationWithMessage(node, MISSING_COMMENT_MESSAGE);
            }
        } else {
            if (getProperty(REPORT_MISSING_DESCRIPTION_DESCRIPTOR) && !comment.hasDescription) {
                ctx.addViolationWithMessage(node, MISSING_DESCRIPTION_MESSAGE);
            }

            String returnType = node.getReturnType();
            boolean shouldHaveReturn = !(returnType.isEmpty() || "void".equalsIgnoreCase(returnType));
            if (comment.hasReturn != shouldHaveReturn) {
                if (shouldHaveReturn) {
                    ctx.addViolationWithMessage(node, MISSING_RETURN_MESSAGE);
                } else {
                    ctx.addViolationWithMessage(node, UNEXPECTED_RETURN_MESSAGE);
                }
            }

            // Collect parameter names in order
            final List<String> params = node.children(ASTParameter.class).toStream().map(ASTParameter::getImage)
                    .collect(Collectors.toList());

            if (!comment.params.equals(params)) {
                ctx.addViolationWithMessage(node, MISMATCHED_PARAM_MESSAGE);
            }
        }

        return null;
    }

    @Override
    public Object visit(ASTProperty node, Object data) {
        RuleContext ctx = (RuleContext) data;

        ApexDocComment comment = getApexDocComment(node);

        if (comment == null) {
            if (shouldHaveApexDocs(node)) {
                ctx.addViolationWithMessage(node, MISSING_COMMENT_MESSAGE);
            }
        } else {
            if (getProperty(REPORT_MISSING_DESCRIPTION_DESCRIPTOR) && !comment.hasDescription) {
                ctx.addViolationWithMessage(node, MISSING_DESCRIPTION_MESSAGE);
            }
        }

        return null;
    }

    private void handleClassOrInterface(ApexNode<?> node, RuleContext ctx) {
        ApexDocComment comment = getApexDocComment(node);
        if (comment == null) {
            if (shouldHaveApexDocs(node)) {
                ctx.addViolationWithMessage(node, MISSING_COMMENT_MESSAGE);
            }
        } else {
            if (getProperty(REPORT_MISSING_DESCRIPTION_DESCRIPTOR) && !comment.hasDescription) {
                ctx.addViolationWithMessage(node, MISSING_DESCRIPTION_MESSAGE);
            }
        }
    }

    private boolean shouldHaveApexDocs(ApexNode<?> node) {
        if (!node.hasRealLoc()) {
            return false;
        }

        // is this a test?
        for (final ASTAnnotation annotation : node.descendants(ASTAnnotation.class)) {
            if ("IsTest".equalsIgnoreCase(annotation.getName())) {
                return false;
            }
        }

        // is this inside a test class? Its contents are exempt as well
        if (node.ancestors(ASTUserClass.class).any(this::isAnnotatedAsTest)) {
            return false;
        }

        // is it a property?
        if (node instanceof ASTProperty && !getProperty(REPORT_PROPERTY_DESCRIPTOR)) {
            return false;
        }

        ASTModifierNode modifier = node.firstChild(ASTModifierNode.class);
        if (modifier != null) {
            boolean flagPrivate = getProperty(REPORT_PRIVATE_DESCRIPTOR) && modifier.isPrivate();
            boolean flagProtected = getProperty(REPORT_PROTECTED_DESCRIPTOR) && modifier.isProtected();
            return (modifier.isPublic() || modifier.isGlobal() || flagPrivate || flagProtected)
                    && !modifier.isOverride();
        }

        return false;
    }

    private boolean isAnnotatedAsTest(ApexNode<?> classNode) {
        ASTModifierNode modifiers = classNode.firstChild(ASTModifierNode.class);
        if (modifiers == null) {
            return false;
        }
        for (final ASTAnnotation annotation : modifiers.children(ASTAnnotation.class)) {
            if ("IsTest".equalsIgnoreCase(annotation.getName())) {
                return true;
            }
        }
        return false;
    }

    private ApexDocComment getApexDocComment(ApexNode<?> node) {
        ASTFormalComment comment = node.firstChild(ASTFormalComment.class);
        if (comment != null) {
            String token = comment.getImage();
            boolean hasDescription = hasMainDescription(token);
            boolean hasReturn = RETURN_PATTERN.matcher(token).find();

            List<String> params = new ArrayList<>();
            Matcher paramMatcher = PARAM_PATTERN.matcher(token);
            while (paramMatcher.find()) {
                params.add(paramMatcher.group(1));
            }

            return new ApexDocComment(hasDescription, hasReturn, params);
        }
        return null;
    }

    /**
     * Checks if the comment has a main description according to ApexDoc format.
     * The main description is the text that appears before
     * any @param, @return, @throws, or other ApexDoc tags.
     */
    private boolean hasMainDescription(String comment) {
        Matcher tagMatcher = FIRST_TAG_PATTERN.matcher(comment);
        int firstTagPosition = tagMatcher.find() ? tagMatcher.start() : comment.length();
        String textBeforeTags = comment.substring(0, firstTagPosition);
        String multilineCommentOpenRegex = "^/\\*\\*";
        String multilineCommentCloseRegex = "\\*/$";

        String cleaned = textBeforeTags.replaceFirst(multilineCommentOpenRegex, "")
                .replaceAll(multilineCommentCloseRegex, "");

        // Remove leading asterisks and whitespace from each line
        // This pattern matches:
        // - Start of line (^)
        // - Optional whitespace (\s*)
        // - Literal asterisk (*)
        // - Optional whitespace after asterisk (\s?)
        // But only if it's not followed by / (to avoid matching */)
        cleaned = cleaned.replaceAll("(?m)^\\s*\\*+(?!\\/)\\s?", "");

        return !cleaned.trim().isEmpty();
    }

    private static class ApexDocComment {
        boolean hasDescription;
        boolean hasReturn;
        List<String> params;

        ApexDocComment(boolean hasDescription, boolean hasReturn, List<String> params) {
            this.hasDescription = hasDescription;
            this.hasReturn = hasReturn;
            this.params = params;
        }
    }
}
