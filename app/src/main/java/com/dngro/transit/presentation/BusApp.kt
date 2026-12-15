package com.dngro.transit.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.CompactButton
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.dngro.transit.alerts.ArrivalAlerts
import com.dngro.transit.data.favoriteKey
import com.dngro.transit.presentation.theme.MtaPastelBlue
import com.dngro.transit.presentation.theme.MtaPastelGold
import com.dngro.transit.presentation.theme.MtaPastelGreen
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Top-level UI: picks the screen (list, settings, API key, stop) and draws the bus list.

@Composable
fun BusApp(
    viewModel: BusViewModel,
    ambient: Boolean = false,
    ambientTick: Int = 0,
) {
    val listState = rememberScalingLazyListState()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val radiusMiles by viewModel.radiusMiles.collectAsStateWithLifecycle()
    val display by viewModel.display.collectAsStateWithLifecycle()
    val alertKeys by viewModel.alertKeys.collectAsStateWithLifecycle()
    val stopView by viewModel.stopView.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Notification permission is only asked for when the user first taps a bell (Android 13+).
    var pendingAlert by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            if (granted) {
                pendingAlert?.invoke()
            } else {
                Toast.makeText(context, "Allow notifications to track buses", Toast.LENGTH_SHORT).show()
            }
            pendingAlert = null
        }
    val onAlert: (BusRouteUiModel, BusDirectionUiModel) -> Unit = { route, direction ->
        val run = {
            val wasTracking = favoriteKey(direction.stopId, route.routeShortName, direction.destinationName) in alertKeys
            if (!viewModel.toggleAlert(route, direction)) {
                Toast.makeText(context, "No upcoming bus to track", Toast.LENGTH_SHORT).show()
            } else if (!wasTracking) {
                // Without "Alarms & reminders" the refreshes (and the 2-minute buzz) can run late
                // while the watch sleeps. Ask once; the countdown itself works either way.
                ArrivalAlerts.askForExactAlarmsOnce(context)
            }
        }
        val key = favoriteKey(direction.stopId, route.routeShortName, direction.destinationName)
        val needsPermission =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                key !in alertKeys &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pendingAlert = run
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            run()
        }
    }
    var screen by remember { mutableStateOf(Screen.List) }

    // Recompute "N min away" between network refreshes so labels never go stale.
    // ambientTick restarts this on each ambient update: in ambient mode the CPU sleeps between
    // updates, so the delay() below may never fire and the minutes would freeze.
    val now by produceState(initialValue = Instant.now(), ambient, ambientTick) {
        // The producer restarts when ambient changes but keeps the old value: refresh it at once.
        value = Instant.now()
        while (true) {
            delay(if (ambient) AMBIENT_TICK_MS else CLOCK_TICK_MS)
            value = Instant.now()
        }
    }

    if (ambient) {
        AmbientScreen(state = uiState, now = now)
        return
    }

    when (screen) {
        Screen.ApiKey -> {
            BackHandler { screen = Screen.List }
            ApiKeyScreen(
                onSave = { key ->
                    viewModel.saveApiKey(key)
                    screen = Screen.List
                },
                onCancel = { screen = Screen.List },
            )
            return
        }
        Screen.Stop -> {
            BackHandler {
                viewModel.closeStop()
                screen = Screen.List
            }
            StopScreen(
                state = stopView,
                now = now,
                display = display,
                alertKeys = alertKeys,
                onFavoriteToggle = { route, direction -> viewModel.toggleFavorite(route, direction) },
                onAlert = onAlert,
                onBack = {
                    viewModel.closeStop()
                    screen = Screen.List
                },
            )
            return
        }
        Screen.Settings -> {
            BackHandler { screen = Screen.List }
            SettingsScreen(
                radiusMiles = radiusMiles,
                onRadiusSelected = { viewModel.setRadiusMiles(it) },
                display = display,
                onMetricChange = { viewModel.setMetric(it) },
                onHour24Change = { viewModel.setHour24(it) },
                onClearApiKey = { viewModel.clearApiKey() },
                onEditApiKey = { screen = Screen.ApiKey },
                onDone = { screen = Screen.List },
            )
            return
        }
        Screen.List -> Unit
    }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colors.background),
            contentAlignment = Alignment.Center,
        ) {
            when (val state = uiState) {
                is UiState.Loading ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(
                            indicatorColor = MtaPastelBlue,
                            trackColor = MtaPastelBlue.copy(alpha = 0.2f),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Locating nearby buses...",
                            style = MaterialTheme.typography.caption2,
                            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                        )
                    }
                is UiState.Error ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Text(text = state.message, textAlign = TextAlign.Center, style = MaterialTheme.typography.body2)
                        Spacer(modifier = Modifier.height(12.dp))
                        if (state.needsApiKey) {
                            Chip(
                                onClick = { screen = Screen.ApiKey },
                                label = { Text("Enter API key") },
                                colors =
                                    ChipDefaults.primaryChipColors(
                                        backgroundColor = MtaPastelBlue,
                                        contentColor = Color.Black,
                                    ),
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CompactButton(
                                    onClick = { viewModel.refresh() },
                                    colors = ButtonDefaults.buttonColors(backgroundColor = MtaPastelBlue),
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.Black)
                                }
                                CompactButton(onClick = { screen = Screen.Settings }) {
                                    Icon(Icons.Default.Settings, contentDescription = "Settings")
                                }
                            }
                        }
                    }
                is UiState.Success -> {
                    ScalingLazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        // Crown / rotating bezel scrolls the list (this is also the default).
                        rotaryScrollableBehavior = RotaryScrollableDefaults.behavior(listState),
                    ) {
                        item {
                            ListHeader {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier =
                                            Modifier
                                                .size(8.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(MtaPastelGreen),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "NYC Buses On A Glance",
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colors.onBackground,
                                    )
                                }
                            }
                        }
                        if (state.stale || state.fromCache) {
                            item {
                                Text(
                                    text =
                                        if (state.stale) {
                                            "Couldn't update · showing last results"
                                        } else {
                                            "Updating…"
                                        },
                                    style = MaterialTheme.typography.caption2,
                                    color = MtaPastelGold,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        nextBus(state.routes, now)?.let { next ->
                            item { NextBusCard(next = next, now = now) }
                        }
                        items(state.routes) { route ->
                            BusRouteGroup(
                                route = route,
                                expandedRouteIds = state.expandedRouteIds,
                                now = now,
                                display = display,
                                alertKeys = alertKeys,
                                onRouteToggle = { viewModel.toggleRouteExpansion(route.routeShortName) },
                                onFavoriteToggle = { direction -> viewModel.toggleFavorite(route, direction) },
                                onAlertToggle = { direction -> onAlert(route, direction) },
                                onStopClick = { direction ->
                                    viewModel.openStop(direction)
                                    screen = Screen.Stop
                                },
                            )
                        }
                        item {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    CompactButton(
                                        onClick = { viewModel.refresh() },
                                        enabled = !isRefreshing,
                                        colors = ButtonDefaults.buttonColors(backgroundColor = MtaPastelBlue),
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.Black)
                                    }
                                    CompactButton(onClick = { screen = Screen.Settings }) {
                                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The screens [BusApp] switches between. */
internal enum class Screen { List, Settings, ApiKey, Stop }

/** How often "N min away" labels are recomputed between network refreshes. */
internal const val CLOCK_TICK_MS = 15_000L

/** Ambient mode redraws about once a minute, so recompute no more often than that. */
internal const val AMBIENT_TICK_MS = 60_000L

internal fun clockFormatter(hour24: Boolean): DateTimeFormatter = DateTimeFormatter.ofPattern(if (hour24) "HH:mm" else "h:mm a", java.util.Locale.US).withZone(ZoneId.systemDefault())
