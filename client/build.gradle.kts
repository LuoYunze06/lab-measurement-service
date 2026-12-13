// Placeholder build file, owned by B from the next commit onward.
// The client is a separate runnable jar. It depends on domain for the DTOs and on the Ktor client
// for transport — never on service, so the two halves cannot quietly share server code.

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

application {
    mainClass.set("io.github.luoyunze.labmeasurement.cli.MainKt")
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
