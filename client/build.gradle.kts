// Owned by B from Day 2 onward. The client is a separate runnable jar. It depends on `domain` for the
// DTOs and on the Ktor client for transport — never on `service`, so the two halves cannot quietly
// share server code and the client keeps failing when the service is down instead of "working" in-process.
//
// Versions come from gradle/libs.versions.toml; no version number is written here.

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.shadow)
    application
}

application {
    // Kept in sync with the package of Main.kt. `./gradlew :client:run --args="help"` is the
    // development entry point; the packaged executable is `client`.
    mainClass.set("io.github.luoyunze.labmeasurement.cli.MainKt")
    applicationName = "client"
}

dependencies {
    implementation(project(":domain"))

    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.json)
    implementation(libs.logback.classic)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.ktor.client.mock)
}

// The shadow plugin is applied now so the plugin, its cache and the fat-jar task exist from Day 2; the
// artifact naming and the release wiring are Day 6's business. Deliberately left at its default
// `-all` classifier: pointing it at the plain jar name collides with the application plugin's own
// distribution tasks, and that is a fight worth having once, with the packaging, rather than now.
//
// Day 6 names it. The release ships a jar that says what it is — `lab-measurement-client-1.0.0-all.jar` —
// rather than a bare `client-1.0.0-all.jar`, and the service jar gets the matching name beside it.
tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    archiveBaseName.set("lab-measurement-client")
}
