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
    modCompileOnly(libs.openpartiesandclaims.fabric) { isTransitive = false }
    modCompileOnly(libs.odyssey.allies.fabric) { isTransitive = false }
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

// FTB Teams and Open Parties and Claims are on the GameTest classpath, and each has a run that leaves only it enabled.
// A run inherits gameTest's system properties as a live copy, so each sets its own list of disabled mods. Argonauts
// gets a classpath of its own instead: Open Parties and Claims turns on its support for an older Argonauts API whenever
// Argonauts' classes are present, enabled or not, and that support crashes on login with Odyssey Allies 2.0.0.
val gametest = sourceSets["gametest"]
val gametestWithArgonauts = sourceSets.create("gametestWithArgonauts") {
    runtimeClasspath += gametest.runtimeClasspath + gametest.output
}
loom.createRemapConfigurations(gametestWithArgonauts)

loom.runs.register("gameTestWithFtbTeams") {
    inherit(loom.runs.getByName("gameTest"))
    property("fabric.debug.disableModIds", "openpartiesandclaims")
    runDirectory = file("build/run/gameTestWithFtbTeams")
}

loom.runs.register("gameTestWithOpenPartiesAndClaims") {
    inherit(loom.runs.getByName("gameTest"))
    property("fabric.debug.disableModIds", "ftbteams")
    runDirectory = file("build/run/gameTestWithOpenPartiesAndClaims")
}

loom.runs.register("gameTestWithArgonauts") {
    inherit(loom.runs.getByName("gameTest"))
    source(gametestWithArgonauts)
    property("fabric.debug.disableModIds", "ftbteams,openpartiesandclaims")
    runDirectory = file("build/run/gameTestWithArgonauts")
}

loom.runs.named("gameTest") {
    property("fabric.debug.disableModIds", "ftbteams,openpartiesandclaims")
}

// The same GameTests with fabric-permissions-api disabled, so permission checks take the fallback to permission levels.
loom.runs.register("gameTestWithoutPermissionsApi") {
    inherit(loom.runs.getByName("gameTest"))
    property("fabric.debug.disableModIds", "fabric-permissions-api-v0,ftbteams,openpartiesandclaims")
    runDirectory = file("build/run/gameTestWithoutPermissionsApi")
}

tasks.check {
    dependsOn(
        "runGameTestWithoutPermissionsApi",
        "runGameTestWithFtbTeams",
        "runGameTestWithOpenPartiesAndClaims",
        "runGameTestWithArgonauts")
}

dependencies {
    "modGametestImplementation"(fabricApi.module("fabric-gametest-api-v1", libs.versions.fabric.api.get()))
    "modGametestImplementation"(libs.fabric.permissions.api)
    "modGametestImplementation"(libs.ftb.teams.fabric) { isTransitive = false }
    "modGametestImplementation"(libs.architectury.fabric) { isTransitive = false }
    "modGametestRuntimeOnly"(libs.ftb.library.fabric) { isTransitive = false }
    "modGametestImplementation"(libs.openpartiesandclaims.fabric) { isTransitive = false }
    "modGametestRuntimeOnly"(libs.forge.config.api.port.fabric) { isTransitive = false }
    "gametestRuntimeOnly"(libs.night.config.core)
    "gametestRuntimeOnly"(libs.night.config.toml)
    "modGametestCompileOnly"(libs.odyssey.allies.fabric) { isTransitive = false }
    "modGametestWithArgonautsRuntimeOnly"(libs.odyssey.allies.fabric) { isTransitive = false }
    "modGametestWithArgonautsRuntimeOnly"(libs.resourcefullib.fabric) { isTransitive = false }
    "modGametestWithArgonautsRuntimeOnly"(libs.olympus.fabric) { isTransitive = false }
    "gametestWithArgonautsRuntimeOnly"(libs.bytecodecs)
    "gametestWithArgonautsRuntimeOnly"(libs.yabn)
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
    commonJava(project(":compat-openpartiesandclaims", "commonJava"))
    commonJava(project(":compat-argonauts", "commonJava"))
    commonResources(project(":common", "commonResources"))
    commonResources(project(":common-exp", "commonResources"))
    commonResources(project(":compat-ftbteams", "commonResources"))
    commonResources(project(":compat-openpartiesandclaims", "commonResources"))
    commonResources(project(":compat-argonauts", "commonResources"))
    commonGametestJava(project(":common", "commonGametestJava"))
    commonGametestJava(project(":compat-ftbteams", "commonGametestJava"))
    commonGametestJava(project(":compat-openpartiesandclaims", "commonGametestJava"))
    commonGametestJava(project(":compat-argonauts", "commonGametestJava"))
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
