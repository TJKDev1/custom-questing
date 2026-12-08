// The javac internals Error Prone's API exposes, which a check compiles against and its tests run against.
val javacPackages = listOf("api", "code", "comp", "file", "main", "model", "parser", "processing", "tree", "util")

dependencies {
    compileOnly(libs.errorprone.check.api)
    testImplementation(libs.errorprone.check.api)
    testImplementation(libs.errorprone.test.helpers)
    testImplementation(libs.junit.jupiter)
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.addAll(javacPackages.map { "--add-exports=jdk.compiler/com.sun.tools.javac.$it=ALL-UNNAMED" })
}

tasks.test {
    jvmArgs(javacPackages.map { "--add-opens=jdk.compiler/com.sun.tools.javac.$it=ALL-UNNAMED" })
}
