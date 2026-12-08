package io.github.tjkdev1.customquesting.errorprone;

import com.google.errorprone.CompilationTestHelper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HotPathCheckTest {
    @TempDir
    Path temporary;

    private Path benchmarks;

    private CompilationTestHelper helper;

    @BeforeEach
    void setUp() throws IOException {
        benchmarks = Files.createDirectory(temporary.resolve("bench marks, with spaces"));
        Files.writeString(benchmarks.resolve("FooBenchmark.java"), """
                class FooBenchmark {
                    @Benchmark
                    @Covers("test.Foo#run")
                    void run() {}

                    @Benchmark
                    @io.github.tjkdev1.customquesting.Covers({"test.Foo#tick", "test.Foo#other"})
                    void tick() {}

                    @Setup
                    @Covers("test.Foo#setUp")
                    void setUp() {}
                }
                """);
        helper = CompilationTestHelper.newInstance(HotPathCheck.class, getClass())
                .setArgs("-XepOpt:HotPathCheck:BenchmarkSources=" + benchmarks.toUri())
                .addSourceLines(
                        "io/github/tjkdev1/customquesting/HotPath.java",
                        "package io.github.tjkdev1.customquesting;",
                        "public @interface HotPath {}");
    }

    @Test
    void streamsAreBanned() {
        helper.addSourceLines(
                        "test/Foo.java",
                        "package test;",
                        "import io.github.tjkdev1.customquesting.HotPath;",
                        "import java.util.List;",
                        "import java.util.stream.IntStream;",
                        "import java.util.stream.Stream;",
                        "class Foo {",
                        "  @HotPath",
                        "  long run(List<String> names, Stream<String> given) {",
                        "    // BUG: Diagnostic contains: uses a stream",
                        "    long count = names.stream().filter(String::isEmpty).count();",
                        "    // BUG: Diagnostic contains: uses a stream",
                        "    count += IntStream.range(0, 3).sum();",
                        "    // BUG: Diagnostic contains: uses a stream",
                        "    return count + given.count();",
                        "  }",
                        "}")
                .doTest();
    }

    @Test
    void capturingLambdasAndBoundReferencesAreBanned() {
        helper.addSourceLines(
                        "test/Foo.java",
                        "package test;",
                        "import io.github.tjkdev1.customquesting.HotPath;",
                        "import java.util.function.IntSupplier;",
                        "import java.util.function.Supplier;",
                        "class Foo {",
                        "  private int field;",
                        "  private static int shared() { return 1; }",
                        "  @HotPath",
                        "  void run(int parameter, Object object) {",
                        "    // BUG: Diagnostic contains: capturing lambda",
                        "    IntSupplier local = () -> parameter;",
                        "    // BUG: Diagnostic contains: capturing lambda",
                        "    IntSupplier member = () -> field;",
                        "    // BUG: Diagnostic contains: capturing lambda",
                        "    Supplier<Foo> self = () -> this;",
                        "    // BUG: Diagnostic contains: bound to a receiver",
                        "    Supplier<String> bound = object::toString;",
                        "    IntSupplier pure = () -> 1;",
                        "    IntSupplier withOwnVariable = () -> { int x = 2; return x; };",
                        "    IntSupplier staticReference = Foo::shared;",
                        "    java.util.function.Function<Object, String> unbound = Object::toString;",
                        "  }",
                        "}")
                .doTest();
    }

    @Test
    void boxingIsBanned() {
        helper.addSourceLines(
                        "test/Foo.java",
                        "package test;",
                        "import io.github.tjkdev1.customquesting.HotPath;",
                        "import java.util.Map;",
                        "class Foo {",
                        "  @HotPath",
                        "  Integer run(Map<Integer, String> map, int key) {",
                        "    // BUG: Diagnostic contains: boxes a primitive",
                        "    map.get(key);",
                        "    // BUG: Diagnostic contains: boxes a primitive",
                        "    Long boxed = Long.valueOf(3L);",
                        "    int sum = key + 1;",
                        "    // BUG: Diagnostic contains: boxes a primitive",
                        "    return sum;",
                        "  }",
                        "}")
                .doTest();
    }

    @Test
    void varargsAreBanned() {
        helper.addSourceLines(
                        "test/Foo.java",
                        "package test;",
                        "import io.github.tjkdev1.customquesting.HotPath;",
                        "class Foo {",
                        "  static void log(String... parts) {}",
                        "  @HotPath",
                        "  void run(String[] parts) {",
                        "    // BUG: Diagnostic contains: varargs",
                        "    log(\"a\", \"b\");",
                        "    log(parts);",
                        "  }",
                        "}")
                .doTest();
    }

    @Test
    void stringBuildingIsBanned() {
        helper.addSourceLines(
                        "test/Foo.java",
                        "package test;",
                        "import io.github.tjkdev1.customquesting.HotPath;",
                        "class Foo {",
                        "  @HotPath",
                        "  String run(String name, int count) {",
                        "    // BUG: Diagnostic contains: builds a string",
                        "    String text = name + count;",
                        "    // BUG: Diagnostic contains: builds a string",
                        "    text += name;",
                        "    // BUG: Diagnostic contains: builds a string",
                        "    StringBuilder builder = new StringBuilder();",
                        "    // BUG: Diagnostic contains: builds a string",
                        "    text = name.concat(text);",
                        "    // BUG: Diagnostic contains: builds a string",
                        "    StringBuffer buffer = new StringBuffer();",
                        "    // BUG: Diagnostic contains: builds a string",
                        "    text = String.join(name, text);",
                        "    String constant = \"a\" + \"b\";",
                        "    return text;",
                        "  }",
                        "}")
                .doTest();
    }

    @Test
    void throwStatementsMayAllocate() {
        helper.addSourceLines(
                        "test/Foo.java",
                        "package test;",
                        "import io.github.tjkdev1.customquesting.HotPath;",
                        "class Foo {",
                        "  @HotPath",
                        "  void run(String name, int count) {",
                        "    if (count < 0) {",
                        "      throw new IllegalStateException(\"Count \" + count + \" of \" + name);",
                        "    }",
                        "  }",
                        "}")
                .doTest();
    }

    @Test
    void methodsWithoutHotPathMayAllocate() {
        helper.addSourceLines(
                        "test/Foo.java",
                        "package test;",
                        "import java.util.List;",
                        "class Foo {",
                        "  String other(List<Integer> values, int value) {",
                        "    values.add(value);",
                        "    return values.stream().map(v -> v + \"\" + value).toList().toString();",
                        "  }",
                        "}")
                .doTest();
    }

    @Test
    void uncoveredHotPathFails() {
        helper.addSourceLines(
                        "test/Bar.java",
                        "package test;",
                        "import io.github.tjkdev1.customquesting.HotPath;",
                        "class Bar {",
                        "  @HotPath",
                        "  // BUG: Diagnostic contains: No JMH benchmark covers test.Bar#run",
                        "  void run() {}",
                        "}")
                .doTest();
    }

    @Test
    void coversOutsideABenchmarkMethodDoesNotCount() {
        helper.addSourceLines(
                        "test/Foo.java",
                        "package test;",
                        "import io.github.tjkdev1.customquesting.HotPath;",
                        "class Foo {",
                        "  @HotPath",
                        "  // BUG: Diagnostic contains: No JMH benchmark covers test.Foo#setUp",
                        "  void setUp() {}",
                        "}")
                .doTest();
    }

    @Test
    void hotPathWithoutBenchmarkSourcesFails() {
        CompilationTestHelper.newInstance(HotPathCheck.class, getClass())
                .addSourceLines(
                        "io/github/tjkdev1/customquesting/HotPath.java",
                        "package io.github.tjkdev1.customquesting;",
                        "public @interface HotPath {}")
                .addSourceLines(
                        "test/Foo.java",
                        "package test;",
                        "import io.github.tjkdev1.customquesting.HotPath;",
                        "class Foo {",
                        "  @HotPath",
                        "  // BUG: Diagnostic contains: No JMH benchmark covers test.Foo#run",
                        "  void run() {}",
                        "}")
                .doTest();
    }

    @Test
    void coversAcceptsQualifiedNamesAndArrays() {
        helper.addSourceLines(
                        "test/Foo.java",
                        "package test;",
                        "import io.github.tjkdev1.customquesting.HotPath;",
                        "class Foo {",
                        "  @HotPath",
                        "  void tick() {}",
                        "  @HotPath",
                        "  void other() {}",
                        "}")
                .doTest();
    }
}
