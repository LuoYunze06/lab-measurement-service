// Placeholder build file, owned by A from the next commit onward.
// The service is a Ktor application on Netty, packaged into a runnable jar. Nothing in this file
// decides behaviour: the endpoints, the validation and the storage live in src/main/kotlin.

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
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
