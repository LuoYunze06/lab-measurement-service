package io.github.luoyunze.labmeasurement.domain

/**
 * The result of an operation that can be rejected for a reason the caller must see.
 *
 * Validation returns this instead of throwing, for one concrete reason: docs/api.md maps each rejection
 * to a 400 with a `message` and a `field`, and an exception does not carry which field was at fault.
 * Catching an exception and guessing the field back from its text is how error responses become vague.
 *
 * It is deliberately not `Result`: `Result` carries a `Throwable`, and there is nothing to throw here.
 */
sealed interface Outcome<out L, out R> {

    data class Success<out R>(val value: R) : Outcome<Nothing, R>

    data class Failure<out L>(val error: L) : Outcome<L, Nothing>

    fun valueOrNull(): R? = (this as? Success)?.value
}
