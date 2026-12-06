pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net") { name = "Fabric" }
        gradlePluginPortal()
    }
}

rootProject.name = "custom-questing"

include("common", "common-exp", "neoforge", "fabric")
