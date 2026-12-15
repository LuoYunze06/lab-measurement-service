package io.github.luoyunze.labmeasurement.cli

import io.github.luoyunze.labmeasurement.domain.MeasurementUnit
import java.time.Instant

/**
 * What the client checks before it sends anything.
 *
 * §7 is explicit about the boundary: the client checks "only what it must to avoid sending nonsense —
 * required options present, unit is one of the four, numbers parse — and leaves every domain rule to the
 * service". So there is no range check on `--value`, no tag count, no 64-character limit, and no attempt to
 * decide whether an experiment id exists. Those live in the service, which owns them; a second copy here
 * would eventually disagree with the first, and the disagreement would look like a correct request being
 * refused.
 *
 * The functions are plain `String` in, typed value out, and they throw [Failure.Usage] — exit 1 — because
 * nothing has been sent yet. That is the whole distinction between exit 1 and exit 3.
 */
object Arguments {

    /** A decimal, or exit 1. `Double.toDoubleOrNull` accepts `1e3` and `-0.5`, which the service does too. */
    fun decimal(raw: String, option: String): Double =
        raw.toDoubleOrNull()
            ?: throw Failure.Usage("--$option must be a number, not '$raw'")

    /** An ISO-8601 instant, or exit 1. Strict on purpose: the service parses it with the same call. */
    fun instant(raw: String, option: String): Instant =
        runCatching { Instant.parse(raw) }.getOrNull()
            ?: throw Failure.Usage("--$option must be an ISO-8601 instant, not '$raw'")

    /** One of the four units, spelled exactly. §2.3 lists them; the service rejects anything else. */
    fun unit(raw: String): String =
        raw.takeIf { it in MeasurementUnit.NAMES }
            ?: throw Failure.Usage("--unit must be one of ${MeasurementUnit.NAMES.joinToString(", ")}, not '$raw'")

    /**
     * `--tags a,b,c` into a list.
     *
     * Surrounding spaces are dropped and empty pieces are discarded, so `a, b` and `a,,b` both work. That is
     * the one place the client cleans input rather than passing it through: a tag of `" b"` fails the
     * service's own "no leading or trailing whitespace" rule, and a comma-separated list typed by hand
     * lands there often enough to be worth absorbing. Nothing is deduplicated — the service collapses
     * duplicates and the client has no reason to hide what was sent.
     */
    fun tags(raw: String?): List<String> =
        raw?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

    /** A whole number, or exit 1. The 1..1000 range stays the service's business. */
    fun whole(raw: String, option: String): Int =
        raw.toIntOrNull()
            ?: throw Failure.Usage("--$option must be a whole number, not '$raw'")
}
