plugins {
    alias(libs.plugins.moddev) apply false
    alias(libs.plugins.loom) apply false
    alias(libs.plugins.pitest) apply false
}

val bannedMockingGroups = setOf(
    "org.mockito",
    "org.easymock",
    "org.powermock",
    "org.jmockit",
    "com.googlecode.jmockit",
    "io.mockk",
    "org.jmock",
)

subprojects {
    apply(plugin = "java")
    apply(plugin = "idea")

    repositories {
        mavenCentral()
    }

    dependencies {
        "compileOnly"(rootProject.libs.jspecify)
    }

    // Mocking is banned; see docs/CODE_STYLE.md#tests. The first check catches declared dependencies on
    // configurations that never resolve, the second catches transitive ones.
    configurations.configureEach {
        val configurationPath = "${project.path}:$name"
        dependencies.configureEach {
            if (group in bannedMockingGroups) {
                throw GradleException("$group:$name is declared on $configurationPath; mocking libraries are banned")
            }
        }
        resolutionStrategy.eachDependency {
            if (requested.group in bannedMockingGroups) {
                throw GradleException("${requested.group}:${requested.name} reached $configurationPath; mocking libraries are banned")
            }
        }
    }

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion = JavaLanguageVersion.of(21)
    }

    extensions.configure<org.gradle.plugins.ide.idea.model.IdeaModel> {
        module.isDownloadSources = true
    }
}
