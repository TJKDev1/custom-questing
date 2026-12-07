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

// The same GameTests with fabric-permissions-api disabled, so permission checks take the fallback to permission levels.
loom.runs.register("gameTestWithoutPermissionsApi") {
    inherit(loom.runs.getByName("gameTest"))
    property("fabric.debug.disableModIds", "fabric-permissions-api-v0")
    runDirectory = file("build/run/gameTestWithoutPermissionsApi")
}

tasks.check { dependsOn("runGameTestWithoutPermissionsApi") }

dependencies {
    "modGametestImplementation"(fabricApi.module("fabric-gametest-api-v1", libs.versions.fabric.api.get()))
    "modGametestImplementation"(libs.fabric.permissions.api)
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
    commonResources(project(":common", "commonResources"))
    commonResources(project(":common-exp", "commonResources"))
    commonGametestJava(project(":common", "commonGametestJava"))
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
