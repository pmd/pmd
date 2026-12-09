/*
 * BSD-style license; for more info see http://pmd.sourceforge.net/license.html
 */

package net.sourceforge.pmd.lang.apex.ast;

import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.checkerframework.checker.nullness.qual.NonNull;

import net.sourceforge.pmd.lang.apex.ApexLanguageProcessor;
import net.sourceforge.pmd.lang.apex.internal.ApexMetadata;
import net.sourceforge.pmd.lang.apex.multifile.ApexMultifileAnalysis;
import net.sourceforge.pmd.lang.ast.AstInfo;
import net.sourceforge.pmd.lang.ast.Parser.ParserTask;
import net.sourceforge.pmd.lang.ast.RootNode;
import net.sourceforge.pmd.lang.document.FileId;
import net.sourceforge.pmd.lang.document.TextRegion;
import net.sourceforge.pmd.reporting.ViolationSuppressor.SuppressionCommentWrapper;

import com.google.summit.ast.CompilationUnit;
import com.nawforce.apexlink.api.TypeSummary;
import io.github.apexdevtools.api.Issue;

public final class ASTApexFile extends AbstractApexNode.Single<CompilationUnit> implements RootNode {

    private final AstInfo<ASTApexFile> astInfo;
    private final @NonNull ApexMultifileAnalysis multifileAnalysis;
    private Optional<Double> apiVersion;

    ASTApexFile(ParserTask task,
                CompilationUnit compilationUnit,
                Collection<? extends SuppressionCommentWrapper> suppressMap,
                @NonNull ApexLanguageProcessor apexLang) {
        super(compilationUnit);
        this.astInfo = new AstInfo<>(task, this).withSuppressionComments(suppressMap);
        this.multifileAnalysis = apexLang.getMultiFileState();
        this.setRegion(TextRegion.fromOffsetLength(0, task.getTextDocument().getLength()));
    }

    @Override
    public AstInfo<ASTApexFile> getAstInfo() {
        return astInfo;
    }

    public ASTUserClassOrInterface<?> getMainNode() {
        return firstChild(ASTUserClassOrInterface.class);
    }

    /**
     * @since 7.27.0
     */
    public ASTAnonymousBlock getAnonymousBlock() {
        return firstChild(ASTAnonymousBlock.class);
    }

    @Override
    public @NonNull ASTApexFile getRoot() {
        return this;
    }


    @Override
    protected <P, R> R acceptApexVisitor(ApexVisitor<? super P, ? extends R> visitor, P data) {
        return visitor.visit(this, data);
    }

    public List<Issue> getGlobalIssues() {
        FileId fileId = getAstInfo().getTextDocument().getFileId();
        return multifileAnalysis.getFileIssues(fileId.getAbsolutePath());
    }

    /**
     * Returns an unmodifiable list of all type summaries in the org.
     * Returns an empty list when multifile analysis is unavailable.
     * This enables rules to perform complex cross-type analysis.
     * @since 7.24.0
     */
    public @NonNull List<TypeSummary> getTypeSummaries() {
        return multifileAnalysis.getTypeSummaries();
    }

    @Override
    public String getDefiningType() {
        // an apex file can contain only one top level type
        BaseApexClass baseApexClass = firstChild(BaseApexClass.class);
        if (baseApexClass != null) {
            return baseApexClass.getQualifiedName().toString();
        }
        return null;
    }

    /**
     * Returns the Salesforce API version declared in this file's companion
     * {@code *-meta.xml} descriptor (e.g. {@code Foo.cls-meta.xml}), if one
     * exists and can be read.
     *
     * <p>Returns {@link Optional#empty()} when there is no on-disk companion
     * metadata file (for example when analyzing in-memory source, as in most
     * unit tests), when it can't be read, or when it has no {@code <apiVersion>}
     * element. Callers should treat an empty result as "unknown", not as "low
     * version".
     *
     * @since 7.28.0
     */
    public @NonNull Optional<Double> getApiVersion() {
        if (apiVersion == null) {
            FileId id = getTextDocument().getFileId();
            Path source = id.getParentFsPath() == null ? Paths.get(id.getAbsolutePath())
                                                      : Paths.get(URI.create(id.getUriString()));
            apiVersion = Optional.ofNullable(ApexMetadata.readApiVersion(source));
        }
        return apiVersion;
    }
}
