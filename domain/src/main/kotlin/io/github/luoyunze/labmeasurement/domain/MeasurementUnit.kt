package io.github.luoyunze.labmeasurement.domain

/**
 * The four units the contract accepts, and nothing else.
 *
 * Called `MeasurementUnit` rather than `Unit` because a class named `Unit` in this package would shadow
 * `kotlin.Unit` for every file in it, and functions declared to return nothing would stop compiling in a
 * way that reads like a compiler bug. The JSON field is still `unit`; the name of the Kotlin type is a
 * local decision that no caller of the API can see.
 *
 * Parsing is case-sensitive. Accepting `celsius` would create a second spelling of every unit, and the
 * client would then have to know which spelling the service echoes back.
 */
enum class MeasurementUnit {

    CELSIUS,
    PASCAL,
    VOLT,
    COUNT,
    ;

    companion object {

        /** The allowed values, in the order the error message lists them. */
        val NAMES: List<String> = entries.map { it.name }

        fun parse(raw: String?): Outcome<DomainError, MeasurementUnit> {
            val match = entries.firstOrNull { it.name == raw }
            return if (match != null) {
                Outcome.Success(match)
            } else {
                Outcome.Failure(DomainError.Validation("unit", "unit must be one of ${NAMES.joinToString(", ")}"))
            }
        }
    }
}
