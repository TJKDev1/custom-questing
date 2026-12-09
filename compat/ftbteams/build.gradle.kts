plugins {
    id("net.neoforged.moddev")
}

// Cross-loader, like common: compiled against vanilla's Mojang names. See docs/DESIGN.md#mod-integrations.
neoForge {
    neoFormVersion = libs.versions.neoform.get()
    addModdingDependenciesTo(sourceSets.test.get())
}

// FTB Teams publishes its common jar in intermediary names, so the module compiles against the NeoForge jar, whose API
// is the same in Mojang's names.
dependencies {
    compileOnly(project(":common"))
    compileOnly(libs.ftb.teams.neoforge) { isTransitive = false }
    compileOnly(libs.architectury.neoforge) { isTransitive = false }
    testImplementation(project(":common"))
    testImplementation(libs.ftb.teams.neoforge) { isTransitive = false }
    testImplementation(libs.architectury.neoforge) { isTransitive = false }
    testImplementation(testFixtures(project(":common")))
    testImplementation(libs.junit.jupiter)
    // NeoForm pins slf4j-api strictly to Minecraft's version, and ArchUnit asks for a newer one; see common.
    testImplementation(libs.slf4j.api) { version { strictly(libs.versions.slf4j.get()) } }
}

// Compiled here so the checks run on it, against common's GameTest sources, as the loaders compile it.
val gametest = sourceSets.create("gametest") {
    compileClasspath += sourceSets.main.get().output
}

neoForge {
    addModdingDependenciesTo(gametest)
}

val commonGametestSources = configurations.create("commonGametestSources") { isCanBeConsumed = false }

dependencies {
    "gametestCompileOnly"(project(":common"))
    "gametestCompileOnly"(libs.ftb.teams.neoforge) { isTransitive = false }
    commonGametestSources(project(":common", "commonGametestJava"))
}

tasks.named<JavaCompile>("compileGametestJava") { source(commonGametestSources) }

// The loaders compile these into their own source sets, as they do common's.
val commonJava = configurations.consumable("commonJava")
val commonResources = configurations.consumable("commonResources")
val commonGametestJava = configurations.consumable("commonGametestJava")

artifacts {
    add(commonJava.name, sourceSets.main.get().java.sourceDirectories.singleFile)
    add(commonResources.name, sourceSets.main.get().resources.sourceDirectories.singleFile)
    add(commonGametestJava.name, gametest.java.sourceDirectories.singleFile)
}

// Renamed so scripts/check_docs.py, which reads every .md file in the tree, skips the copy.
tasks.processTestResources {
    from(rootProject.file("docs/COMPAT.md")) { rename { "COMPAT.md.txt" } }
}
