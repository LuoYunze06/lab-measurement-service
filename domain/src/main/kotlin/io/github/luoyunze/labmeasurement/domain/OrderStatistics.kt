package io.github.luoyunze.labmeasurement.domain

/**
 * Order statistics, because the four moments in [Stats] cannot answer every question.
 *
 * [Stats] reports count, min, max, mean and population standard deviation. Those four describe a
 * symmetric distribution, and a lab that records time-to-failure or peak load is usually skewed:
 * one long tail drags the mean while the median stays put. A median cannot be derived from the four
 * aggregates — two datasets can share count, min, max, mean and stdDev and still have different
 * medians — so it is computed from the readings themselves.
 *
 * The functions are pure and take the readings as a list. They are deliberately not fields on
 * [Stats]: the service computes [Stats] in one SQL round trip, and a median needs the readings, not
 * the aggregate, so it is a separate step with its own cost, worth keeping visible.
 */
object OrderStatistics {

    /** Percentages are expressed on a 0..100 scale, not a 0..1 fraction, to match how a lab report reads. */
    private const val PERCENT_SCALE = 100.0

    private const val LOWEST_PERCENT = 0.0
    private const val FIRST_QUARTILE = 25.0
    private const val THIRD_QUARTILE = 75.0
    private const val NO_TRIM = 0.0
    private const val HALF_THE_DATA = 0.5

    /**
     * The value with as many readings at or below it as at or above it.
     *
     * The median of an even-length list is the mean of its two middle values, by the usual
     * convention. The median of an empty list is null — there is no median of nothing, and null says
     * so where 0.0 would lie about a measurement.
     */
    fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[middle]
        } else {
            (sorted[middle - 1] + sorted[middle]) / 2.0
        }
    }

    /**
     * The value below which [p] percent of readings fall, linearly interpolated.
     *
     * [p] is a percentage, so `percentile(values, 50)` is the median. The boundary cases are the
     * extremes themselves; between them the value is interpolated between the two nearest order
     * statistics, which is the "linear" method NumPy and R use by default.
     */
    fun percentile(values: List<Double>, p: Double): Double? {
        if (values.isEmpty()) return null
        require(p in LOWEST_PERCENT..PERCENT_SCALE) { "percentile must be between 0 and 100, got $p" }
        val sorted = values.sorted()
        val rank = (p / PERCENT_SCALE) * (sorted.size - 1)
        val lower = rank.toInt()
        val fraction = rank - lower
        val upper = lower + 1
        return if (upper >= sorted.size) {
            sorted[lower]
        } else {
            sorted[lower] + (sorted[upper] - sorted[lower]) * fraction
        }
    }

    /**
     * The middle 50% of the data: the 75th percentile minus the 25th.
     *
     * Where the standard deviation is inflated by one wild reading, the interquartile range ignores
     * the outer quarters and stays put. A distribution described by both has told more truth than
     * one described by either alone.
     */
    fun interquartileRange(values: List<Double>): Double? {
        val first = percentile(values, FIRST_QUARTILE) ?: return null
        val third = percentile(values, THIRD_QUARTILE) ?: return null
        return third - first
    }

    /**
     * The median absolute deviation: the median of each reading's distance from the median.
     *
     * A robust scatter measure. The standard deviation squares the distances, so one reading ten
     * times the spread contributes a hundred times its share; the median of the absolute distances
     * is moved by the order of the readings, not their squares.
     */
    fun medianAbsoluteDeviation(values: List<Double>): Double? {
        val center = median(values) ?: return null
        val distances = values.map { kotlin.math.abs(it - center) }
        return median(distances)
    }

    /**
     * The mean after the outer [trim] fraction is discarded from each end.
     *
     * Between the mean and the median: trimming a few wild readings off both ends keeps most of the
     * data while no longer letting one failure time own the average. [trim] is a fraction in
     * `[0, 0.5)`, so `trimmedMean(values, 0.1)` drops the lowest and highest ten percent.
     */
    fun trimmedMean(values: List<Double>, trim: Double): Double? {
        if (values.isEmpty()) return null
        require(trim >= NO_TRIM && trim < HALF_THE_DATA) { "trim must be in [0, 0.5), got $trim" }
        val sorted = values.sorted()
        val cut = (sorted.size * trim).toInt()
        return sorted.subList(cut, sorted.size - cut).average()
    }
}
