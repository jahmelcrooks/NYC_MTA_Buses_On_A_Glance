package com.dngro.transit.presentation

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CompactButton
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.dngro.transit.data.AppPrefs
import com.dngro.transit.data.DisplayPrefs
import com.dngro.transit.data.RADIUS_OPTIONS_MILES
import com.dngro.transit.data.radiusLabel
import com.dngro.transit.presentation.theme.MtaPastelBlue

// Location permission, API key entry and Settings screens.

@Composable
fun PermissionScreen(onAllow: () -> Unit) {
    Scaffold(timeText = { TimeText() }) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Location needed",
                style = MaterialTheme.typography.title3,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Allow location to find bus stops near you. If no prompt appears, enable it in Settings.",
                style = MaterialTheme.typography.caption2,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Chip(
                onClick = onAllow,
                label = { Text("Allow") },
                colors =
                    ChipDefaults.primaryChipColors(
                        backgroundColor = MtaPastelBlue,
                        contentColor = Color.Black,
                    ),
            )
        }
    }
}

/**
 * Type the MTA key on the watch. Typing 30-plus characters is slow, so the README also shows how
 * to push it over adb instead.
 */
@Composable
internal fun ApiKeyScreen(
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var text by remember { mutableStateOf("") }

    Scaffold(timeText = { TimeText() }) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "MTA API key",
                style = MaterialTheme.typography.title3,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colors.surface)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (text.isEmpty()) {
                    Text(
                        text = "Tap to type your key",
                        style = MaterialTheme.typography.caption2,
                        color = MaterialTheme.colors.onSurface.copy(alpha = 0.5f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CompactButton(onClick = onCancel) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel")
                }
                CompactButton(
                    onClick = { onSave(text) },
                    enabled = text.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(backgroundColor = MtaPastelBlue),
                ) {
                    Icon(Icons.Default.Check, contentDescription = "Save key", tint = Color.Black)
                }
            }
        }
    }
}

/** Search radius and API key. Radius changes apply (and reload) as soon as one is tapped. */
@Composable
internal fun SettingsScreen(
    radiusMiles: Double,
    onRadiusSelected: (Double) -> Unit,
    display: DisplayPrefs,
    onMetricChange: (Boolean) -> Unit,
    onHour24Change: (Boolean) -> Unit,
    onClearApiKey: () -> Unit,
    onEditApiKey: () -> Unit,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberScalingLazyListState()
    // Not observable state: re-read after the key is cleared by bumping this counter.
    var keyVersion by remember { mutableStateOf(0) }
    val hasUserKey = remember(keyVersion) { AppPrefs.hasUserApiKey(context) }
    val keyStatus = if (hasUserKey) "Custom key saved" else "Using built-in key"

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
    ) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            rotaryScrollableBehavior = RotaryScrollableDefaults.behavior(listState),
        ) {
            item { ListHeader { Text("Settings", fontWeight = FontWeight.Bold) } }
            item {
                Text(
                    text = "Search radius",
                    style = MaterialTheme.typography.caption2,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                )
            }
            items(RADIUS_OPTIONS_MILES) { miles ->
                val selected = miles == radiusMiles
                Chip(
                    onClick = { onRadiusSelected(miles) },
                    label = { Text(radiusLabel(miles)) },
                    icon =
                        if (selected) {
                            { Icon(Icons.Default.Check, contentDescription = "Selected", tint = Color.Black) }
                        } else {
                            null
                        },
                    colors =
                        if (selected) {
                            ChipDefaults.primaryChipColors(backgroundColor = MtaPastelBlue, contentColor = Color.Black)
                        } else {
                            ChipDefaults.secondaryChipColors()
                        },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                ToggleChip(
                    checked = display.metric,
                    onCheckedChange = onMetricChange,
                    label = { Text("Kilometres") },
                    toggleControl = {
                        Icon(
                            imageVector = if (display.metric) Icons.Default.Check else Icons.Default.Close,
                            contentDescription = if (display.metric) "On" else "Off",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                ToggleChip(
                    checked = display.hour24,
                    onCheckedChange = onHour24Change,
                    label = { Text("24-hour clock") },
                    toggleControl = {
                        Icon(
                            imageVector = if (display.hour24) Icons.Default.Check else Icons.Default.Close,
                            contentDescription = if (display.hour24) "On" else "Off",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Chip(
                    onClick = onEditApiKey,
                    label = { Text("MTA API key") },
                    secondaryLabel = { Text(keyStatus) },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (hasUserKey) {
                item {
                    Chip(
                        onClick = {
                            onClearApiKey()
                            keyVersion++
                        },
                        label = { Text("Clear saved key") },
                        colors = ChipDefaults.secondaryChipColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                CompactButton(
                    onClick = onDone,
                    colors = ButtonDefaults.buttonColors(backgroundColor = MtaPastelBlue),
                ) {
                    Icon(Icons.Default.Check, contentDescription = "Done", tint = Color.Black)
                }
            }
        }
    }
}
