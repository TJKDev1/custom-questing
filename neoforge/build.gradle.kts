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

// FML loads mods from a run's source set classpath, not from its additional runtime classpath, so the run with each team
// mod, and the one with KubeJS, has a source set of its own.
val gametestWithFtbTeams = sourceSets.create("gametestWithFtbTeams")
val gametestWithOpenPartiesAndClaims = sourceSets.create("gametestWithOpenPartiesAndClaims")
val gametestWithArgonauts = sourceSets.create("gametestWithArgonauts")
val gametestWithKubeJs = sourceSets.create("gametestWithKubeJs")

listOf(gametestWithFtbTeams, gametestWithOpenPartiesAndClaims, gametestWithArgonauts, gametestWithKubeJs).forEach {
    configurations.named(it.runtimeClasspathConfigurationName) {
        extendsFrom(configurations[gametest.runtimeClasspathConfigurationName])
    }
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
    addModdingDependenciesTo(gametestWithOpenPartiesAndClaims)
    addModdingDependenciesTo(gametestWithArgonauts)
    addModdingDependenciesTo(gametestWithKubeJs)
    runs {
        register("gameTest") {
            type = "gameTestServer"
            sourceSet = gametest
            gameDirectory = file("build/run/gameTest")
            systemProperty("neoforge.enabledGameTestNamespaces", "customquesting")
            loadedMods = setOf(modWithGametests)
        }
        // The same GameTests with one team mod installed; gameTest has none.
        register("gameTestWithFtbTeams") {
            type = "gameTestServer"
            sourceSet = gametestWithFtbTeams
            gameDirectory = file("build/run/gameTestWithFtbTeams")
            systemProperty("neoforge.enabledGameTestNamespaces", "customquesting")
            loadedMods = setOf(modWithGametests)
        }
        register("gameTestWithOpenPartiesAndClaims") {
            type = "gameTestServer"
            sourceSet = gametestWithOpenPartiesAndClaims
            gameDirectory = file("build/run/gameTestWithOpenPartiesAndClaims")
            systemProperty("neoforge.enabledGameTestNamespaces", "customquesting")
            loadedMods = setOf(modWithGametests)
        }
        register("gameTestWithArgonauts") {
            type = "gameTestServer"
            sourceSet = gametestWithArgonauts
            gameDirectory = file("build/run/gameTestWithArgonauts")
            systemProperty("neoforge.enabledGameTestNamespaces", "customquesting")
            loadedMods = setOf(modWithGametests)
        }
        // The same GameTests with KubeJS installed and compat/kubejs's GameTest scripts in the game directory.
        register("gameTestWithKubeJs") {
            type = "gameTestServer"
            sourceSet = gametestWithKubeJs
            gameDirectory = file("build/run/gameTestWithKubeJs")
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

tasks.check {
    dependsOn(
        "runGameTest",
        "runGameTestWithFtbTeams",
        "runGameTestWithOpenPartiesAndClaims",
        "runGameTestWithArgonauts",
        "runGameTestWithKubeJs")
}

val commonJava = configurations.create("commonJava") { isCanBeConsumed = false }
val commonResources = configurations.create("commonResources") { isCanBeConsumed = false }
val commonGametestJava = configurations.create("commonGametestJava") { isCanBeConsumed = false }
val kubeJsGametestScripts = configurations.create("kubeJsGametestScripts") { isCanBeConsumed = false }

dependencies {
    compileOnly(project(":common"))
    compileOnly(project(":common-exp"))
    compileOnly(libs.ftb.teams.neoforge) { isTransitive = false }
    compileOnly(libs.architectury.neoforge) { isTransitive = false }
    compileOnly(libs.odyssey.allies.neoforge) { isTransitive = false }
    "gametestCompileOnly"(libs.ftb.teams.neoforge) { isTransitive = false }
    "gametestCompileOnly"(libs.odyssey.allies.neoforge) { isTransitive = false }
    "gametestWithFtbTeamsRuntimeOnly"(libs.ftb.teams.neoforge) { isTransitive = false }
    "gametestWithFtbTeamsRuntimeOnly"(libs.ftb.library.neoforge) { isTransitive = false }
    "gametestWithFtbTeamsRuntimeOnly"(libs.architectury.neoforge) { isTransitive = false }
    compileOnly(libs.openpartiesandclaims.neoforge) { isTransitive = false }
    "gametestCompileOnly"(libs.openpartiesandclaims.neoforge) { isTransitive = false }
    "gametestWithOpenPartiesAndClaimsRuntimeOnly"(libs.openpartiesandclaims.neoforge) { isTransitive = false }
    "gametestWithArgonautsRuntimeOnly"(libs.odyssey.allies.neoforge) { isTransitive = false }
    "gametestWithArgonautsRuntimeOnly"(libs.resourcefullib.neoforge) { isTransitive = false }
    compileOnly(libs.kubejs.neoforge) { isTransitive = false }
    compileOnly(libs.rhino) { isTransitive = false }
    "gametestCompileOnly"(libs.kubejs.neoforge) { isTransitive = false }
    "gametestWithKubeJsRuntimeOnly"(libs.kubejs.neoforge) { isTransitive = false }
    "gametestWithKubeJsRuntimeOnly"(libs.rhino) { isTransitive = false }
    testImplementation(testFixtures(project(":common")))
    commonJava(project(":common", "commonJava"))
    commonJava(project(":common-exp", "commonJava"))
    commonJava(project(":compat-ftbteams", "commonJava"))
    commonJava(project(":compat-openpartiesandclaims", "commonJava"))
    commonJava(project(":compat-argonauts", "commonJava"))
    commonJava(project(":compat-kubejs", "commonJava"))
    commonResources(project(":common", "commonResources"))
    commonResources(project(":common-exp", "commonResources"))
    commonResources(project(":compat-ftbteams", "commonResources"))
    commonResources(project(":compat-openpartiesandclaims", "commonResources"))
    commonResources(project(":compat-argonauts", "commonResources"))
    commonResources(project(":compat-kubejs", "commonResources"))
    commonGametestJava(project(":common", "commonGametestJava"))
    commonGametestJava(project(":compat-ftbteams", "commonGametestJava"))
    commonGametestJava(project(":compat-openpartiesandclaims", "commonGametestJava"))
    commonGametestJava(project(":compat-argonauts", "commonGametestJava"))
    commonGametestJava(project(":compat-kubejs", "commonGametestJava"))
    kubeJsGametestScripts(project(":compat-kubejs", "gametestScripts"))
}

tasks.compileJava { source(commonJava) }
tasks.named<JavaCompile>("compileGametestJava") { source(commonGametestJava) }

// A sync, so files removed from compat/kubejs leave the run too. KubeJS writes the rest of the folder on its first start.
val copyKubeJsGametestScripts = tasks.register<Sync>("copyKubeJsGametestScripts") {
    from(kubeJsGametestScripts)
    into(layout.projectDirectory.dir("build/run/gameTestWithKubeJs/kubejs"))
    preserve { exclude("data/**", "server_scripts/**", "config/common.json") }
}

tasks.named("runGameTestWithKubeJs") { dependsOn(copyKubeJsGametestScripts) }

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
