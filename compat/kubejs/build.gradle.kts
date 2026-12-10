plugins {
    id("net.neoforged.moddev")
}

// KubeJS has no Fabric build for Minecraft 1.21.1, so the module compiles against NeoForge and only the NeoForge jar
// includes it. See docs/DESIGN.md#mod-integrations.
neoForge {
    version = libs.versions.neoforge.get()
    addModdingDependenciesTo(sourceSets.test.get())
}

dependencies {
    compileOnly(project(":common"))
    compileOnly(libs.kubejs.neoforge) { isTransitive = false }
    compileOnly(libs.rhino) { isTransitive = false }
    testImplementation(project(":common"))
    testImplementation(libs.kubejs.neoforge) { isTransitive = false }
    testImplementation(libs.rhino) { isTransitive = false }
    testImplementation(testFixtures(project(":common")))
    testImplementation(libs.junit.jupiter)
    // NeoForm pins slf4j-api strictly to Minecraft's version, and ArchUnit asks for a newer one; see common.
    testImplementation(libs.slf4j.api) { version { strictly(libs.versions.slf4j.get()) } }
}

// Compiled here so the checks run on it, against common's GameTest sources, as the NeoForge module compiles it.
val gametest = sourceSets.create("gametest") {
    compileClasspath += sourceSets.main.get().output
}

neoForge {
    addModdingDependenciesTo(gametest)
}

val commonGametestSources = configurations.create("commonGametestSources") { isCanBeConsumed = false }

dependencies {
    "gametestCompileOnly"(project(":common"))
    "gametestCompileOnly"(libs.kubejs.neoforge) { isTransitive = false }
    "gametestCompileOnly"(libs.rhino) { isTransitive = false }
    commonGametestSources(project(":common", "commonGametestJava"))
}

tasks.named<JavaCompile>("compileGametestJava") { source(commonGametestSources) }

// The NeoForge module compiles these into its own source sets, as it does common's, and copies the GameTest scripts
// into the game directory of its run with KubeJS.
val commonJava = configurations.consumable("commonJava")
val commonResources = configurations.consumable("commonResources")
val commonGametestJava = configurations.consumable("commonGametestJava")
val gametestScripts = configurations.consumable("gametestScripts")

artifacts {
    add(commonJava.name, sourceSets.main.get().java.sourceDirectories.singleFile)
    add(commonResources.name, sourceSets.main.get().resources.sourceDirectories.singleFile)
    add(commonGametestJava.name, gametest.java.sourceDirectories.singleFile)
    add(gametestScripts.name, file("src/gametest/kubejs"))
}

// Renamed so scripts/check_docs.py, which reads every .md file in the tree, skips the copy.
tasks.processTestResources {
    from(rootProject.file("docs/COMPAT.md")) { rename { "COMPAT.md.txt" } }
}
