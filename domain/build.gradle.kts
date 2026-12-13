// Placeholder build file, owned by A from the next commit onward.
// The domain module holds what both sides must agree on: the DTOs, the validation rules and the
// error vocabulary from docs/api.md. It depends on nothing else in this build, which is what keeps
// the client and the service from importing each other.

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(libs.kotlinx.serialization.json)

    testImplementation(libs.junit.jupiter)
}
