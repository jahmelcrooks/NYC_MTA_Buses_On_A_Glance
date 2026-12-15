// Remote Compose APIs are currently restricted to their library group (as in Google's sample).
@file:SuppressLint("RestrictedApi")

package com.dngro.transit.widget

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteBox
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.padding
import androidx.compose.remote.creation.compose.state.rc
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rs
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.glance.wear.AssociateWithGlanceWearWidget
import androidx.glance.wear.GlanceWearWidget
import androidx.glance.wear.GlanceWearWidgetService
import androidx.glance.wear.WearWidgetBrush
import androidx.glance.wear.WearWidgetData
import androidx.glance.wear.WearWidgetDocument
import androidx.glance.wear.color
import androidx.glance.wear.core.ContainerInfo
import androidx.glance.wear.core.WearWidgetParams
import androidx.wear.compose.remote.material3.RemoteMaterialTheme
import androidx.wear.compose.remote.material3.RemoteText
import com.dngro.transit.data.AppPrefs
import com.dngro.transit.data.BusRepositories
import com.dngro.transit.data.ScheduleCache
import com.dngro.transit.presentation.FavoriteStatus
import com.dngro.transit.presentation.TileCard
import com.dngro.transit.presentation.loadFavoriteStatuses
import com.dngro.transit.presentation.tileCard
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant

private val CardColor = Color(0xFF222327)
private val Gold = Color(0xFFFFD166)
private val Green = Color(0xFF70C1B3)
private val LightGray = Color(0xFFBBBBBB)

/**
 * Wear Widget (Wear OS 7): the starred buses in a small (1 bus) or large (2 buses) card in the
 * widget carousel. Built on Glance Wear + Remote Compose, which are still alpha. The existing
 * tile keeps serving older watches (see the manifest).
 */
@AssociateWithGlanceWearWidget(BusWidget::class)
class BusWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = BusWidget()
}

class BusWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(
        context: Context,
        params: WearWidgetParams,
    ): WearWidgetData {
        val small = params.containerType == ContainerInfo.CONTAINER_TYPE_SMALL
        val lines = widgetLines(context, maxBuses = if (small) 1 else 2)
        return WearWidgetDocument(background = WearWidgetBrush.color(CardColor.rc)) {
            BusWidgetContent(lines)
        }
    }

    companion object {
        /** Ask the watch to redraw the widget, e.g. after the user stars a bus. */
        suspend fun refreshAll(context: Context) {
            try {
                BusWidget().triggerUpdateAll(context)
            } catch (e: Exception) {
                // Older watches have no widget host; nothing to refresh.
            }
        }
    }
}

/** One line of widget text and its colour. */
internal data class WidgetLine(
    val text: String,
    val color: Color,
)

private suspend fun widgetLines(
    context: Context,
    maxBuses: Int,
): List<WidgetLine> {
    if (AppPrefs.apiKey(context).isBlank()) {
        return listOf(WidgetLine("NYC Buses", Gold), WidgetLine("Open the app to add a key", LightGray))
    }
    val favorites = AppPrefs.loadFavorites(context)
    if (favorites.isEmpty()) {
        return listOf(WidgetLine("No starred buses", Gold), WidgetLine("Star a bus in the app", LightGray))
    }
    val repository = BusRepositories.forContext(context)
    val statuses =
        withTimeoutOrNull(8_000L) {
            loadFavoriteStatuses(repository, favorites, maxBuses) { stopId ->
                ScheduleCache.get(repository, stopId, timeoutMs = 2_500L)
            }
        } ?: favorites.take(maxBuses).map { FavoriteStatus(it, null) }
    val now = Instant.now()
    return statuses.map { tileCard(it, now) }.flatMap { widgetLinesFor(it) }
}

/** "B9  3, 14 min" (gold if live, grey if scheduled) and "to KINGS PLAZA". */
internal fun widgetLinesFor(card: TileCard): List<WidgetLine> =
    listOf(
        WidgetLine("${card.route}  ${card.times}", if (card.live) Gold else LightGray),
        WidgetLine(card.destination, if (card.live) Green else LightGray),
    )

@RemoteComposable
@Composable
private fun BusWidgetContent(lines: List<WidgetLine>) {
    RemoteMaterialTheme {
        RemoteBox(
            modifier = RemoteModifier.fillMaxSize(),
            contentAlignment = RemoteAlignment.Center,
        ) {
            RemoteColumn(horizontalAlignment = RemoteAlignment.CenterHorizontally) {
                lines.forEachIndexed { index, line ->
                    val heading = index % 2 == 0
                    RemoteText(
                        text = line.text.rs,
                        color = line.color.rc,
                        style =
                            if (heading) {
                                RemoteMaterialTheme.typography.titleSmall
                            } else {
                                RemoteMaterialTheme.typography.bodySmall
                            },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = RemoteModifier.padding(bottom = if (heading) 0.rdp else 4.rdp),
                    )
                }
            }
        }
    }
}
