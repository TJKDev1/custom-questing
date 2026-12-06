plugins {
    alias(libs.plugins.moddev) apply false
    alias(libs.plugins.loom) apply false
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "idea")

    repositories {
        mavenCentral()
    }

    dependencies {
        "compileOnly"(rootProject.libs.jspecify)
    }

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion = JavaLanguageVersion.of(21)
    }

    extensions.configure<org.gradle.plugins.ide.idea.model.IdeaModel> {
        module.isDownloadSources = true
    }
}
