// Owned by A from Day 2 onward.
// The service is a Ktor application on Netty, packaged into a runnable jar. Nothing in this file
// decides behaviour: the endpoints, the validation and the storage live in src/main/kotlin.

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.shadow)
    application
}

application {
    mainClass.set("io.github.luoyunze.labmeasurement.ApplicationKt")
}

dependencies {
    implementation(project(":domain"))

    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.json)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.h2)

    runtimeOnly(libs.logback.classic)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.h2)
}

// Day 6 turns on the fat jar. The default `-all` classifier is kept on purpose: pointing shadow at the plain
// jar name collides with the application plugin's distribution tasks. The base name is made explicit so the
// release ships a jar that says what it is — `lab-measurement-service-1.0.0-all.jar` — rather than a bare
// `service-1.0.0-all.jar` that only makes sense next to this file's path.
tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    archiveBaseName.set("lab-measurement-service")
}
