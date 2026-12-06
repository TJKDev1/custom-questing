import net.ltgt.gradle.errorprone.errorprone

plugins {
    id("net.neoforged.moddev")
    `java-test-fixtures`
    id("info.solidsoft.pitest")
}

neoForge {
    neoFormVersion = libs.versions.neoform.get()
}

dependencies {
    testFixturesImplementation(libs.archunit.junit5)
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

artifacts {
    add(commonJava.name, sourceSets.main.get().java.sourceDirectories.singleFile)
    add(commonResources.name, sourceSets.main.get().resources.sourceDirectories.singleFile)
    add(commonGametestJava.name, gametest.java.sourceDirectories.singleFile)
}

val benchmarks = sourceSets.create("benchmarks") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

// JMH's annotation processor writes the benchmark harness, which isn't ours to fix or annotate.
tasks.named<JavaCompile>(benchmarks.compileJavaTaskName) {
    options.errorprone.excludedPaths = ".*/build/generated/sources/annotationProcessor/.*"
}

dependencies {
    testImplementation(libs.junit.jupiter)
    "benchmarksImplementation"(libs.jmh.core)
    "benchmarksAnnotationProcessor"(libs.jmh.generator)
    "gametestCompileOnly"(libs.jspecify)
}

pitest {
    pitestVersion = libs.versions.pitest.core
    junit5PluginVersion = libs.versions.pitest.junit5
    targetClasses = setOf("io.github.tjkdev1.customquesting.*")
    mutationThreshold = 80
    // Without this, PIT fails while common has no code it can mutate.
    failWhenNoMutations = false
    // ArchUnit reads class files from disk, so it never sees PIT's in-memory mutants.
    excludedTestClasses = setOf("io.github.tjkdev1.customquesting.archunit.*")
    timestampedReports = false
}

tasks.check {
    dependsOn(tasks.pitest, benchmarks.classesTaskName, gametest.classesTaskName)
}

tasks.register<JavaExec>("jmh") {
    description = "Runs the JMH benchmarks with the GC profiler, which reports allocations per operation."
    classpath = benchmarks.runtimeClasspath
    mainClass = "org.openjdk.jmh.Main"
    args("-prof", "gc")
}
