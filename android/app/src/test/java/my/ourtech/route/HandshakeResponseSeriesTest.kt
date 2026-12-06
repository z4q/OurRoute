package my.ourtech.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandshakeResponseSeriesTest {
    @Test fun reportsMedianForOddAndEvenSampleCounts() {
        assertEquals(200L, HandshakeResponseSeries(listOf(300, 100, 200)).medianMs)
        assertEquals(250L, HandshakeResponseSeries(listOf(300, 100, 200, 400)).medianMs)
    }

    @Test fun retainsOnlyTenRecentValidSamples() {
        val series = (1L..12L).fold(HandshakeResponseSeries.Empty) { current, sample -> current.append(sample) }
        assertEquals((3L..12L).toList(), series.samplesMs)
        assertEquals(12L, series.latestMs)
    }

    @Test fun emptySeriesHasNoSummaryAndRejectsInvalidSamples() {
        assertNull(HandshakeResponseSeries.Empty.medianMs)
        assertNull(HandshakeResponseSeries.Empty.latestMs)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { HandshakeResponseSeries.Empty.append(0L) }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { HandshakeResponseSeries.Empty.append(HandshakeResponseSeries.MAX_SAMPLE_MS + 1) }
    }
}
