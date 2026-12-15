package com.dngro.transit.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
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
import com.dngro.transit.data.DisplayPrefs
import com.dngro.transit.presentation.theme.MtaPastelBlue
import java.time.Instant

// Every route at one stop, opened by tapping a stop name.

/** Every route at one stop (opened by tapping a stop name), soonest first. */
@Composable
internal fun StopScreen(
    state: StopViewState?,
    now: Instant,
    display: DisplayPrefs,
    alertKeys: Set<String>,
    onFavoriteToggle: (BusRouteUiModel, BusDirectionUiModel) -> Unit,
    onAlert: (BusRouteUiModel, BusDirectionUiModel) -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberScalingLazyListState()
    val stopId = (state as? StopViewState.Success)?.stopId
    // Start with every route open: this screen is about one stop, so show everything at it.
    var expanded by remember(stopId) {
        mutableStateOf(
            (state as? StopViewState.Success)
                ?.routes
                ?.map { it.routeShortName }
                ?.toSet()
                .orEmpty(),
        )
    }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
    ) {
        when (state) {
            null, is StopViewState.Loading ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(indicatorColor = MtaPastelBlue, trackColor = MtaPastelBlue.copy(alpha = 0.2f))
                }
            is StopViewState.Error ->
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = state.message, textAlign = TextAlign.Center, style = MaterialTheme.typography.body2)
                    Spacer(modifier = Modifier.height(8.dp))
                    CompactButton(onClick = onBack) { Icon(Icons.Default.Close, contentDescription = "Back") }
                }
            is StopViewState.Success ->
                ScalingLazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    rotaryScrollableBehavior = RotaryScrollableDefaults.behavior(listState),
                ) {
                    item { ListHeader { Text(state.stopName, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis) } }
                    items(state.routes) { route ->
                        BusRouteGroup(
                            route = route,
                            expandedRouteIds = expanded,
                            now = now,
                            display = display,
                            alertKeys = alertKeys,
                            onRouteToggle = {
                                expanded =
                                    if (route.routeShortName in expanded) {
                                        expanded - route.routeShortName
                                    } else {
                                        expanded + route.routeShortName
                                    }
                            },
                            onFavoriteToggle = { direction -> onFavoriteToggle(route, direction) },
                            onAlertToggle = { direction -> onAlert(route, direction) },
                            onStopClick = null,
                        )
                    }
                    item {
                        CompactButton(onClick = onBack) { Icon(Icons.Default.Close, contentDescription = "Close") }
                    }
                }
        }
    }
}
