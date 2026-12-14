// The build baseline exists to make three things impossible: two modules on different Kotlin
// versions, a test that runs on a different JVM than the one CI uses, and a version number written
// inside a module. Everything shared is configured here, once.

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.shadow) apply false
    alias(libs.plugins.detekt) apply false
}

allprojects {
    group = "io.github.luoyunze"
    version = "1.0.0"
}

subprojects {
    apply(plugin = "org.jetbrains.kotlin.jvm")
    apply(plugin = "jacoco")
    apply(plugin = "io.gitlab.arturbosch.detekt")

    repositories {
        mavenCentral()
    }

    // JDK 17 everywhere: CI installs 17, the toolchain makes a developer's JDK 25 irrelevant.
    // Without this the build succeeds locally and fails in CI, which is the worst possible order.
    extensions.configure<org.gradle.api.plugins.JavaPluginExtension> {
        toolchain.languageVersion.set(org.gradle.jvm.toolchain.JavaLanguageVersion.of(17))
    }

    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        kotlinOptions {
            jvmTarget = "17"
            freeCompilerArgs = freeCompilerArgs + "-Xjvm-default=all"
        }
    }

    tasks.withType<org.gradle.api.tasks.compile.JavaCompile>().configureEach {
        options.encoding = "UTF-8"
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        systemProperty("file.encoding", "UTF-8")
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }

    extensions.configure<org.gradle.testing.jacoco.plugins.JacocoPluginExtension> {
        toolVersion = "0.8.11"
    }

    // detekt runs on the same JDK the tests run on, against one config file at the root. `check` depends on
    // it, so `./gradlew build` — the exact command the workflow runs — is what fails when the code slips.
    // A gate that lives in a separate command is a gate that gets run when someone remembers.
    extensions.configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        parallel = true
        config.setFrom(rootProject.files("config/detekt/detekt.yml"))
    }

    tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
        jvmTarget = "17"
        reports {
            html.required.set(true)
            xml.required.set(true)
            sarif.required.set(false)
            txt.required.set(false)
        }
    }

    // Type resolution, on the task people actually type.
    //
    // detekt has two families of rules: those that read syntax and those that need the compiler's view of the
    // types. Without a classpath the second family is skipped silently — `detekt` came back green while
    // `detektMain` reported `UseOrEmpty` on the same file. A gate that changes its mind depending on which
    // task name you typed is worse than no gate, so the aggregate task is given the module's classpaths and
    // covers main and test in one pass.
    tasks.named<io.gitlab.arturbosch.detekt.Detekt>("detekt") {
        setSource(files("src/main/kotlin", "src/test/kotlin"))
        classpath.setFrom(
            configurations.named("compileClasspath"),
            configurations.named("testCompileClasspath"),
        )
    }

    tasks.named("check") {
        dependsOn(tasks.named("detekt"))
    }
}
