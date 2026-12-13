package io.github.luoyunze.labmeasurement.domain

/**
 * An aggregate over one experiment's readings.
 *
 * The nullable fields are null exactly when [count] is zero. The contract is explicit about this and it
 * is worth repeating: zero is a plausible temperature, so an aggregate that reports `min = 0` for "no
 * readings" is indistinguishable from one that measured 0.
 *
 * [stdDev] is the population standard deviation. The readings are all the data there is, not a sample of
 * something larger, so the `n - 1` formula would describe a population nobody measured.
 */
data class Stats(
    val count: Int,
    val min: Double?,
    val max: Double?,
    val mean: Double?,
    val stdDev: Double?,
) {
    init {
        require(count >= 0) { "count cannot be negative" }
        require(count == 0 || (min != null && max != null && mean != null && stdDev != null)) {
            "a non-empty aggregate needs min, max, mean and stdDev"
        }
    }

    companion object {
        val EMPTY = Stats(0, null, null, null, null)
    }
}
