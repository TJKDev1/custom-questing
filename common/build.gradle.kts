import net.ltgt.gradle.errorprone.errorprone

plugins {
    id("net.neoforged.moddev")
    `java-test-fixtures`
    id("info.solidsoft.pitest")
}

neoForge {
    neoFormVersion = libs.versions.neoform.get()
}

repositories {
    maven("https://maven.fabricmc.net") {
        name = "Fabric"
        content { includeGroup("net.fabricmc") }
    }
}

dependencies {
    testFixturesImplementation(libs.archunit.junit5)
    // The mixins in ..mixin.. target only vanilla classes. Both loaders ship Mixin and MixinExtras and compile these
    // sources into their own jar.
    compileOnly(libs.sponge.mixin)
    compileOnly(libs.mixinextras.common)
}

val commonJava = configurations.consumable("commonJava")
val commonResources = configurations.consumable("commonResources")
val commonGametestJava = configurations.consumable("commonGametestJava")

// GameTest code shared by both loaders. Each loader compiles it into its own gametest source set; compiling it here
// too runs the checks on it once without a loader.
val gametest = sourceSets.create("gametest") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

neoForge {
    addModdingDependenciesTo(gametest)
    addModdingDependenciesTo(sourceSets.test.get())
}

// Files the web editor reads too, as test resources: the JSON schemas in format/schema/ (theme.json) and the shared
// fixtures in format/fixtures/ (layout/wrap.json).
// The scale fixture's 10,000 files are read from format/fixtures/scale/ by the benchmarks, never by tests.
sourceSets.test {
    resources.srcDirs(rootProject.file("format/schema"), rootProject.file("format/fixtures"))
    resources.exclude("scale/**")
}

// The editor schema fragments, at the jar path COMPAT.md#editor-schema-fragments gives, with the defs.json they and
// it refer to each other through, and the book, chapter and quest schemas CanonicalWriter reads key order from.
val schemaFragments = tasks.register<Sync>("schemaFragments") {
    into(layout.buildDirectory.dir("schemaFragments"))
    from(rootProject.file("format/schema")) {
        include("defs.json", "book.json", "chapter.json", "quest.json", "task/**", "reward/**")
        into("assets/customquesting/customquesting/schema")
    }
}

artifacts {
    add(commonJava.name, sourceSets.main.get().java.sourceDirectories.singleFile)
    add(commonResources.name, sourceSets.main.get().resources.sourceDirectories.singleFile)
    add(commonResources.name, layout.buildDirectory.dir("schemaFragments")) { builtBy(schemaFragments) }
    add(commonGametestJava.name, gametest.java.sourceDirectories.singleFile)
}

val benchmarks = sourceSets.create("benchmarks") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

neoForge {
    addModdingDependenciesTo(benchmarks)
}

// JMH's annotation processor writes the benchmark harness, which isn't ours to fix or annotate.
tasks.named<JavaCompile>(benchmarks.compileJavaTaskName) {
    options.errorprone.excludedPaths = ".*/build/generated/sources/annotationProcessor/.*"
}

dependencies {
    testRuntimeOnly(files(schemaFragments))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.json.schema.validator)
    // The test source set has Minecraft's libraries, and NeoForm pins slf4j-api strictly to Minecraft's version, but
    // ArchUnit asks for a newer one. A strict version on a direct dependency wins over both; ArchUnit runs on any 2.0.x.
    testImplementation(libs.slf4j.api) { version { strictly(libs.versions.slf4j.get()) } }
    "benchmarksRuntimeOnly"(files(schemaFragments))
    "benchmarksImplementation"(libs.jmh.core)
    "benchmarksAnnotationProcessor"(libs.jmh.generator)
}

pitest {
    pitestVersion = libs.versions.pitest.core
    junit5PluginVersion = libs.versions.pitest.junit5
    targetClasses = setOf("io.github.tjkdev1.customquesting.*")
    mutationThreshold = 80
    // ArchUnit reads class files from disk, so it never sees PIT's in-memory mutants.
    excludedTestClasses = setOf("io.github.tjkdev1.customquesting.archunit.*")
    // Mixins run only inside a loader, so the GameTests cover them.
    excludedClasses = setOf("io.github.tjkdev1.customquesting.mixin.*")
    timestampedReports = false
}

// PIT's minions bootstrap Minecraft, whose log4j setup writes logs/ in the working directory; keep it out of the source tree.
tasks.pitest {
    workingDir = temporaryDir
    // Unlike Test, JavaExec doesn't create its working directory, and clean deletes it after configuration.
    doFirst { workingDir.mkdirs() }
}

tasks.check {
    dependsOn(tasks.pitest, benchmarks.classesTaskName, gametest.classesTaskName)
}

val jmh = tasks.register<JavaExec>("jmh") {
    description = "Runs the JMH benchmarks with the GC profiler, which reports allocations per operation."
    mainClass = "org.openjdk.jmh.Main"
    args("-prof", "gc")
}

// Allocations per operation settle once the JIT compiles the benchmark, so short iterations measure them; time
// doesn't settle that fast, which is why this task's ns/op numbers mean nothing. CriterionTaskBenchmark.dispatch is
// left out: the vanilla code it copies allocates 0 or 40 B per event at the same listener count, depending on what
// the JIT's escape analysis removes in that fork.
val jmhAllocations = tasks.register<JavaExec>("jmhAllocations") {
    description = "Runs the JMH benchmarks briefly and writes allocations per operation for scripts/check_allocations.py."
    mainClass = "org.openjdk.jmh.Main"
    val results = layout.buildDirectory.file("jmh/allocations.json")
    outputs.file(results)
    args("-prof", "gc", "-f", "1", "-wi", "3", "-w", "500ms", "-i", "3", "-r", "500ms", "-rf", "json")
    args("-e", "CriterionTaskBenchmark.dispatch")
    // Loading 10,000 quests allocates more as the book format grows; the nightly benchmarks report it.
    args("-e", "ScaleBenchmark", "-e", "ReloadBenchmark")
    argumentProviders.add { listOf("-rff", results.get().asFile.absolutePath) }
    // A failed run must not leave an older run's results for the check to read.
    doFirst { results.get().asFile.delete() }
}

val scaleFixture = rootProject.file("format/fixtures/scale")

// Writes format/fixtures/scale/ from a fixed seed. See docs/DESIGN.md#scale.
tasks.register<JavaExec>("scaleFixture") {
    description = "Writes the 10,000-quest scale fixture to format/fixtures/scale/, or to -PscaleFixture=<folder>."
    classpath = benchmarks.runtimeClasspath
    mainClass = "io.github.tjkdev1.customquesting.quest.ScaleFixture"
    val folder = providers.gradleProperty("scaleFixture").map { file(it) }.orElse(scaleFixture)
    // Any seed works; changing it rewrites every file.
    argumentProviders.add { listOf(folder.get().absolutePath, "8") }
    workingDir = temporaryDir
    doFirst {
        val target = folder.get()
        val mcmeta = target.resolve("pack.mcmeta")
        val isFixture = mcmeta.isFile && mcmeta.readText().contains("\"Custom Questing scale fixture\"")
        if (!isFixture && target.list().orEmpty().isNotEmpty()) {
            throw GradleException("$target isn't empty and isn't a scale fixture, so scaleFixture won't delete it.")
        }
        target.deleteRecursively()
        workingDir.mkdirs()
    }
}

// Fails above the memory budget in docs/DESIGN.md#budgets.
val scaleMemory = tasks.register<JavaExec>("scaleMemory") {
    description = "Measures the heap held by the loaded scale fixture against its budget."
    mainClass = "io.github.tjkdev1.customquesting.pack.ScaleMemory"
}

listOf(jmh, scaleMemory).forEach {
    it.configure { systemProperty("customquesting.scaleFixture", scaleFixture.absolutePath) }
}

listOf(jmh, jmhAllocations, scaleMemory).forEach {
    it.configure {
        classpath = benchmarks.runtimeClasspath
        // Benchmarks that bootstrap Minecraft write logs/ in the working directory, as PIT's minions do.
        workingDir = temporaryDir
        doFirst { workingDir.mkdirs() }
    }
}
