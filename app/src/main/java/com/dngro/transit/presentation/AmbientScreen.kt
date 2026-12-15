package com.dngro.transit.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import java.time.Instant

// Low-power always-on screen: a few upcoming buses in grey, updated once a minute.

/**
 * The low-power "always on" view: black background, plain text, no colour fills, and nothing
 * that animates. It lists the next bus for the first few directions.
 */
@Composable
internal fun AmbientScreen(
    state: UiState,
    now: Instant,
) {
    Scaffold(timeText = { TimeText() }) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (state is UiState.Success) {
                    state.routes
                        .flatMap { route -> route.directions.map { route to it } }
                        .take(AMBIENT_ROWS)
                        .forEach { (route, direction) ->
                            val next = direction.upcoming(now).firstNotNullOfOrNull { it.expected }
                            val minutes = next?.let { minutesUntil(it, now) }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = route.routeShortName,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = direction.destinationName,
                                    color = Color.LightGray,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text =
                                        when {
                                            minutes == null -> "–"
                                            minutes <= 0L -> "Now"
                                            else -> "$minutes min"
                                        },
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                } else {
                    Text(text = "NYC Buses", color = Color.White, fontSize = 14.sp)
                    Text(text = "Raise your wrist to refresh", color = Color.LightGray, fontSize = 12.sp)
                }
            }
        }
    }
}

internal const val AMBIENT_ROWS = 4
