plugins {
    id("net.fabricmc.fabric-loom-remap")
}

version = "$version+${libs.versions.minecraft.get()}-fabric"
base.archivesName = "customquesting"

dependencies {
    minecraft(libs.minecraft)
    mappings(loom.officialMojangMappings())
    modImplementation(libs.fabric.loader)
    // Only development runs register the UI test key, so players don't need Fabric API for it.
    for (module in listOf("fabric-key-binding-api-v1", "fabric-lifecycle-events-v1")) {
        modCompileOnly(fabricApi.module(module, libs.versions.fabric.api.get()))
        modLocalRuntime(fabricApi.module(module, libs.versions.fabric.api.get()))
    }
    // Without it, Fabric reads no assets from mod jars, so the dev client would show the test screen's lang keys.
    // See #62.
    modLocalRuntime(fabricApi.module("fabric-resource-loader-v0", libs.versions.fabric.api.get()))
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

dependencies {
    "modGametestImplementation"(fabricApi.module("fabric-gametest-api-v1", libs.versions.fabric.api.get()))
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
    )
    inputs.properties(properties)
    filesMatching("fabric.mod.json") { expand(properties) }
}
