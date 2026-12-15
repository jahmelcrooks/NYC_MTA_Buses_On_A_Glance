package com.dngro.transit.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TitleCard
import com.dngro.transit.data.DisplayPrefs
import com.dngro.transit.data.favoriteKey
import com.dngro.transit.presentation.theme.MtaPastelBlue
import com.dngro.transit.presentation.theme.MtaPastelGold
import com.dngro.transit.presentation.theme.MtaPastelGreen
import com.dngro.transit.presentation.theme.MtaPastelPurple
import com.dngro.transit.presentation.theme.MtaPastelRed
import java.time.Instant

// Pieces of the bus list: route cards, direction rows, the "Next bus" card, live/scheduled marker.

@Composable
fun BusRouteGroup(
    route: BusRouteUiModel,
    expandedRouteIds: Set<String>,
    now: Instant,
    display: DisplayPrefs,
    alertKeys: Set<String>,
    onRouteToggle: () -> Unit,
    onFavoriteToggle: (BusDirectionUiModel) -> Unit,
    onAlertToggle: (BusDirectionUiModel) -> Unit,
    onStopClick: ((BusDirectionUiModel) -> Unit)?,
) {
    val isRouteExpanded = expandedRouteIds.contains(route.routeShortName)
    val badgeColor =
        if (route.routeShortName.contains("SBS", ignoreCase = true)) {
            MtaPastelPurple
        } else {
            MtaPastelBlue
        }

    TitleCard(
        onClick = onRouteToggle,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // MTA Route Badge Chip
                Box(
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeColor)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = route.routeShortName,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.Black,
                        fontSize = 14.sp,
                    )
                }
                if (route.alerts.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "⚠", color = MtaPastelGold, fontSize = 14.sp)
                }
                Spacer(modifier = Modifier.weight(1f))
                Icon(
                    imageVector = if (isRouteExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                )
            }
        },
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    if (route.isPinned) {
                        Modifier.border(1.5.dp, MtaPastelGold, RoundedCornerShape(24.dp))
                    } else {
                        Modifier
                    },
                ),
    ) {
        if (isRouteExpanded) {
            Column {
                route.alerts.forEach { alert ->
                    Text(
                        text = "⚠ $alert",
                        style = MaterialTheme.typography.caption2,
                        color = MtaPastelGold,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                route.directions.forEach { direction ->
                    DirectionItem(
                        routeName = route.routeShortName,
                        direction = direction,
                        now = now,
                        display = display,
                        alertActive = favoriteKey(direction.stopId, route.routeShortName, direction.destinationName) in alertKeys,
                        onFavoriteToggle = { onFavoriteToggle(direction) },
                        onAlertToggle = { onAlertToggle(direction) },
                        onStopClick = onStopClick?.let { click -> { click(direction) } },
                    )
                    Spacer(
                        modifier =
                            Modifier
                                .height(1.dp)
                                .fillMaxWidth()
                                .background(MaterialTheme.colors.onSurface.copy(alpha = 0.1f)),
                    )
                }
            }
        }
    }
}

@Composable
fun DirectionItem(
    routeName: String,
    direction: BusDirectionUiModel,
    now: Instant,
    display: DisplayPrefs,
    alertActive: Boolean,
    onFavoriteToggle: () -> Unit,
    onAlertToggle: () -> Unit,
    onStopClick: (() -> Unit)?,
) {
    val formatter = remember(display.hour24) { clockFormatter(display.hour24) }
    val walkSec = walkSeconds(direction.stopDistanceMeters)
    val distanceText =
        if (direction.stopDistanceMeters < Float.MAX_VALUE / 2) {
            formatDistanceToUser(direction.stopDistanceMeters, display.metric)
        } else {
            direction.stopDistanceText
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // Star this route + direction + stop: it then shows live on the tile and watch face.
            // 48dp touch target (Wear OS quality guideline), drawn as a 20dp star.
            Box(
                modifier =
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onFavoriteToggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (direction.isPinned) Icons.Default.Star else Icons.Outlined.StarBorder,
                    contentDescription =
                        if (direction.isPinned) {
                            "Unstar $routeName to ${direction.destinationName}"
                        } else {
                            "Star $routeName to ${direction.destinationName}"
                        },
                    tint = if (direction.isPinned) MtaPastelGold else MaterialTheme.colors.onSurface.copy(alpha = 0.5f),
                    modifier = Modifier.size(20.dp),
                )
            }
            // Pushes distance and bell to the right; the destination gets its own line below.
            Spacer(modifier = Modifier.weight(1f))
            if (distanceText.isNotEmpty()) {
                Text(
                    text = distanceText,
                    style = MaterialTheme.typography.caption2,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                )
            }
            // Bell: buzz shortly before the next bus arrives. 48dp touch target, like the star.
            Box(
                modifier =
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onAlertToggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (alertActive) Icons.Default.Notifications else Icons.Outlined.NotificationsNone,
                    contentDescription = if (alertActive) "Stop tracking this bus" else "Track the next bus (Live Update)",
                    tint = if (alertActive) MtaPastelGreen else MaterialTheme.colors.onSurface.copy(alpha = 0.5f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Full width and up to two lines, so long names like "KINGS PLAZA" aren't cut off.
        Text(
            text = "to ${direction.destinationName}",
            style = MaterialTheme.typography.caption1,
            fontWeight = FontWeight.Bold,
            color = MtaPastelGold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )

        val walk = walkLabel(direction.stopDistanceMeters)
        Text(
            text = "at ${direction.stopName}" + if (walk.isNotEmpty()) " · $walk" else "",
            style = MaterialTheme.typography.caption2,
            color = MaterialTheme.colors.onSurface.copy(alpha = 0.6f),
            textDecoration = if (onStopClick != null) TextDecoration.Underline else null,
            modifier =
                Modifier
                    .then(if (onStopClick != null) Modifier.clickable { onStopClick() } else Modifier)
                    .padding(top = 2.dp, bottom = 4.dp),
        )

        val upcoming = direction.upcoming(now)
        if (upcoming.isEmpty()) {
            Text(
                text = "No scheduled buses",
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.onSurface.copy(alpha = 0.4f),
            )
        } else {
            upcoming.forEach { arrival ->
                val minutes = arrival.expected?.let { minutesUntil(it, now) }
                val minutesText =
                    when {
                        minutes == null -> ""
                        minutes <= 0L -> "Arriving"
                        else -> "$minutes min away"
                    }
                val reach = reachability(arrival.expected, now, walkSec)
                val clockTime =
                    when (reach) {
                        Reach.TOO_SOON -> "too soon"
                        Reach.TIGHT -> "hurry"
                        Reach.OK -> arrival.expected?.let { formatter.format(it) }.orEmpty()
                    }
                val isArriving = minutes != null && minutes <= 1L
                val timeColor =
                    when {
                        reach == Reach.TOO_SOON -> MaterialTheme.colors.onSurface.copy(alpha = 0.4f)
                        !arrival.live -> MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
                        isArriving -> MtaPastelGreen
                        else -> MtaPastelGold
                    }

                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LiveIndicator(live = arrival.live)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (minutesText.isEmpty()) arrival.distanceText else "${arrival.distanceText} ($minutesText)",
                            style = MaterialTheme.typography.body2,
                            color = timeColor,
                            fontWeight = if (isArriving && arrival.live) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                    Text(
                        text = clockTime,
                        style = MaterialTheme.typography.caption2,
                        color = if (reach == Reach.TIGHT) MtaPastelGold else MaterialTheme.colors.onSurface.copy(alpha = 0.5f),
                    )
                }
                // Only on buses that report it (part of the fleet).
                val crowd = crowdLabel(arrival.crowding, arrival.passengers)
                if (crowd.isNotEmpty()) {
                    Text(
                        text = "● $crowd",
                        style = MaterialTheme.typography.caption2,
                        color = crowdColor(arrival.crowding),
                    )
                }
            }
        }
    }
}

/** The one bus to catch, big, at the top: route, minutes, "2 stops away" and walking time. */
@Composable
internal fun NextBusCard(
    next: NextBus,
    now: Instant,
) {
    val minutes = minutesUntil(next.expected, now)
    val timeText = if (minutes <= 0L) "Now" else "$minutes min"
    // A bus that's too soon to walk to still stands out: it's right there.
    val color =
        when (next.reach) {
            Reach.TOO_SOON, Reach.TIGHT -> MtaPastelGold
            Reach.OK -> MtaPastelGreen
        }
    val hint =
        when (next.reach) {
            Reach.TOO_SOON -> "Too soon to walk there · ${next.walkLabel}"
            Reach.TIGHT -> "Hurry · ${next.walkLabel}"
            Reach.OK -> next.walkLabel
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colors.surface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Next bus",
            style = MaterialTheme.typography.caption2,
            color = MaterialTheme.colors.onSurface.copy(alpha = 0.6f),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveIndicator(live = next.live)
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = next.route, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Color.White)
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = timeText, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = color)
        }
        Text(
            text = "to ${next.destination}",
            style = MaterialTheme.typography.caption2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val detail = listOf(next.stopsAwayText, hint).filter { it.isNotEmpty() }.joinToString(" · ")
        val crowd = crowdLabel(next.crowding, next.passengers)
        if (crowd.isNotEmpty()) {
            Text(
                text = "● $crowd",
                style = MaterialTheme.typography.caption2,
                color = crowdColor(next.crowding),
            )
        }
        if (detail.isNotEmpty()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.caption2,
                color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
        }
        if (next.thenRoute != null && next.thenExpected != null) {
            val thenMinutes = minutesUntil(next.thenExpected, now)
            Text(
                text = "Then ${next.thenRoute} in $thenMinutes min",
                style = MaterialTheme.typography.caption2,
                color = MtaPastelGreen,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun crowdColor(level: Crowding?): Color =
    when (level) {
        Crowding.SEATS -> MtaPastelGreen
        Crowding.STANDING -> MtaPastelGold
        Crowding.FULL -> MtaPastelRed
        null -> MaterialTheme.colors.onSurface.copy(alpha = 0.6f)
    }

/**
 * Live vs timetable marker: a soft green dot for a tracked bus's real-time prediction, a faint
 * clock for a scheduled time (from the timetable, or a bus still waiting at its terminal).
 */
@Composable
internal fun LiveIndicator(live: Boolean) {
    if (live) {
        Box(
            modifier =
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(MtaPastelGreen.copy(alpha = 0.85f))
                    .semantics { contentDescription = "Live" },
        )
    } else {
        Icon(
            imageVector = Icons.Outlined.Schedule,
            contentDescription = "Scheduled",
            tint = MaterialTheme.colors.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.size(12.dp),
        )
    }
}
