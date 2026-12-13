package io.github.luoyunze.labmeasurement.domain

/**
 * The two ways this domain says no, matching the two client-correctable statuses in docs/api.md §3.
 *
 * [Validation] carries the field, because §3 requires `field` on every 400 and inventing it in the HTTP
 * layer from a message string is guesswork. [NotFound] has no field: the body was well formed, the
 * reference was not — that is a 404 by the contract, not a 400.
 *
 * There is no `Internal` here. A database falling over is not a domain answer, and pretending it is
 * would put it in the same sealed hierarchy as "the caller typed a bad value".
 */
sealed interface DomainError {

    val message: String

    data class Validation(val field: String, override val message: String) : DomainError

    data class NotFound(override val message: String) : DomainError
}
