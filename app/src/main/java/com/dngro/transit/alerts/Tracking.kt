package com.dngro.transit.alerts

import com.dngro.transit.presentation.BusArrivalDetail
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant

// Pure tracking rules (no Android types), unit-tested on the JVM.

/** The bus being followed as a Live Update. Saved, so a refresh alarm can pick it back up. */
@Serializable
internal data class TrackedBus(
    val key: String,
    val stopId: String,
    val stopName: String,
    val route: String,
    val destination: String,
    /** Latest predicted arrival (epoch ms). */
    val etaMillis: Long,
    val live: Boolean,
    val startedAtMillis: Long,
    val buzzed: Boolean = false,
)

/** Buzz this long before the bus gets there. */
internal const val BUZZ_LEAD_SECONDS = 120L

/** Stop following once the bus should have come and gone. */
internal const val ARRIVED_GRACE_SECONDS = 60L

/** Never follow one bus longer than this. */
internal const val MAX_TRACKING_SECONDS = 90 * 60L

/** A prediction that moved more than this from the last one is treated as a different bus. */
private const val SAME_BUS_WINDOW_SECONDS = 10 * 60L

/** The first bus worth following: not about to leave (it has more than 30 s to go). */
internal fun firstTrackable(
    arrivals: List<BusArrivalDetail>,
    now: Instant,
): BusArrivalDetail? =
    arrivals
        .filter { it.expected != null && it.expected.isAfter(now.plusSeconds(30)) }
        .minByOrNull { it.expected!! }

/**
 * The tracked bus in a fresh list of arrivals: the one whose prediction is nearest the previous
 * one (predictions drift as the bus moves), or null if none is close enough to be the same bus.
 */
internal fun followSameBus(
    arrivals: List<BusArrivalDetail>,
    previousEta: Instant,
    now: Instant,
): BusArrivalDetail? =
    arrivals
        .filter { it.expected != null && !it.expected.isBefore(now.minusSeconds(ARRIVED_GRACE_SECONDS)) }
        .minByOrNull { Duration.between(previousEta, it.expected).abs().seconds }
        ?.takeIf { Duration.between(previousEta, it.expected).abs().seconds <= SAME_BUS_WINDOW_SECONDS }

internal enum class TrackStep { KEEP, BUZZ, FINISH }

/** What to do on a refresh, given the latest prediction. */
internal fun trackStep(
    bus: TrackedBus,
    now: Instant,
): TrackStep {
    val eta = Instant.ofEpochMilli(bus.etaMillis)
    return when {
        now.isAfter(eta.plusSeconds(ARRIVED_GRACE_SECONDS)) -> TrackStep.FINISH
        now.isAfter(Instant.ofEpochMilli(bus.startedAtMillis).plusSeconds(MAX_TRACKING_SECONDS)) -> TrackStep.FINISH
        !bus.buzzed && !now.isBefore(eta.minusSeconds(BUZZ_LEAD_SECONDS)) -> TrackStep.BUZZ
        else -> TrackStep.KEEP
    }
}

/** Seconds until the next refresh: more often as the bus gets close. */
internal fun nextRefreshSeconds(
    bus: TrackedBus,
    now: Instant,
): Long {
    val secondsLeft = Duration.between(now, Instant.ofEpochMilli(bus.etaMillis)).seconds
    return when {
        secondsLeft > 15 * 60 -> 120L
        secondsLeft > 5 * 60 -> 60L
        else -> 30L
    }
}

/**
 * Status-chip text. Above 2 minutes the system counts down by itself from the "when" time, so
 * this is only for the last stretch, where the chip would otherwise be blank.
 */
internal fun shortChipText(
    bus: TrackedBus,
    now: Instant,
): String? {
    val secondsLeft = Duration.between(now, Instant.ofEpochMilli(bus.etaMillis)).seconds
    return when {
        secondsLeft >= 120 -> null
        secondsLeft >= 60 -> "1 min"
        else -> "Now"
    }
}
