/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.java.rule.design;


import static net.sourceforge.pmd.lang.java.metrics.JavaMetrics.ACCESS_TO_FOREIGN_DATA;
import static net.sourceforge.pmd.lang.java.metrics.JavaMetrics.TIGHT_CLASS_COHESION;
import static net.sourceforge.pmd.lang.java.metrics.JavaMetrics.WEIGHED_METHOD_COUNT;

import net.sourceforge.pmd.lang.java.ast.ASTClassDeclaration;
import net.sourceforge.pmd.lang.java.rule.AbstractJavaRulechainRule;
import net.sourceforge.pmd.lang.metrics.MetricsUtil;
import net.sourceforge.pmd.properties.NumericConstraints;
import net.sourceforge.pmd.properties.PropertyDescriptor;
import net.sourceforge.pmd.properties.PropertyFactory;
import net.sourceforge.pmd.reporting.RuleContext;
import net.sourceforge.pmd.util.StringUtil;


/**
 * The God Class Rule detects the God Class design flaw using metrics. A god class does too many things, is very big and
 * complex. It should be split apart to be more object-oriented. The rule uses the detection strategy described in [1].
 * The violations are reported against the entire class.
 *
 * <p>[1] Lanza. Object-Oriented Metrics in Practice. Page 80.
 *
 * @since 5.0
 */
public class GodClassRule extends AbstractJavaRulechainRule {

    // Defaults follow Lanza and Marinescu's detection strategy (pages 16–18, 80).
    private static final PropertyDescriptor<Integer> WMC_LEVEL =
        PropertyFactory.intProperty("wmcReportLevel")
                       .desc("Minimum weighted method count (inclusive)")
                       .require(NumericConstraints.positive()).defaultValue(47).build();

    private static final PropertyDescriptor<Integer> ATFD_LEVEL =
        PropertyFactory.intProperty("atfdReportLevel")
                       .desc("Minimum number of accesses to foreign data (inclusive)")
                       .require(NumericConstraints.positive()).defaultValue(6).build();

    private static final PropertyDescriptor<Double> TCC_LEVEL =
        PropertyFactory.doubleProperty("tccReportLevel")
                       .desc("Report tight class cohesion below this percentage (exclusive)")
                       .require(NumericConstraints.inRange(0.0, 100.0)).defaultValue((1.0 / 3.0) * 100).build();

    public GodClassRule() {
        super(ASTClassDeclaration.class);
        definePropertyDescriptor(WMC_LEVEL);
        definePropertyDescriptor(ATFD_LEVEL);
        definePropertyDescriptor(TCC_LEVEL);
    }


    @Override
    public Object visit(ASTClassDeclaration node, Object data) {
        RuleContext ctx = (RuleContext) data;
        if (!MetricsUtil.supportsAll(node, WEIGHED_METHOD_COUNT, TIGHT_CLASS_COHESION, ACCESS_TO_FOREIGN_DATA)) {
            return null;
        }

        int wmc = MetricsUtil.computeMetric(WEIGHED_METHOD_COUNT, node);
        double tcc = MetricsUtil.computeMetric(TIGHT_CLASS_COHESION, node);
        int atfd = MetricsUtil.computeMetric(ACCESS_TO_FOREIGN_DATA, node);

        int wmcLevel = getProperty(WMC_LEVEL);
        int atfdLevel = getProperty(ATFD_LEVEL);
        double tccLevel = getProperty(TCC_LEVEL);
        if (wmc >= wmcLevel && atfd >= atfdLevel && tcc * 100 < tccLevel) {
            ctx.addViolation(node, wmc, StringUtil.percentageString(tcc, 3), atfd,
                             wmcLevel, atfdLevel, StringUtil.percentageString(tccLevel / 100, 3));
        }
        return null;
    }

}
