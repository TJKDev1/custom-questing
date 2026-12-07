plugins {
    id("net.neoforged.moddev")
    id("info.solidsoft.pitest")
}

neoForge {
    neoFormVersion = libs.versions.neoform.get()
    addModdingDependenciesTo(sourceSets.test.get())
}

dependencies {
    compileOnly(project(":common"))
    testImplementation(testFixtures(project(":common")))
    testImplementation(libs.junit.jupiter)
    // As in common: NeoForm pins slf4j-api strictly to Minecraft's version, and ArchUnit asks for a newer one.
    testImplementation(libs.slf4j.api) { version { strictly(libs.versions.slf4j.get()) } }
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

// PIT's minions load Minecraft's log4j setup, which writes logs/ in the working directory; keep it out of the source
// tree.
tasks.pitest {
    workingDir = temporaryDir
    // Unlike Test, JavaExec doesn't create its working directory, and clean deletes it after configuration.
    doFirst { workingDir.mkdirs() }
}

tasks.check {
    dependsOn(tasks.pitest)
}
