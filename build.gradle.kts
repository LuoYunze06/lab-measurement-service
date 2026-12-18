// The build baseline exists to make three things impossible: two modules on different Kotlin
// versions, a test that runs on a different JVM than the one CI uses, and a version number written
// inside a module. Everything shared is configured here, once.

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.shadow) apply false
    alias(libs.plugins.detekt) apply false
}

// The root project holds no code; it applies jacoco so the merged report task below has a type to register.
//
// The repository and the tool version are repeated here because `subprojects { }` does not reach the root: the
// merged report runs at the root and resolves `org.jacoco.ant` itself. The version is the subprojects' version
// on purpose — a report assembled by one JaCoCo from data written by another is the kind of mismatch that shows
// up as a mysterious 0%.
apply(plugin = "jacoco")

repositories {
    mavenCentral()
}

extensions.configure<org.gradle.testing.jacoco.plugins.JacocoPluginExtension> {
    toolVersion = "0.8.11"
}

allprojects {
    group = "io.github.luoyunze"
    version = "1.1.0"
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

// ---- coverage reporting ---------------------------------------------------------------
//
// One merged number, not three. A per-module threshold cannot express "the project is covered": `domain`
// has less code and more generated code than `service`, so a single threshold either passes `domain`
// trivially or fails it always. The manual's chapter 8 sets one pair of numbers for the whole tree, and
// this is the task that produces the tree they are measured on.
//
// WHERE THE REPORT IS: build/reports/jacoco/jacocoMergedReport/html/index.html
//
// This task reports. The matching `jacocoTestCoverageVerification` below is what blocks, and both read the
// same classes and execution data, so the printed number and the enforced number are one number. The gate was
// switched on once — after the number had been read and shown reachable — not before.

/** The modules that ship code. `e2e` has no main source set, so it has nothing to measure. */
val coverageModules = listOf("domain", "service", "client")

/**
 * kotlinx.serialization writes a `$serializer` object for every `@Serializable` class, plus a `$childSerializers`
 * array, and it writes them as compiled code that no test can call.
 *
 * Measured before excluding them: `domain` 38% lines / 43% branches. After: 61% / 72%. The same rule on
 * `service` changed nothing (85% / 84%) because its only serializable class is the health response. That is
 * the whole argument for the exclusion, and it is why the number is 38% one way and 61% the other: without
 * this line the project would be asked to cover code its authors did not write and cannot reach.
 *
 * The escape is `\$`: in a Kotlin string a bare `$` starts a template.
 */
val generatedCode = "**/*\$serializer*"

/**
 * One file tree and one set of execution data, shared by the report and the gate.
 *
 * The report prints a number and the gate compares a number. They must be the same number: two separately
 * written exclusions would produce a gate that fails a build the report describes as green. Shared here, once.
 */
val coverageClasses = files(
    coverageModules.map { module -> project(":$module").layout.buildDirectory.dir("classes/kotlin/main") },
).asFileTree.matching { exclude(generatedCode) }

val coverageSources = files(coverageModules.map { module -> project(":$module").file("src/main/kotlin") })

val coverageExecData = coverageModules.map { module ->
    project(":$module").layout.buildDirectory.file("jacoco/test.exec")
}

/**
 * The merged report: execution data and classes from the three modules, generated code excluded.
 *
 * Registered rather than eagerly configured so that `check` can depend on it without running it during
 * configuration. Every module's `check` depends on it, so `./gradlew build` — the exact command the workflow
 * runs — produces the report instead of leaving it to whoever remembers to ask.
 */
val mergedCoverage = tasks.register<org.gradle.testing.jacoco.tasks.JacocoReport>("jacocoMergedReport") {
    group = "verification"
    description = "Merged line and branch coverage for domain, service and client, generated code excluded."
    dependsOn(coverageModules.map { module -> project(":$module").tasks.named("test") })
    executionData.from(coverageExecData)
    classDirectories.setFrom(coverageClasses)
    sourceDirectories.setFrom(coverageSources)
    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
    }
}

/**
 * The gate. 0.75 / 0.75 on the merged report, the same counter the report prints.
 *
 * `jacocoTestCoverageVerification` is a name Gradle's jacoco plugin also registers inside each subproject,
 * but this one lives at the root and reads the merged data — a per-module task cannot see the merged tree,
 * and the merged tree is the one `PROJECT_RECORD.md` and the manual's chapter 8 measure.
 *
 * The threshold is the reachable one, measured before it was switched on: 89.3% lines / 79.5% branches at
 * the end of Day 4. It is a floor against silent regression, not a grade: raising it higher would ask for
 * tests whose only job is to move a number, and chapter 8 says why the project refuses that.
 */
val mergedVerification = tasks.register<org.gradle.testing.jacoco.tasks.JacocoCoverageVerification>(
    "jacocoTestCoverageVerification",
) {
    group = "verification"
    description = "Fails the build if merged line or branch coverage drops below 0.75."
    dependsOn(coverageModules.map { module -> project(":$module").tasks.named("test") })
    executionData.from(coverageExecData)
    classDirectories.setFrom(coverageClasses)
    sourceDirectories.setFrom(coverageSources)
    violationRules {
        rule {
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.75".toBigDecimal()
            }
            limit {
                counter = "BRANCH"
                value = "COVEREDRATIO"
                minimum = "0.75".toBigDecimal()
            }
        }
    }
}

subprojects {
    tasks.named("check") {
        dependsOn(mergedCoverage, mergedVerification)
    }
}
