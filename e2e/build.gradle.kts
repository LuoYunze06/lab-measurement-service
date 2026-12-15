// Owned by B from Day 4 onward.
//
// The only module that sees both halves. `client` must not depend on `service` — that rule is what keeps the
// client failing when the service is down instead of "working" in-process — and this module is how the seam
// gets tested anyway: it depends on the client and starts the service as a separate process.
//
// There is no main source set. This is a test harness, not a deliverable.

plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    testImplementation(project(":client"))
    testImplementation(libs.junit.jupiter)
}

tasks.test {
    // The tests run the installed distribution, so the distribution has to exist first. Depending on
    // `installDist` rather than `jar` is deliberate: what starts is the artifact a user starts.
    dependsOn(project(":service").tasks.named("installDist"))
    systemProperty(
        "e2e.service.bin",
        project(":service").layout.buildDirectory.dir("install/service/bin").get().asFile.absolutePath,
    )
}