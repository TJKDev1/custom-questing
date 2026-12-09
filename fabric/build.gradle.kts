plugins {
    id("net.fabricmc.fabric-loom-remap")
}

version = "$version+${libs.versions.minecraft.get()}-fabric"
base.archivesName = "customquesting"

dependencies {
    minecraft(libs.minecraft)
    mappings(loom.officialMojangMappings())
    modImplementation(libs.fabric.loader)
    modImplementation(libs.fabric.api)
    modCompileOnly(libs.fabric.permissions.api)
    modCompileOnly(libs.ftb.teams.fabric) { isTransitive = false }
    modCompileOnly(libs.architectury.fabric) { isTransitive = false }
}

loom {
    runs {
        named("client") { runDirectory = file("run/client") }
        named("server") { runDirectory = file("run/server") }
    }
}

// Adds the gametest source set, the gameTest run, and makes check depend on runGameTest.
fabricApi {
    configureTests {
        createSourceSet = true
        enableClientGameTests = false
    }
}

// FTB Teams is on the GameTest classpath, and only this run leaves it enabled, so the others run with no team mod. It
// inherits gameTest's system properties as a live copy, so it sets the list of disabled mods to empty.
loom.runs.register("gameTestWithFtbTeams") {
    inherit(loom.runs.getByName("gameTest"))
    property("fabric.debug.disableModIds", "")
    runDirectory = file("build/run/gameTestWithFtbTeams")
}

loom.runs.named("gameTest") {
    property("fabric.debug.disableModIds", "ftbteams")
}

// The same GameTests with fabric-permissions-api disabled, so permission checks take the fallback to permission levels.
loom.runs.register("gameTestWithoutPermissionsApi") {
    inherit(loom.runs.getByName("gameTest"))
    property("fabric.debug.disableModIds", "fabric-permissions-api-v0,ftbteams")
    runDirectory = file("build/run/gameTestWithoutPermissionsApi")
}

tasks.check { dependsOn("runGameTestWithoutPermissionsApi", "runGameTestWithFtbTeams") }

dependencies {
    "modGametestImplementation"(fabricApi.module("fabric-gametest-api-v1", libs.versions.fabric.api.get()))
    "modGametestImplementation"(libs.fabric.permissions.api)
    "modGametestImplementation"(libs.ftb.teams.fabric) { isTransitive = false }
    "modGametestImplementation"(libs.architectury.fabric) { isTransitive = false }
    "modGametestRuntimeOnly"(libs.ftb.library.fabric) { isTransitive = false }
}

val commonJava = configurations.create("commonJava") { isCanBeConsumed = false }
val commonResources = configurations.create("commonResources") { isCanBeConsumed = false }
val commonGametestJava = configurations.create("commonGametestJava") { isCanBeConsumed = false }

dependencies {
    compileOnly(project(":common"))
    compileOnly(project(":common-exp"))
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
        "fabric_loader_version" to libs.versions.fabric.loader.get(),
        "fabric_api_version" to libs.versions.fabric.api.get(),
    )
    inputs.properties(properties)
    filesMatching("fabric.mod.json") { expand(properties) }
}
