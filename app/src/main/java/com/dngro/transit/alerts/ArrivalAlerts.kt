package com.dngro.transit.alerts

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dngro.transit.R
import com.dngro.transit.data.AppPrefs
import com.dngro.transit.data.BusRepositories
import com.dngro.transit.data.MtaStop
import com.dngro.transit.data.ScheduleCache
import com.dngro.transit.presentation.BusArrivalDetail
import com.dngro.transit.presentation.MainActivity
import com.dngro.transit.presentation.StopArrivals
import com.dngro.transit.presentation.buildRoutes
import com.dngro.transit.presentation.minutesUntil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Follows one bus as a Live Update (Wear OS 7): an ongoing notification whose "when" is the bus's
 * arrival, so the status chip on the watch face counts down by itself ("5min"). An alarm
 * refreshes the prediction every 30 s to 2 min, a second notification buzzes about 2 minutes
 * before the bus arrives, and tracking ends once the bus has come (or after 90 minutes).
 * On older Wear OS versions it's an ordinary ongoing notification. Alarms don't survive a reboot.
 */
object ArrivalAlerts {
    private const val TAG = "BusTracker"
    private const val LIVE_CHANNEL_ID = "bus_tracking"
    private const val BUZZ_CHANNEL_ID = "arrival_alerts"
    private const val LIVE_NOTIFICATION_ID = 4101
    private const val BUZZ_NOTIFICATION_ID = 4102
    internal const val ACTION_REFRESH = "com.dngro.transit.action.TRACK_REFRESH"
    internal const val ACTION_STOP = "com.dngro.transit.action.TRACK_STOP"
    private const val REFRESH_TIMEOUT_MS = 9_000L

    /** Starts following [arrival] (the next bus of a route + direction at a stop). Replaces any other. */
    fun start(
        context: Context,
        key: String,
        stopId: String,
        stopName: String,
        route: String,
        destination: String,
        arrival: BusArrivalDetail,
    ) {
        val eta = arrival.expected ?: return
        val bus =
            TrackedBus(
                key = key,
                stopId = stopId,
                stopName = stopName,
                route = route,
                destination = destination,
                etaMillis = eta.toEpochMilli(),
                live = arrival.live,
                startedAtMillis = System.currentTimeMillis(),
            )
        AppPrefs.saveTrackedBus(context, bus)
        step(context, bus)
    }

    fun cancel(
        context: Context,
        @Suppress("UNUSED_PARAMETER") key: String? = null,
    ) {
        AppPrefs.saveTrackedBus(context, null)
        context.getSystemService(AlarmManager::class.java)?.cancel(refreshIntent(context))
        NotificationManagerCompat.from(context).cancel(LIVE_NOTIFICATION_ID)
    }

    /**
     * The key of the bus being followed, if any (the bell shows as on for it). Alarms are lost on
     * a reboot or force-stop, so if the refresh alarm is gone this picks tracking back up.
     */
    fun activeKeys(context: Context): Set<String> {
        val bus = AppPrefs.loadTrackedBus(context) ?: return emptySet()
        if (trackStep(bus, Instant.now()) == TrackStep.FINISH) {
            cancel(context)
            return emptySet()
        }
        val alarmSet =
            PendingIntent.getBroadcast(
                context,
                1,
                Intent(context, ArrivalAlertReceiver::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) != null
        if (!alarmSet) step(context, bus)
        return setOf(bus.key)
    }

    /** True when refreshes can run on time (the "Alarms & reminders" permission). */
    fun exactAlarmsAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: false
    }

    /** Opens the "Alarms & reminders" setting the first time tracking starts without it. */
    fun askForExactAlarmsOnce(context: Context) {
        if (exactAlarmsAllowed(context) || AppPrefs.askedForExactAlarms(context)) return
        AppPrefs.setAskedForExactAlarms(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val intent =
            Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                .setData(android.net.Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            android.widget.Toast
                .makeText(context, "Allow alarms so the bus countdown stays on time", android.widget.Toast.LENGTH_LONG)
                .show()
        } catch (e: android.content.ActivityNotFoundException) {
            // Some watches have no such screen; tracking still works, refreshes may just run late.
        }
    }

    /** One refresh: fetch the latest prediction for the tracked bus and update the Live Update. */
    internal suspend fun refresh(context: Context) {
        val tracked = AppPrefs.loadTrackedBus(context) ?: return
        val now = Instant.now()
        val updated =
            withTimeoutOrNull(REFRESH_TIMEOUT_MS) { latestPrediction(context, tracked, now) }
                ?: tracked // offline or slow: keep the last prediction; the chip keeps counting down
        // A newer start() may have replaced the bus while this refresh was fetching.
        if (AppPrefs.loadTrackedBus(context)?.key != tracked.key) return
        AppPrefs.saveTrackedBus(context, updated)
        step(context, updated)
    }

    private suspend fun latestPrediction(
        context: Context,
        bus: TrackedBus,
        now: Instant,
    ): TrackedBus? =
        try {
            val repository = BusRepositories.forContext(context)
            val monitoring = repository.getStopMonitoring(bus.stopId)
            val schedule = ScheduleCache.get(repository, bus.stopId, timeoutMs = 4_000L)
            val arrivals =
                buildRoutes(
                    stopArrivals =
                        listOf(
                            StopArrivals(MtaStop(id = bus.stopId, name = bus.stopName), 0f, monitoring.journeys, monitoring.alerts, schedule),
                        ),
                    routeLongNames = emptyMap(),
                    favoriteKeys = emptySet(),
                    maxRoutes = Int.MAX_VALUE,
                    now = now,
                ).firstOrNull { it.routeShortName == bus.route }
                    ?.directions
                    ?.firstOrNull { it.destinationName == bus.destination }
                    ?.arrivals
                    .orEmpty()
            val same = followSameBus(arrivals, Instant.ofEpochMilli(bus.etaMillis), now)
            same?.expected?.let { bus.copy(etaMillis = it.toEpochMilli(), live = same.live) }
        } catch (e: Exception) {
            Log.w(TAG, "Refresh failed: ${e.message}")
            null
        }

    /** Applies the tracking rules: show / buzz / finish, then schedule the next refresh. */
    private fun step(
        context: Context,
        bus: TrackedBus,
    ) {
        val now = Instant.now()
        when (trackStep(bus, now)) {
            TrackStep.FINISH -> {
                cancel(context)
                return
            }
            TrackStep.BUZZ -> {
                buzz(context, bus)
                val buzzed = bus.copy(buzzed = true)
                AppPrefs.saveTrackedBus(context, buzzed)
                showLiveUpdate(context, buzzed, now)
                scheduleRefresh(context, nextRefreshSeconds(buzzed, now))
            }
            TrackStep.KEEP -> {
                showLiveUpdate(context, bus, now)
                scheduleRefresh(context, nextRefreshSeconds(bus, now))
            }
        }
    }

    private fun showLiveUpdate(
        context: Context,
        bus: TrackedBus,
        now: Instant,
    ) {
        ensureChannels(context)
        val eta = Instant.ofEpochMilli(bus.etaMillis)
        val minutes = minutesUntil(eta, now)
        val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.US).withZone(ZoneId.systemDefault()).format(eta)
        val title = if (minutes <= 0L) "${bus.route} arriving now" else "${bus.route} in $minutes min"
        val source = if (bus.live) "Live" else "Scheduled"
        val builder =
            NotificationCompat
                .Builder(context, LIVE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bus_notification)
                .setContentTitle(title)
                .setContentText("to ${bus.destination} · ${bus.stopName}")
                .setSubText("$source · arrives $clock")
                // The system counts down to this time on the status chip and in the notification.
                .setWhen(bus.etaMillis)
                .setShowWhen(true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setRequestPromotedOngoing(true)
                .setContentIntent(openAppIntent(context))
                .setDeleteIntent(stopIntent(context))
                .addAction(0, "Stop", stopIntent(context))
        shortChipText(bus, now)?.let { builder.setShortCriticalText(it) }
        post(context, LIVE_NOTIFICATION_ID, builder.build())
    }

    private fun buzz(
        context: Context,
        bus: TrackedBus,
    ) {
        ensureChannels(context)
        val notification =
            NotificationCompat
                .Builder(context, BUZZ_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bus_notification)
                .setContentTitle("${bus.route} is almost here")
                .setContentText("to ${bus.destination} · about 2 min to ${bus.stopName}")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVibrate(longArrayOf(0, 300, 150, 300))
                .setAutoCancel(true)
                .setContentIntent(openAppIntent(context))
                .build()
        post(context, BUZZ_NOTIFICATION_ID, notification)
    }

    private fun post(
        context: Context,
        id: Int,
        notification: android.app.Notification,
    ) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // Notification permission not granted: nothing to show.
        }
    }

    private fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            // Not IMPORTANCE_MIN: Live Updates need at least default importance to be promoted.
            NotificationChannel(LIVE_CHANNEL_ID, "Bus tracking", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(BUZZ_CHANNEL_ID, "Bus arrival alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 150, 300)
            },
        )
    }

    private fun scheduleRefresh(
        context: Context,
        inSeconds: Long,
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val at = System.currentTimeMillis() + inSeconds * 1000
        val pending = refreshIntent(context)
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        try {
            if (exactAllowed) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                // May run a little late in battery saving; the chip still counts down meanwhile.
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        } catch (e: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    private fun refreshIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, ArrivalAlertReceiver::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun stopIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            2,
            Intent(context, ArrivalAlertReceiver::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

/** Refresh alarms and the notification's Stop button / swipe-away. */
class ArrivalAlertReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.action) {
            ArrivalAlerts.ACTION_STOP -> ArrivalAlerts.cancel(context)
            ArrivalAlerts.ACTION_REFRESH -> {
                val pending = goAsync()
                receiverScope.launch {
                    try {
                        ArrivalAlerts.refresh(context.applicationContext)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    private companion object {
        val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
