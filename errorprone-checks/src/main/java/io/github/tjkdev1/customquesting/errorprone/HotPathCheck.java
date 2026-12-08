package io.github.tjkdev1.customquesting.errorprone;

import com.google.common.collect.ImmutableSet;
import com.google.errorprone.BugPattern;
import com.google.errorprone.ClassName;
import com.google.errorprone.ErrorProneFlags;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MethodTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.google.errorprone.util.TargetType;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ThrowTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.TreeScanner;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Symbol.MethodSymbol;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.tree.JCTree.JCMemberReference;
import com.sun.tools.javac.tree.JCTree.JCMethodInvocation;
import com.sun.tools.javac.tree.JCTree.JCNewClass;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import javax.inject.Inject;
import javax.lang.model.element.ElementKind;
import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.jspecify.annotations.Nullable;

// See docs/CODE_STYLE.md#performance for the rules and for how a benchmark declares what it covers.
@BugPattern(
        summary = "A @HotPath method allocates, or no JMH benchmark covers it",
        severity = BugPattern.SeverityLevel.ERROR)
public final class HotPathCheck extends BugChecker implements MethodTreeMatcher {
    private static final String HOT_PATH = "io.github.tjkdev1.customquesting.HotPath";
    private static final String COVERS = "Covers";
    private static final String BENCHMARK = "Benchmark";
    private static final String BENCHMARK_SOURCES = "HotPathCheck:BenchmarkSources";
    private static final ClassName STREAM = ClassName.of("java.util.stream.BaseStream");
    private static final ImmutableSet<String> STRING_BUILDERS =
            ImmutableSet.of("java.lang.StringBuilder", "java.lang.StringBuffer", "java.util.StringJoiner");
    private static final ImmutableSet<String> STRING_METHODS = ImmutableSet.of("format", "formatted", "join", "concat");
    private static final ImmutableSet<ElementKind> LOCAL_KINDS = ImmutableSet.of(
            ElementKind.LOCAL_VARIABLE,
            ElementKind.PARAMETER,
            ElementKind.EXCEPTION_PARAMETER,
            ElementKind.RESOURCE_VARIABLE,
            ElementKind.BINDING_VARIABLE);

    private final ImmutableSet<String> covered;

    // ServiceLoader needs a public no-arg constructor to list the check, even though Error Prone then builds it through
    // the @Inject one.
    public HotPathCheck() {
        this(ErrorProneFlags.empty());
    }

    @Inject
    public HotPathCheck(ErrorProneFlags flags) {
        covered = flags.get(BENCHMARK_SOURCES).map(HotPathCheck::readCovers).orElse(ImmutableSet.of());
    }

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        MethodSymbol method = ASTHelpers.getSymbol(tree);
        if (!ASTHelpers.hasAnnotation(method, HOT_PATH, state)) {
            return Description.NO_MATCH;
        }
        String name = method.owner.getQualifiedName() + "#" + method.getSimpleName();
        if (!covered.contains(name)) {
            state.reportMatch(buildDescription(tree)
                    .setMessage("No JMH benchmark covers " + name + ". Annotate a benchmark method with @Covers(\""
                            + name + "\").")
                    .build());
        }
        if (tree.getBody() != null) {
            new BodyScanner(state).scan(new TreePath(state.getPath(), tree.getBody()), null);
        }
        return Description.NO_MATCH;
    }

    // The directory arrives as a file: URI because Error Prone options can't hold whitespace.
    private static ImmutableSet<String> readCovers(String directory) {
        Path root = Path.of(URI.create(directory));
        if (!Files.isDirectory(root)) {
            return ImmutableSet.of();
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(path -> path.toString().endsWith(".java")).forEach(files::add);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (files.isEmpty()) {
            return ImmutableSet.of();
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        try (StandardJavaFileManager fileManager =
                compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            JavacTask task = (JavacTask) compiler.getTask(
                    null, fileManager, diagnostic -> {}, null, null, fileManager.getJavaFileObjectsFromPaths(files));
            Set<String> covers = new HashSet<>();
            for (CompilationUnitTree unit : task.parse()) {
                new CoversScanner(covers).scan(unit, null);
            }
            return ImmutableSet.copyOf(covers);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Benchmark sources are only parsed, not compiled, so annotations are matched by their simple name.
    private static final class CoversScanner extends TreeScanner<@Nullable Void, @Nullable Void> {
        private final Set<String> covers;

        CoversScanner(Set<String> covers) {
            this.covers = covers;
        }

        @Override
        public @Nullable Void visitMethod(MethodTree tree, @Nullable Void unused) {
            List<? extends AnnotationTree> annotations = tree.getModifiers().getAnnotations();
            if (annotations.stream().anyMatch(annotation -> isNamed(annotation, BENCHMARK))) {
                annotations.stream()
                        .filter(annotation -> isNamed(annotation, COVERS))
                        .forEach(this::addCovers);
            }
            return super.visitMethod(tree, null);
        }

        private static boolean isNamed(AnnotationTree annotation, String name) {
            Tree type = annotation.getAnnotationType();
            return type instanceof MemberSelectTree select
                    ? select.getIdentifier().contentEquals(name)
                    : type instanceof IdentifierTree identifier
                            && identifier.getName().contentEquals(name);
        }

        private void addCovers(AnnotationTree tree) {
            for (ExpressionTree argument : tree.getArguments()) {
                ExpressionTree value =
                        argument instanceof AssignmentTree assignment ? assignment.getExpression() : argument;
                if (value instanceof LiteralTree literal && literal.getValue() instanceof String string) {
                    covers.add(string);
                }
                if (value instanceof NewArrayTree array && array.getInitializers() != null) {
                    for (ExpressionTree element : array.getInitializers()) {
                        if (element instanceof LiteralTree literal && literal.getValue() instanceof String string) {
                            covers.add(string);
                        }
                    }
                }
            }
        }
    }

    private final class BodyScanner extends TreePathScanner<@Nullable Void, @Nullable Void> {
        private final VisitorState state;

        BodyScanner(VisitorState state) {
            this.state = state;
        }

        // A throw only runs when an invariant broke, so building its message costs nothing on the hot path.
        @Override
        public @Nullable Void visitThrow(ThrowTree tree, @Nullable Void unused) {
            return null;
        }

        @Override
        public @Nullable Void scan(@Nullable Tree tree, @Nullable Void unused) {
            if (tree instanceof ExpressionTree && isBoxed(new TreePath(getCurrentPath(), tree))) {
                report(tree, "boxes a primitive");
            }
            return super.scan(tree, null);
        }

        @Override
        public @Nullable Void visitMethodInvocation(MethodInvocationTree tree, @Nullable Void unused) {
            MethodSymbol method = ASTHelpers.getSymbol(tree);
            if (((JCMethodInvocation) tree).varargsElement != null) {
                report(tree, "calls a varargs method, which allocates an array");
            }
            if (isStream(method.getReturnType()) && !isStream(receiverType(tree))) {
                report(tree, "uses a stream");
            }
            if (isStream(receiverType(tree)) && !(receiver(tree) instanceof MethodInvocationTree)) {
                report(tree, "uses a stream");
            }
            if (method.owner.getQualifiedName().contentEquals("java.lang.String")
                    && STRING_METHODS.contains(method.getSimpleName().toString())) {
                report(tree, "builds a string");
            }
            if (method.isStatic()
                    && method.getSimpleName().contentEquals("valueOf")
                    && method.getParameters().size() == 1
                    && method.getParameters().get(0).type.isPrimitive()
                    && !isString(method.getReturnType())) {
                report(tree, "boxes a primitive");
            }
            return super.visitMethodInvocation(tree, null);
        }

        @Override
        public @Nullable Void visitNewClass(NewClassTree tree, @Nullable Void unused) {
            if (((JCNewClass) tree).varargsElement != null) {
                report(tree, "calls a varargs constructor, which allocates an array");
            }
            Type type = ASTHelpers.getType(tree);
            if (type != null
                    && STRING_BUILDERS.contains(type.tsym.getQualifiedName().toString())) {
                report(tree, "builds a string");
            }
            return super.visitNewClass(tree, null);
        }

        @Override
        public @Nullable Void visitBinary(BinaryTree tree, @Nullable Void unused) {
            if (tree.getKind() == Tree.Kind.PLUS && isString(ASTHelpers.getType(tree)) && !isConstant(tree)) {
                report(tree, "builds a string");
            }
            return super.visitBinary(tree, null);
        }

        @Override
        public @Nullable Void visitCompoundAssignment(CompoundAssignmentTree tree, @Nullable Void unused) {
            if (tree.getKind() == Tree.Kind.PLUS_ASSIGNMENT && isString(ASTHelpers.getType(tree))) {
                report(tree, "builds a string");
            }
            return super.visitCompoundAssignment(tree, null);
        }

        @Override
        public @Nullable Void visitLambdaExpression(LambdaExpressionTree tree, @Nullable Void unused) {
            if (captures(tree)) {
                report(tree, "creates a capturing lambda");
            }
            return super.visitLambdaExpression(tree, null);
        }

        @Override
        public @Nullable Void visitMemberReference(MemberReferenceTree tree, @Nullable Void unused) {
            switch (((JCMemberReference) tree).kind) {
                case BOUND, SUPER, IMPLICIT_INNER -> report(tree, "creates a method reference bound to a receiver");
                default -> {}
            }
            return super.visitMemberReference(tree, null);
        }

        private boolean isBoxed(TreePath path) {
            Type type = ASTHelpers.getType(path.getLeaf());
            if (type == null || !type.isPrimitive()) {
                return false;
            }
            TargetType target = TargetType.targetType(state.withPath(path));
            return target != null && !target.type().isPrimitive() && !isString(target.type());
        }

        private boolean isStream(@Nullable Type type) {
            return type != null && ASTHelpers.isSubtype(type, STREAM.type(state), state);
        }

        private boolean isString(@Nullable Type type) {
            return type != null && ASTHelpers.isSameType(type, state.getSymtab().stringType, state);
        }

        private void report(Tree tree, String problem) {
            state.reportMatch(buildDescription(tree)
                    .setMessage("This @HotPath method " + problem + ". See docs/CODE_STYLE.md#performance.")
                    .build());
        }
    }

    private static @Nullable ExpressionTree receiver(MethodInvocationTree tree) {
        return tree.getMethodSelect() instanceof MemberSelectTree select ? select.getExpression() : null;
    }

    private static @Nullable Type receiverType(MethodInvocationTree tree) {
        ExpressionTree receiver = receiver(tree);
        return receiver == null ? null : ASTHelpers.getType(receiver);
    }

    private static boolean isConstant(Tree tree) {
        return ASTHelpers.constValue(tree) != null;
    }

    // A lambda captures if its body reads a local variable declared outside it, or this, explicitly or through an
    // instance member.
    private static boolean captures(LambdaExpressionTree lambda) {
        Set<Symbol> declared = new HashSet<>();
        boolean[] captures = {false};
        new TreeScanner<@Nullable Void, @Nullable Void>() {
            @Override
            public @Nullable Void visitVariable(VariableTree tree, @Nullable Void unused) {
                declared.add(ASTHelpers.getSymbol(tree));
                return super.visitVariable(tree, null);
            }

            @Override
            public @Nullable Void visitClass(ClassTree tree, @Nullable Void unused) {
                declared.add(ASTHelpers.getSymbol(tree));
                return super.visitClass(tree, null);
            }

            @Override
            public @Nullable Void visitIdentifier(IdentifierTree tree, @Nullable Void unused) {
                Symbol symbol = ASTHelpers.getSymbol(tree);
                if (symbol != null && !declared.contains(symbol)) {
                    boolean local = LOCAL_KINDS.contains(symbol.getKind());
                    boolean self = tree.getName().contentEquals("this")
                            || tree.getName().contentEquals("super");
                    boolean member = !ASTHelpers.isStatic(symbol)
                            && (symbol.getKind() == ElementKind.FIELD || symbol.getKind() == ElementKind.METHOD)
                            && !declared.contains(symbol.owner);
                    captures[0] |= local || self || member;
                }
                return super.visitIdentifier(tree, null);
            }

            @Override
            public @Nullable Void visitMemberSelect(MemberSelectTree tree, @Nullable Void unused) {
                captures[0] |= tree.getIdentifier().contentEquals("this")
                        || tree.getIdentifier().contentEquals("super");
                return super.visitMemberSelect(tree, null);
            }
        }.scan(lambda, null);
        return captures[0];
    }
}
