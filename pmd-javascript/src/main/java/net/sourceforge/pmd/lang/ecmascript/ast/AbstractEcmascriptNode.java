/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.ecmascript.ast;

import org.mozilla.javascript.ast.AstNode;

import net.sourceforge.pmd.lang.ast.AstVisitor;
import net.sourceforge.pmd.lang.ast.impl.AbstractNode;
import net.sourceforge.pmd.lang.document.TextDocument;
import net.sourceforge.pmd.lang.document.TextRegion;

abstract class AbstractEcmascriptNode<T extends AstNode> extends AbstractNode<AbstractEcmascriptNode<?>, EcmascriptNode<?>> implements EcmascriptNode<T> {

    protected final T node;

    AbstractEcmascriptNode(T node) {
        this.node = node;
    }

    @Override
    protected void addChild(AbstractEcmascriptNode<?> child, int index) {
        super.addChild(child, index);
    }

    @Override
    public TextRegion getTextRegion() {
        int startCodePointOffset = node.getAbsolutePosition();
        int endCodePointOffset = startCodePointOffset + node.getLength();
        TextDocument textDoc;
        try {
            textDoc = getTextDocument();
        } catch (AssertionError | RuntimeException e) {
            textDoc = null;
        }
        if (textDoc == null) {
            // node not attached to a document yet, Rhino indexes are the best we have
            return TextRegion.fromBothOffsets(startCodePointOffset, endCodePointOffset);
        }
        // Rhino indexes are code point offsets, TextDocument offsets are char offsets
        return TextRegion.fromBothOffsets(textDoc.offsetFromCodePointOffset(startCodePointOffset),
                textDoc.offsetFromCodePointOffset(endCodePointOffset));
    }

    @Override
    @SuppressWarnings("unchecked")
    public final <P, R> R acceptVisitor(AstVisitor<? super P, ? extends R> visitor, P data) {
        if (visitor instanceof EcmascriptVisitor) {
            return acceptJsVisitor((EcmascriptVisitor<? super P, ? extends R>) visitor, data);
        }
        return visitor.cannotVisit(this, data);
    }

    protected abstract <P, R> R acceptJsVisitor(EcmascriptVisitor<? super P, ? extends R> visitor, P data);

    @Override
    public String getJsDoc() {
        return node.getJsDoc();
    }

    @Override
    public boolean hasSideEffects() {
        return node.hasSideEffects();
    }

    @Override
    public String getXPathNodeName() {
        return node.shortName();
    }

    protected void setTrailingCommaExists(boolean b) {
        // empty. Only needed for ASTArrayLiteral and ASTObjectLiteral
        // This method is protected to not clutter the public API via a interface
    }
}
