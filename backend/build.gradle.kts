// Java backend of the Agent Security Sandbox port (docs/java-python-design.md).
// Dependencies are limited to the ones the owner approved on 23 Dec 2026: Jackson and JUnit 5.

plugins {
    java
    // Gradle's own plugin (no new dependency): `gradlew run --args="--port 8090"` starts the Tool Gateway.
    application
}

application {
    mainClass.set("io.github.alpha730.sandbox.app.GatewayMain")
}

// A second start script, bin/sandbox[.bat], for the experiment CLI (C++ sandbox_cli).
val sandboxCliScripts by tasks.registering(CreateStartScripts::class) {
    mainClass.set("io.github.alpha730.sandbox.cli.SandboxCli")
    applicationName = "sandbox"
    outputDir = layout.buildDirectory.dir("sandbox-cli-scripts").get().asFile
    classpath = files(tasks.named("jar")) + configurations.runtimeClasspath.get()
}

distributions {
    main {
        contents {
            from(sandboxCliScripts) {
                into("bin")
            }
        }
    }
}

tasks.named<JavaExec>("run") {
    workingDir = rootDir.parentFile
}

group = "io.github.alpha730"
version = "0.1.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("com.fasterxml.jackson.core:jackson-databind:2.18.2")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The web app's files (frontend/app, without its tests) and their list, /frontend/app/FILES: the
// server serves only the files on that list (docs/frontend-design.md §2). No build step: the files
// are copied as they are.
val appDir = rootDir.parentFile.resolve("frontend/app")
val appFileList by tasks.registering {
    val out = layout.buildDirectory.file("generated/app-files/frontend/app/FILES")
    inputs.dir(appDir)
    outputs.file(out)
    doLast {
        val names = fileTree(appDir) { exclude("test/**") }.files.map { it.relativeTo(appDir).invariantSeparatorsPath }.sorted()
        out.get().asFile.apply {
            parentFile.mkdirs()
            writeText(names.joinToString("\n", postfix = "\n"))
        }
    }
}

// The viewer template and the live panel page, unchanged copies of the C++ project's frontend/
// (design §8.10, §8.12): served from the jar, so the CLI works from anywhere. And the web app.
tasks.processResources {
    dependsOn(appFileList)
    from(rootDir.parentFile.resolve("frontend")) {
        include("viewer.html", "live.html")
        into("frontend")
    }
    from(appDir) {
        exclude("test/**")
        into("frontend/app")
    }
    from(layout.buildDirectory.dir("generated/app-files"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // All lint warnings are errors, except "try": a Subscription held only for its scope
    // (try-with-resources, the C++ RAII helper) is intentional.
    options.compilerArgs.addAll(listOf("-Xlint:all,-try", "-Werror"))
}

tasks.test {
    useJUnitPlatform()
    // The project root (C:\SandboxJP): tests read shared/ and, when present, build/golden/.
    systemProperty("sandbox.root", rootDir.parentFile.absolutePath)
    maxHeapSize = "1g"
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
