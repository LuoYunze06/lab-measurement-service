package io.github.luoyunze.labmeasurement.domain

/**
 * Identifiers are Strings wearing a name.
 *
 * A plain `String` everywhere would let an experiment id be passed where a measurement id belongs, and
 * the compiler would say nothing; these two types are different types, so that mistake does not compile.
 * Nothing else is enforced here on purpose: the format is the service's business (it generates UUIDs in
 * docs/api.md §1), and an id read back from a request has to be accepted as-is so an unknown one can be
 * answered with 404 rather than 400.
 */
@JvmInline
value class ExperimentId(val value: String) {
    override fun toString(): String = value
}

@JvmInline
value class MeasurementId(val value: String) {
    override fun toString(): String = value
}
