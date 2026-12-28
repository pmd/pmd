/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.codestyle;

import static net.sourceforge.pmd.properties.PropertyFactory.conventionalEnumListProperty;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.sourceforge.pmd.lang.java.ast.ASTAnnotation;
import net.sourceforge.pmd.lang.java.ast.ASTClassDeclaration;
import net.sourceforge.pmd.lang.java.ast.ASTMemberValue;
import net.sourceforge.pmd.lang.java.ast.ASTMethodDeclaration;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.java.rule.internal.TestFrameworksUtil;
import net.sourceforge.pmd.lang.java.types.TypeTestUtil;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.reporting.RuleContext;

/**
 * @since 7.32.0
 */
public class MethodOrderInTestClassRule extends AbstractJavaRulechainRule {

    private static final String JUNIT5_BEFORE_EACH = "org.junit.jupiter.api.BeforeEach";
    private static final String JUNIT5_BEFORE_ALL = "org.junit.jupiter.api.BeforeAll";
    private static final String JUNIT5_AFTER_EACH = "org.junit.jupiter.api.AfterEach";
    private static final String JUNIT5_AFTER_ALL = "org.junit.jupiter.api.AfterAll";

    private static final String JUNIT4_BEFORE = "org.junit.Before";
    private static final String JUNIT4_BEFORE_CLASS = "org.junit.BeforeClass";
    private static final String JUNIT4_AFTER = "org.junit.After";
    private static final String JUNIT4_AFTER_CLASS = "org.junit.AfterClass";

    private static final String TESTNG_BEFORE_CLASS = "org.testng.annotations.BeforeClass";
    private static final String TESTNG_BEFORE_GROUPS = "org.testng.annotations.BeforeGroups";
    private static final String TESTNG_BEFORE_METHOD = "org.testng.annotations.BeforeMethod";
    private static final String TESTNG_BEFORE_SUITE = "org.testng.annotations.BeforeSuite";
    private static final String TESTNG_BEFORE_TEST = "org.testng.annotations.BeforeTest";
    private static final String TESTNG_AFTER_CLASS = "org.testng.annotations.AfterClass";
    private static final String TESTNG_AFTER_GROUPS = "org.testng.annotations.AfterGroups";
    private static final String TESTNG_AFTER_METHOD = "org.testng.annotations.AfterMethod";
    private static final String TESTNG_AFTER_SUITE = "org.testng.annotations.AfterSuite";
    private static final String TESTNG_AFTER_TEST = "org.testng.annotations.AfterTest";

    private static final String JUNIT5_ORDER = "org.junit.jupiter.api.Order";

    private static final PropertyDescriptor<List<MethodGroup>> GROUP_ORDER =
            conventionalEnumListProperty("groupOrder", MethodGroup.class)
                    .desc("Order of test class method groups.")
                    .defaultValues(MethodGroup.BEFORE, MethodGroup.TEST, MethodGroup.AUXILIARY, MethodGroup.AFTER)
                    .build();

    public MethodOrderInTestClassRule() {
        super(ASTClassDeclaration.class);
        definePropertyDescriptor(GROUP_ORDER);
    }

    @Override
    public Object visit(ASTClassDeclaration node, Object data) {
        if (!isRelevantTestClass(node)) {
            return null;
        }

        RuleContext ctx = (RuleContext) data;
        checkMethodGroupOrder(node, ctx);
        checkOrderedTests(node, ctx);
        return null;
    }

    private boolean isRelevantTestClass(ASTClassDeclaration node) {
        return node.getDeclarations(ASTMethodDeclaration.class).any(this::isRelevantMethod);
    }

    private boolean isRelevantMethod(ASTMethodDeclaration method) {
        return isBeforeMethod(method)
                || isAfterMethod(method)
                || TestFrameworksUtil.isTestMethod(method)
                || method.isAnnotationPresent(JUNIT5_ORDER);
    }

    private void checkMethodGroupOrder(ASTClassDeclaration node, RuleContext ctx) {
        Map<MethodGroup, Integer> groupIndices = computeGroupIndices();
        int maxIndexSeen = Integer.MIN_VALUE;
        MethodGroup maxGroupSeen = null;
        ASTMethodDeclaration methodFromMaxGroupSeen = null;

        for (ASTMethodDeclaration method : node.getDeclarations(ASTMethodDeclaration.class)) {
            MethodGroup methodGroup = getMethodGroup(method);
            int currentIndex = groupIndices.get(methodGroup);

            if (maxGroupSeen != null && currentIndex < maxIndexSeen) {
                ctx.addViolationWithMessage(method,
                        "Method ''{0}'' belongs to group ''{1}'' and should be declared before method ''{2}'' from group ''{3}''.",
                        method.getName(),
                        methodGroup.name(),
                        methodFromMaxGroupSeen.getName(),
                        maxGroupSeen.name());
            }

            if (currentIndex >= maxIndexSeen) {
                maxIndexSeen = currentIndex;
                maxGroupSeen = methodGroup;
                methodFromMaxGroupSeen = method;
            }
        }
    }

    private void checkOrderedTests(ASTClassDeclaration node, RuleContext ctx) {
        Integer previousOrder = null;
        ASTMethodDeclaration previousOrderedMethod = null;

        for (ASTMethodDeclaration method : node.getDeclarations(ASTMethodDeclaration.class)) {
            if (!TestFrameworksUtil.isTestMethod(method)) {
                continue;
            }

            Integer currentOrder = getJunitOrder(method);
            if (currentOrder == null) {
                continue;
            }

            if (previousOrder != null && currentOrder < previousOrder) {
                ctx.addViolationWithMessage(method,
                        "Method ''{0}'' has @Order({1}) and should be declared before method ''{2}'' with @Order({3}).",
                        method.getName(),
                        String.valueOf(currentOrder),
                        previousOrderedMethod.getName(),
                        String.valueOf(previousOrder));
            }

            previousOrder = currentOrder;
            previousOrderedMethod = method;
        }
    }

    private Integer getJunitOrder(ASTMethodDeclaration method) {
        for (ASTAnnotation annotation : method.getDeclaredAnnotations()) {
            if (!TypeTestUtil.isA(JUNIT5_ORDER, annotation)) {
                continue;
            }
            for (ASTMemberValue memberValue : annotation.getFlatValue("value")) {
                Object value = memberValue.getConstValue();
                if (value instanceof Number) {
                    return ((Number) value).intValue();
                }
            }
        }
        return null;
    }

    private Map<MethodGroup, Integer> computeGroupIndices() {
        EnumMap<MethodGroup, Integer> groupIndices = new EnumMap<>(MethodGroup.class);
        List<MethodGroup> configuredOrder = getProperty(GROUP_ORDER);
        for (int i = 0; i < configuredOrder.size(); i++) {
            MethodGroup group = configuredOrder.get(i);
            if (!groupIndices.containsKey(group)) {
                groupIndices.put(group, i);
            }
        }

        int lastIndex = configuredOrder.size();
        for (MethodGroup group : MethodGroup.values()) {
            if (!groupIndices.containsKey(group)) {
                groupIndices.put(group, lastIndex++);
            }
        }
        return groupIndices;
    }

    private MethodGroup getMethodGroup(ASTMethodDeclaration method) {
        if (isBeforeMethod(method)) {
            return MethodGroup.BEFORE;
        } else if (isAfterMethod(method)) {
            return MethodGroup.AFTER;
        } else if (TestFrameworksUtil.isTestMethod(method)) {
            return MethodGroup.TEST;
        } else {
            return MethodGroup.AUXILIARY;
        }
    }

    private boolean isBeforeMethod(ASTMethodDeclaration method) {
        return method.isAnnotationPresent(JUNIT5_BEFORE_EACH)
                || method.isAnnotationPresent(JUNIT5_BEFORE_ALL)
                || method.isAnnotationPresent(JUNIT4_BEFORE)
                || method.isAnnotationPresent(JUNIT4_BEFORE_CLASS)
                || method.isAnnotationPresent(TESTNG_BEFORE_CLASS)
                || method.isAnnotationPresent(TESTNG_BEFORE_GROUPS)
                || method.isAnnotationPresent(TESTNG_BEFORE_METHOD)
                || method.isAnnotationPresent(TESTNG_BEFORE_SUITE)
                || method.isAnnotationPresent(TESTNG_BEFORE_TEST);
    }

    private boolean isAfterMethod(ASTMethodDeclaration method) {
        return method.isAnnotationPresent(JUNIT5_AFTER_EACH)
                || method.isAnnotationPresent(JUNIT5_AFTER_ALL)
                || method.isAnnotationPresent(JUNIT4_AFTER)
                || method.isAnnotationPresent(JUNIT4_AFTER_CLASS)
                || method.isAnnotationPresent(TESTNG_AFTER_CLASS)
                || method.isAnnotationPresent(TESTNG_AFTER_GROUPS)
                || method.isAnnotationPresent(TESTNG_AFTER_METHOD)
                || method.isAnnotationPresent(TESTNG_AFTER_SUITE)
                || method.isAnnotationPresent(TESTNG_AFTER_TEST);
    }

    private enum MethodGroup {
        BEFORE,
        AFTER,
        TEST,
        AUXILIARY
    }
}
