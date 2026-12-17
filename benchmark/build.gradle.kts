// Owned by A from Day 4 onward.
//
// Not a published artifact and not a test: nothing depends on this module, and `build` does not run it. It
// exists so that Day 6's claims about the three indexes are measured instead of asserted, and so that the
// measurement can be repeated by anyone with `./gradlew :benchmark:run`.
//
// It talks to H2 directly rather than through the service on purpose. The question is "what do the indexes
// cost and buy on this schema", and going through the HTTP layer would put Ktor, JSON and validation in the
// middle of the number.

plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

application {
    mainClass.set("io.github.luoyunze.labmeasurement.benchmark.BenchmarkKt")
    applicationName = "benchmark"
}

dependencies {
    implementation(libs.h2)
}