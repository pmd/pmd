/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex.ast;

import net.sourceforge.pmd.lang.document.FileLocation;

import com.google.summit.ast.SourceLocation;
import com.google.summit.ast.declaration.TypeDeclaration;

abstract class BaseApexClass<T extends TypeDeclaration> extends AbstractApexNode.Single<T> implements ASTUserClassOrInterface<T> {

    private ApexQualifiedName qname;

    protected BaseApexClass(T node) {
        super(node);
    }

    @Override
    public boolean isFindBoundary() {
        return true;
    }

    @Override
    public String getImage() {
        return getSimpleName();
    }

    @Override
    public String getSimpleName() {
        return node.getId().getString();
    }

    /**
     * Only the name of the type is reported, not its body.
     */
    @Override
    public FileLocation getReportLocation() {
        SourceLocation idLocation = node.getId().getSourceLocation();
        if (idLocation.isUnknown()) {
            return super.getReportLocation();
        }

        return fromSourceLocation(getAstInfo().getTextDocument(), idLocation);
    }

    @Override
    public ApexQualifiedName getQualifiedName() {
        if (qname == null) {

            ASTUserClass parent = ancestors(ASTUserClass.class).first();

            if (parent != null) {
                qname = ApexQualifiedName.ofNestedClass(parent.getQualifiedName(), this);
            } else {
                qname = ApexQualifiedName.ofOuterClass(this);
            }
        }

        return qname;
    }


}
