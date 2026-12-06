import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

plugins {
    alias(libs.plugins.moddev) apply false
    alias(libs.plugins.loom) apply false
    alias(libs.plugins.pitest) apply false
    alias(libs.plugins.spotless) apply false
    alias(libs.plugins.errorprone) apply false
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

// As an input, the directories make the test task depend on every source set's compile task; a systemProperty string doesn't.
class ModuleClasses(@get:Classpath val classesDirs: FileCollection) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-Dcustomquesting.moduleClasses=${classesDirs.asPath}")
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "idea")
    apply(plugin = "checkstyle")
    apply(plugin = "com.diffplug.spotless")
    apply(plugin = "net.ltgt.errorprone")

    repositories {
        mavenCentral()
    }

    dependencies {
        "errorprone"(rootProject.libs.errorprone.core)
        "errorprone"(rootProject.libs.nullaway)
        "testImplementation"(platform(rootProject.libs.junit.bom))
        "testImplementation"(rootProject.libs.archunit.junit5)
        "testRuntimeOnly"(rootProject.libs.junit.platform.launcher)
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

    // NullAway needs @NullMarked on every package, in every source set.
    the<SourceSetContainer>().configureEach {
        dependencies.add(compileOnlyConfigurationName, rootProject.libs.jspecify)
    }

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion = JavaLanguageVersion.of(21)
    }

    extensions.configure<org.gradle.plugins.ide.idea.model.IdeaModel> {
        module.isDownloadSources = true
    }

    extensions.configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        java {
            palantirJavaFormat(rootProject.libs.versions.palantir.java.format.get())
        }
    }

    extensions.configure<CheckstyleExtension> {
        toolVersion = rootProject.libs.versions.checkstyle.get()
        configDirectory = rootProject.layout.projectDirectory.dir("config/checkstyle")
        maxWarnings = 0
    }

    tasks.withType<JavaCompile>().configureEach {
        options.compilerArgs.add("-Werror")
        options.errorprone {
            check("NullAway", CheckSeverity.ERROR)
            check("RequireExplicitNullMarking", CheckSeverity.ERROR)
            option("NullAway:OnlyNullMarked", "true")
        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        // Loom points log4j at logs/ in the working directory; keep that out of the source tree.
        workingDir = temporaryDir
        val sourceSets = project.the<SourceSetContainer>()
        systemProperty("customquesting.mainClasses", sourceSets["main"].output.classesDirs.asPath)
        jvmArgumentProviders.add(ModuleClasses(project.files(project.provider { sourceSets.map { it.output.classesDirs } })))
    }
}
