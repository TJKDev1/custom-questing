pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net") { name = "Fabric" }
        gradlePluginPortal()
    }
}

rootProject.name = "custom-questing"

include("common", "common-exp", "neoforge", "fabric", "errorprone-checks")

// Each mod integration is its own project in compat/<modid>/; see docs/DESIGN.md#mod-integrations.
include("compat-examplemod")
project(":compat-examplemod").projectDir = file("compat/examplemod")
include("compat-ftbteams")
project(":compat-ftbteams").projectDir = file("compat/ftbteams")
include("compat-openpartiesandclaims")
project(":compat-openpartiesandclaims").projectDir = file("compat/openpartiesandclaims")
include("compat-argonauts")
project(":compat-argonauts").projectDir = file("compat/argonauts")
include("compat-kubejs")
project(":compat-kubejs").projectDir = file("compat/kubejs")
