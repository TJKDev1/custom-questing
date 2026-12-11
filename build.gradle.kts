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

// Mocking is banned; see docs/CODE_STYLE.md#tests. The first check catches declared dependencies on configurations
// that never resolve, the second catches transitive ones. Gradle resolves this script's own classpath before running
// it, so the last check reads what that resolution found.
fun Configuration.banMocking(configurationPath: String) {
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

allprojects {
    configurations.configureEach { banMocking("${project.path.removeSuffix(":")}:$name") }
}

subprojects {
    buildscript.configurations.configureEach { banMocking("${project.path}:buildscript:$name") }
}

buildscript.configurations["classpath"].incoming.resolutionResult.allComponents.forEach { component ->
    val module = component.moduleVersion
    if (module != null && module.group in bannedMockingGroups) {
        throw GradleException("${module.group}:${module.name} reached :buildscript:classpath; mocking libraries are banned")
    }
}

// As an input, the directories make the test task depend on their compile tasks, and the build cache key leaves out
// their absolute paths. A systemProperty string does neither.
class ClassesProperty(
    @get:Input val property: String,
    @get:Classpath val classesDirs: FileCollection,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-D$property=${classesDirs.asPath}")
}

// HotPathCheck reads which @HotPath methods the benchmarks cover from their sources, so a changed benchmark has to
// recompile the code it covers. A URI keeps spaces out of the option, which the Error Prone plugin rejects.
class BenchmarkSources(
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) val directory: File,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-XepOpt:HotPathCheck:BenchmarkSources=${directory.toURI()}")
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "idea")
    apply(plugin = "checkstyle")
    apply(plugin = "com.diffplug.spotless")
    apply(plugin = "net.ltgt.errorprone")

    repositories {
        mavenCentral()
        // FTB Teams and the mods it requires aren't on Maven Central.
        exclusiveContent {
            forRepository { maven("https://maven.ftb.dev/releases") { name = "FTB" } }
            filter { includeGroup("dev.ftb.mods") }
        }
        exclusiveContent {
            forRepository { maven("https://maven.architectury.dev") { name = "Architectury" } }
            filter { includeGroup("dev.architectury") }
        }
        // Open Parties and Claims and Forge Config API Port publish only to Modrinth and CurseForge.
        exclusiveContent {
            forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
            filter { includeGroup("maven.modrinth") }
        }
        // Odyssey Allies and the Team Resourceful libraries it needs aren't on Maven Central either.
        exclusiveContent {
            forRepository { maven("https://maven.teamresourceful.com/repository/maven-public") { name = "Team Resourceful" } }
            filter {
                includeGroup("earth.terrarium.odyssey_allies")
                includeGroup("com.teamresourceful.resourcefullib")
                includeGroup("com.teamresourceful")
                includeGroup("earth.terrarium.olympus")
            }
        }
        exclusiveContent {
            forRepository { maven("https://maven.latvian.dev/releases") { name = "KubeJS" } }
            filter { includeGroup("dev.latvian.mods") }
        }
    }

    dependencies {
        "errorprone"(rootProject.libs.errorprone.core)
        "errorprone"(rootProject.libs.nullaway)
        if (project.path != ":errorprone-checks") {
            "errorprone"(project(":errorprone-checks"))
        }
        "testImplementation"(platform(rootProject.libs.junit.bom))
        "testImplementation"(rootProject.libs.archunit.junit5)
        "testRuntimeOnly"(rootProject.libs.junit.platform.launcher)
    }

    // NullAway needs @NullMarked on every package, in every source set. API types that aren't frozen carry
    // @ApiStatus.Experimental, and the loaders compile common's sources.
    the<SourceSetContainer>().configureEach {
        dependencies.add(compileOnlyConfigurationName, rootProject.libs.jspecify)
        dependencies.add(compileOnlyConfigurationName, rootProject.libs.jetbrains.annotations)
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
            // The loaders compile common's sources, so they need common's benchmarks too.
            errorproneArgumentProviders.add(BenchmarkSources(rootProject.file("common/src/benchmarks/java")))
        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        // Loom points log4j at logs/ in the working directory; keep that out of the source tree.
        workingDir = temporaryDir
        val sourceSets = project.the<SourceSetContainer>()
        jvmArgumentProviders.add(ClassesProperty("customquesting.mainClasses", sourceSets["main"].output.classesDirs))
        jvmArgumentProviders.add(ClassesProperty(
            "customquesting.moduleClasses",
            project.files(project.provider { sourceSets.map { it.output.classesDirs } }),
        ))
    }
}
