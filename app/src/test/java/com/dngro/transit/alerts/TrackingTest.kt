package com.dngro.transit.alerts

import com.dngro.transit.presentation.BusArrivalDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class TrackingTest {
    private val now = Instant.parse("2026-12-15T17:00:00Z")

    private fun at(seconds: Long) = now.plusSeconds(seconds)

    private fun arrival(
        seconds: Long?,
        live: Boolean = true,
    ) = BusArrivalDetail(id = "a$seconds", distanceText = "ETA", expected = seconds?.let { at(it) }, live = live)

    private fun bus(
        etaSeconds: Long,
        buzzed: Boolean = false,
        startedSecondsAgo: Long = 0,
    ) = TrackedBus(
        key = "MTA_1|B9|KINGS PLAZA",
        stopId = "MTA_1",
        stopName = "Flatbush Av",
        route = "B9",
        destination = "KINGS PLAZA",
        etaMillis = at(etaSeconds).toEpochMilli(),
        live = true,
        startedAtMillis = now.minusSeconds(startedSecondsAgo).toEpochMilli(),
        buzzed = buzzed,
    )

    @Test
    fun firstTrackable_skipsBusesAboutToLeaveAndUnpredicted() {
        assertEquals(at(300), firstTrackable(listOf(arrival(20), arrival(null), arrival(900), arrival(300)), now)?.expected)
        assertNull(firstTrackable(listOf(arrival(10), arrival(null)), now))
    }

    @Test
    fun followSameBus_picksNearestPrediction_withinWindow() {
        val previous = at(600)
        assertEquals(at(540), followSameBus(listOf(arrival(540), arrival(1500)), previous, now)?.expected)
        // Only a bus 20 min later: not the same bus.
        assertNull(followSameBus(listOf(arrival(1800)), previous, now))
        // A bus that already left is ignored.
        assertNull(followSameBus(listOf(arrival(-120)), at(-100), now))
    }

    @Test
    fun trackStep_keepBuzzFinish() {
        assertEquals(TrackStep.KEEP, trackStep(bus(600), now))
        assertEquals(TrackStep.BUZZ, trackStep(bus(120), now))
        assertEquals(TrackStep.BUZZ, trackStep(bus(30), now))
        assertEquals(TrackStep.KEEP, trackStep(bus(30, buzzed = true), now))
        assertEquals(TrackStep.KEEP, trackStep(bus(-50, buzzed = true), now))
        assertEquals(TrackStep.FINISH, trackStep(bus(-61, buzzed = true), now))
        assertEquals(TrackStep.FINISH, trackStep(bus(600, startedSecondsAgo = 91 * 60), now))
    }

    @Test
    fun refreshCadenceAndChipText() {
        assertEquals(120L, nextRefreshSeconds(bus(20 * 60), now))
        assertEquals(60L, nextRefreshSeconds(bus(10 * 60), now))
        assertEquals(30L, nextRefreshSeconds(bus(4 * 60), now))
        assertNull(shortChipText(bus(120), now))
        assertEquals("1 min", shortChipText(bus(90), now))
        assertEquals("Now", shortChipText(bus(30), now))
        assertEquals("Now", shortChipText(bus(-30), now))
    }
}
