package com.dngro.transit.complication

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.dngro.transit.data.AppPrefs
import com.dngro.transit.data.BusRepositories
import com.dngro.transit.data.ScheduleCache
import com.dngro.transit.presentation.MainActivity
import com.dngro.transit.presentation.loadFavoriteStatuses
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Watch-face slot showing the next arrival of the first bus the user starred, e.g. "B41  3m".
 * Needs no location: a star names its own stop. Tapping it opens the app.
 */
class MainComplicationService : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        if (type != ComplicationType.SHORT_TEXT) {
            return null
        }
        return createComplicationData("3m", "B41", "B41, next bus in 3 minutes")
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData {
        val favorite =
            AppPrefs.loadFavorites(applicationContext).firstOrNull()
                ?: return createComplicationData("Bus", null, "Open NYC Buses On A Glance and star a bus")

        if (AppPrefs.apiKey(applicationContext).isBlank()) {
            return createComplicationData("Key", favorite.route, "Open NYC Buses On A Glance to add an API key")
        }

        val repository = BusRepositories.forContext(applicationContext)
        val status =
            withTimeoutOrNull(FETCH_TIMEOUT_MS) {
                loadFavoriteStatuses(repository, listOf(favorite), 1) { stopId ->
                    ScheduleCache.get(repository, stopId, timeoutMs = 2_500L)
                }.firstOrNull()
            }
        val now = Instant.now()
        val next =
            status
                ?.arrivals
                ?.mapNotNull { it.expected }
                ?.firstOrNull { !it.isBefore(now.minusSeconds(30)) }
                ?: return createComplicationData("–", favorite.route, "${favorite.route}, no arrival time available")

        // A countdown the watch face updates by itself ("3m" -> "2m"), not a frozen "3m".
        val countdown =
            TimeDifferenceComplicationText
                .Builder(
                    TimeDifferenceStyle.SHORT_SINGLE_UNIT,
                    CountDownTimeReference(next),
                ).setMinimumTimeUnit(TimeUnit.MINUTES)
                .build()
        return ShortTextComplicationData
            .Builder(
                text = countdown,
                contentDescription =
                    PlainComplicationText
                        .Builder(
                            "${favorite.route} to ${favorite.destination}, next bus at ${clock(next)}",
                        ).build(),
            ).setTitle(PlainComplicationText.Builder(favorite.route).build())
            .setTapAction(openAppIntent())
            .build()
    }

    private fun clock(time: Instant): String =
        java.time.format.DateTimeFormatter
            .ofPattern("h:mm a", java.util.Locale.US)
            .withZone(java.time.ZoneId.systemDefault())
            .format(time)

    private fun createComplicationData(
        text: String,
        title: String?,
        contentDescription: String,
    ): ComplicationData =
        ShortTextComplicationData
            .Builder(
                text = PlainComplicationText.Builder(text).build(),
                contentDescription = PlainComplicationText.Builder(contentDescription).build(),
            ).setTitle(title?.let { PlainComplicationText.Builder(it).build() })
            .setTapAction(openAppIntent())
            .build()

    private fun openAppIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        private const val FETCH_TIMEOUT_MS = 8_000L

        /** Ask the watch face for fresh data now, e.g. right after the user stars a bus. */
        fun requestUpdate(context: Context) {
            ComplicationDataSourceUpdateRequester
                .create(context, ComponentName(context, MainComplicationService::class.java))
                .requestUpdateAll()
        }
    }
}
