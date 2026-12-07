plugins {
    id("net.neoforged.moddev")
    id("info.solidsoft.pitest")
}

neoForge {
    neoFormVersion = libs.versions.neoform.get()
}

dependencies {
    compileOnly(project(":common"))
    testImplementation(testFixtures(project(":common")))
    testImplementation(libs.junit.jupiter)
}

val commonJava = configurations.consumable("commonJava")
val commonResources = configurations.consumable("commonResources")

artifacts {
    add(commonJava.name, sourceSets.main.get().java.sourceDirectories.singleFile)
    add(commonResources.name, sourceSets.main.get().resources.sourceDirectories.singleFile)
}

// The same mutation threshold as common; see docs/CODE_STYLE.md#tests.
pitest {
    pitestVersion = libs.versions.pitest.core
    junit5PluginVersion = libs.versions.pitest.junit5
    targetClasses = setOf("io.github.tjkdev1.customquesting.*")
    mutationThreshold = 80
    // ArchUnit reads class files from disk, so it never sees PIT's in-memory mutants.
    excludedTestClasses = setOf("io.github.tjkdev1.customquesting.archunit.*")
    timestampedReports = false
}

tasks.check {
    dependsOn(tasks.pitest)
}
