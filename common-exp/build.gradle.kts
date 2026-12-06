plugins {
    id("net.neoforged.moddev")
}

neoForge {
    neoFormVersion = libs.versions.neoform.get()
}

dependencies {
    compileOnly(project(":common"))
    testImplementation(testFixtures(project(":common")))
}

val commonJava = configurations.consumable("commonJava")
val commonResources = configurations.consumable("commonResources")

artifacts {
    add(commonJava.name, sourceSets.main.get().java.sourceDirectories.singleFile)
    add(commonResources.name, sourceSets.main.get().resources.sourceDirectories.singleFile)
}
