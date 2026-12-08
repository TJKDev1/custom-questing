plugins {
    id("net.neoforged.moddev")
}

// Cross-loader, like common: compiled against vanilla's Mojang names. See docs/DESIGN.md#mod-integrations.
neoForge {
    neoFormVersion = libs.versions.neoform.get()
    addModdingDependenciesTo(sourceSets.test.get())
}

// Stands in for the mod's API jar, which a real module puts on compileOnly.
val examplemod = sourceSets.create("examplemod")

dependencies {
    compileOnly(project(":common"))
    compileOnly(examplemod.output)
    testImplementation(project(":common"))
    testImplementation(examplemod.output)
    testImplementation(testFixtures(project(":common")))
    testImplementation(libs.junit.jupiter)
    // NeoForm pins slf4j-api strictly to Minecraft's version, and ArchUnit asks for a newer one; see common.
    testImplementation(libs.slf4j.api) { version { strictly(libs.versions.slf4j.get()) } }
}

// Renamed so scripts/check_docs.py, which reads every .md file in the tree, skips the copy.
tasks.processTestResources {
    from(rootProject.file("docs/COMPAT.md")) { rename { "COMPAT.md.txt" } }
}
