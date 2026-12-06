plugins {
    id("net.neoforged.moddev")
    id("info.solidsoft.pitest")
}

neoForge {
    neoFormVersion = libs.versions.neoform.get()
}

val commonJava = configurations.consumable("commonJava")
val commonResources = configurations.consumable("commonResources")

artifacts {
    add(commonJava.name, sourceSets.main.get().java.sourceDirectories.singleFile)
    add(commonResources.name, sourceSets.main.get().resources.sourceDirectories.singleFile)
}

val benchmarks = sourceSets.create("benchmarks") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    "benchmarksImplementation"(libs.jmh.core)
    "benchmarksAnnotationProcessor"(libs.jmh.generator)
}

tasks.test {
    useJUnitPlatform()
}

pitest {
    pitestVersion = libs.versions.pitest.core
    junit5PluginVersion = libs.versions.pitest.junit5
    targetClasses = setOf("io.github.tjkdev1.customquesting.*")
    mutationThreshold = 80
    // Without this, PIT fails while common has no code it can mutate.
    failWhenNoMutations = false
    timestampedReports = false
}

tasks.check {
    dependsOn(tasks.pitest, benchmarks.classesTaskName)
}

tasks.register<JavaExec>("jmh") {
    description = "Runs the JMH benchmarks with the GC profiler, which reports allocations per operation."
    classpath = benchmarks.runtimeClasspath
    mainClass = "org.openjdk.jmh.Main"
    args("-prof", "gc")
}
