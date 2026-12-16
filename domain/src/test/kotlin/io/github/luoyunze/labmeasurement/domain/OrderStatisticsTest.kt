package io.github.luoyunze.labmeasurement.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * The order statistics, tested against values a person can check by hand rather than against the
 * implementation. The inputs are small and the expected numbers are written out, so a wrong sort or
 * an off-by-one in the even-length median shows up as a wrong number, not as a test that passes
 * itself.
 */
class OrderStatisticsTest {

    @Test
    fun `the median of nothing is null`() {
        assertNull(OrderStatistics.median(emptyList()))
    }

    @Test
    fun `the median of an odd count is the middle value`() {
        assertEquals(2.0, OrderStatistics.median(listOf(3.0, 1.0, 2.0)))
    }

    @Test
    fun `the median of an even count is the mean of the two middle values`() {
        assertEquals(2.5, OrderStatistics.median(listOf(4.0, 1.0, 3.0, 2.0)))
    }

    @Test
    fun `a percentile of nothing is null`() {
        assertNull(OrderStatistics.percentile(emptyList(), 50.0))
    }

    @Test
    fun `the 0th percentile is the smallest reading`() {
        assertEquals(1.0, OrderStatistics.percentile(listOf(1.0, 2.0, 3.0, 4.0), 0.0))
    }

    @Test
    fun `the 100th percentile is the largest reading`() {
        assertEquals(4.0, OrderStatistics.percentile(listOf(1.0, 2.0, 3.0, 4.0), 100.0))
    }

    @Test
    fun `a percentile between two readings interpolates linearly`() {
        assertEquals(1.75, OrderStatistics.percentile(listOf(1.0, 2.0, 3.0, 4.0), 25.0))
    }

    @Test
    fun `a percentile below zero is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            OrderStatistics.percentile(listOf(1.0, 2.0), -0.1)
        }
    }

    @Test
    fun `a percentile above one hundred is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            OrderStatistics.percentile(listOf(1.0, 2.0), 100.1)
        }
    }

    @Test
    fun `the interquartile range is the 75th percentile minus the 25th`() {
        assertEquals(2.0, OrderStatistics.interquartileRange(listOf(1.0, 2.0, 3.0, 4.0, 5.0)))
    }

    @Test
    fun `the interquartile range of nothing is null`() {
        assertNull(OrderStatistics.interquartileRange(emptyList()))
    }

    @Test
    fun `the median absolute deviation is the median distance from the median`() {
        assertEquals(1.0, OrderStatistics.medianAbsoluteDeviation(listOf(1.0, 2.0, 3.0, 4.0, 5.0)))
    }

    @Test
    fun `the median absolute deviation of nothing is null`() {
        assertNull(OrderStatistics.medianAbsoluteDeviation(emptyList()))
    }

    @Test
    fun `a trimmed mean drops one reading from each end`() {
        assertEquals(3.0, OrderStatistics.trimmedMean(listOf(1.0, 2.0, 3.0, 4.0, 5.0), 0.2))
    }

    @Test
    fun `a trimmed mean of nothing is null`() {
        assertNull(OrderStatistics.trimmedMean(emptyList(), 0.1))
    }

    @Test
    fun `a trim of zero keeps the ordinary mean`() {
        assertEquals(2.0, OrderStatistics.trimmedMean(listOf(1.0, 2.0, 3.0), 0.0))
    }

    @Test
    fun `a trim of half or more is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            OrderStatistics.trimmedMean(listOf(1.0, 2.0), 0.5)
        }
    }

    @Test
    fun `a negative trim is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            OrderStatistics.trimmedMean(listOf(1.0, 2.0), -0.1)
        }
    }
}
