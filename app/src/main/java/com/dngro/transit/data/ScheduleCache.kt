package com.dngro.transit.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Timetables by stop and service date, shared by the app, the tile and bus tracking (same
 * process). A day's timetable doesn't change, so it's fetched once; a failed fetch is remembered
 * for a while so an unavailable endpoint isn't retried on every refresh.
 *
 * Downloads run in their own scope, so a caller that stops waiting (see [get]'s timeout) never
 * cancels them: the timetable still lands in the cache for the next refresh, and a slow timetable
 * can never hold up live arrivals.
 */
object ScheduleCache {
    private const val RETRY_MS = 10 * 60 * 1000L
    private const val MAX_ENTRIES = 40
    private const val DOWNLOAD_TIMEOUT_MS = 20_000L

    private class Entry(
        val trips: List<ScheduledTrip>,
        val ok: Boolean,
        val atMillis: Long,
    )

    private val entries = ConcurrentHashMap<String, Entry>()
    private val inFlight = ConcurrentHashMap<String, Deferred<List<ScheduledTrip>>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Today's timetable for a stop (plus last night's before 4 a.m.), waiting at most [timeoutMs].
     * Whatever hasn't arrived by then counts as empty this time.
     */
    suspend fun get(
        repository: BusRepository,
        stopId: String,
        timeoutMs: Long = 3_000L,
    ): List<ScheduledTrip> {
        val downloads = serviceDates(Instant.now()).map { date -> fetch(repository, "$stopId|$date", stopId, date) }
        withTimeoutOrNull(timeoutMs) { downloads.awaitAll() }
        return downloads.flatMap { if (it.isCompleted && !it.isCancelled) it.await() else emptyList() }
    }

    private fun fetch(
        repository: BusRepository,
        key: String,
        stopId: String,
        date: java.time.LocalDate,
    ): Deferred<List<ScheduledTrip>> {
        val nowMillis = System.nanoTime() / 1_000_000
        val cached = entries[key]
        if (cached != null && (cached.ok || nowMillis - cached.atMillis < RETRY_MS)) {
            return kotlinx.coroutines.CompletableDeferred(cached.trips)
        }
        return inFlight.getOrPut(key) {
            scope.async {
                val trips =
                    try {
                        withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) { repository.getSchedule(stopId, date) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("ScheduleCache", "No timetable for $stopId: ${e.message}")
                        null
                    }
                if (entries.size > MAX_ENTRIES) entries.clear()
                entries[key] = Entry(trips.orEmpty(), ok = trips != null, atMillis = System.nanoTime() / 1_000_000)
                inFlight.remove(key)
                trips.orEmpty()
            }
        }
    }
}
