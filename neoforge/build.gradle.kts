import net.neoforged.moddevgradle.dsl.ModModel

plugins {
    id("net.neoforged.moddev")
}

version = "$version+${libs.versions.minecraft.get()}-neoforge"
base.archivesName = "customquesting"

val gametest = sourceSets.create("gametest") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

// FML loads mods from a run's source set classpath, not from its additional runtime classpath, so the run with FTB Teams
// has a source set of its own.
val gametestWithFtbTeams = sourceSets.create("gametestWithFtbTeams")

configurations.named(gametestWithFtbTeams.runtimeClasspathConfigurationName) {
    extendsFrom(configurations[gametest.runtimeClasspathConfigurationName])
}

// A mod's id is its name in a container, so the GameTest classes join the mod through a second container that only the
// GameTest runs load.
val modWithGametests = objects.domainObjectContainer(ModModel::class.java).create("customquesting") {
    sourceSet(sourceSets.main.get())
    sourceSet(gametest)
}

neoForge {
    version = libs.versions.neoforge.get()
    addModdingDependenciesTo(gametest)
    addModdingDependenciesTo(gametestWithFtbTeams)
    runs {
        register("gameTest") {
            type = "gameTestServer"
            sourceSet = gametest
            gameDirectory = file("build/run/gameTest")
            systemProperty("neoforge.enabledGameTestNamespaces", "customquesting")
            loadedMods = setOf(modWithGametests)
        }
        // The same GameTests with FTB Teams installed; the other run has no team mod.
        register("gameTestWithFtbTeams") {
            type = "gameTestServer"
            sourceSet = gametestWithFtbTeams
            gameDirectory = file("build/run/gameTestWithFtbTeams")
            systemProperty("neoforge.enabledGameTestNamespaces", "customquesting")
            loadedMods = setOf(modWithGametests)
        }
        register("client") {
            client()
            gameDirectory = file("run/client")
        }
        register("server") {
            server()
            gameDirectory = file("run/server")
        }
    }
    mods {
        register("customquesting") {
            sourceSet(sourceSets.main.get())
        }
    }
}

tasks.check { dependsOn("runGameTest", "runGameTestWithFtbTeams") }

val commonJava = configurations.create("commonJava") { isCanBeConsumed = false }
val commonResources = configurations.create("commonResources") { isCanBeConsumed = false }
val commonGametestJava = configurations.create("commonGametestJava") { isCanBeConsumed = false }

dependencies {
    compileOnly(project(":common"))
    compileOnly(project(":common-exp"))
    compileOnly(libs.ftb.teams.neoforge) { isTransitive = false }
    compileOnly(libs.architectury.neoforge) { isTransitive = false }
    "gametestCompileOnly"(libs.ftb.teams.neoforge) { isTransitive = false }
    "gametestWithFtbTeamsRuntimeOnly"(libs.ftb.teams.neoforge) { isTransitive = false }
    "gametestWithFtbTeamsRuntimeOnly"(libs.ftb.library.neoforge) { isTransitive = false }
    "gametestWithFtbTeamsRuntimeOnly"(libs.architectury.neoforge) { isTransitive = false }
    testImplementation(testFixtures(project(":common")))
    commonJava(project(":common", "commonJava"))
    commonJava(project(":common-exp", "commonJava"))
    commonJava(project(":compat-ftbteams", "commonJava"))
    commonResources(project(":common", "commonResources"))
    commonResources(project(":common-exp", "commonResources"))
    commonResources(project(":compat-ftbteams", "commonResources"))
    commonGametestJava(project(":common", "commonGametestJava"))
    commonGametestJava(project(":compat-ftbteams", "commonGametestJava"))
}

tasks.compileJava { source(commonJava) }
tasks.named<JavaCompile>("compileGametestJava") { source(commonGametestJava) }

tasks.processResources {
    from(commonResources)
    val properties = mapOf(
        "version" to project.version,
        "minecraft_version" to libs.versions.minecraft.get(),
        "neoforge_version" to libs.versions.neoforge.get(),
    )
    inputs.properties(properties)
    filesMatching("META-INF/neoforge.mods.toml") { expand(properties) }
}
