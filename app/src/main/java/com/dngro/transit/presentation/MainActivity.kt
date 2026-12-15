package com.dngro.transit.presentation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.ambient.AmbientLifecycleObserver
import com.dngro.transit.BuildConfig
import com.dngro.transit.presentation.theme.TransitTheme
import kotlinx.coroutines.delay

// The one activity: permissions, ambient mode, auto-refresh, then [BusApp].

class MainActivity : ComponentActivity() {
    private val viewModel: BusViewModel by viewModels()

    /** True while the watch is in its dimmed, low-power "always on" display state. */
    private var isAmbient by mutableStateOf(false)

    /** Bumped by the system about once a minute in ambient mode, where timers don't run. */
    private var ambientTick by mutableIntStateOf(0)

    private val ambientCallback =
        object : AmbientLifecycleObserver.AmbientLifecycleCallback {
            override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                isAmbient = true
            }

            override fun onExitAmbient() {
                isAmbient = false
            }

            override fun onUpdateAmbient() {
                ambientTick++
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setTheme(android.R.style.Theme_DeviceDefault)

        lifecycle.addObserver(AmbientLifecycleObserver(this, ambientCallback))
        applyApiKeyFromIntent(intent)

        setContent {
            TransitTheme {
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current
                val ambient = isAmbient
                var hasPermission by remember { mutableStateOf(context.hasLocationPermission()) }
                val permissionLauncher =
                    rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestMultiplePermissions(),
                    ) { permissions ->
                        hasPermission = permissions.values.any { it }
                    }

                // Ask straight away on first launch, but only if we don't already have it.
                LaunchedEffect(Unit) {
                    if (!hasPermission) permissionLauncher.launch(LOCATION_PERMISSIONS)
                }

                // Pick up a permission granted in system Settings when the user returns.
                LaunchedEffect(lifecycleOwner) {
                    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        hasPermission = context.hasLocationPermission()
                    }
                }

                if (hasPermission) {
                    // Load when the app comes to the foreground (if stale), then keep fresh
                    // while the screen is on. Nothing runs while backgrounded or in ambient
                    // mode; leaving ambient mode restarts this and refreshes if needed.
                    LaunchedEffect(lifecycleOwner, ambient) {
                        if (!ambient) {
                            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                                viewModel.refreshAlertKeys()
                                viewModel.refreshIfStale()
                                while (true) {
                                    delay(AUTO_REFRESH_CHECK_MS)
                                    viewModel.refreshIfStale(retryErrors = false)
                                }
                            }
                        }
                    }
                    BusApp(viewModel, ambient, ambientTick)
                } else {
                    PermissionScreen(onAllow = { permissionLauncher.launch(LOCATION_PERMISSIONS) })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyApiKeyFromIntent(intent)
    }

    /**
     * Lets a key be pushed over adb instead of typed on the watch:
     * `adb shell am start -n com.dngro.nycbuses/com.dngro.transit.presentation.MainActivity --es mta_api_key YOUR_KEY`
     * Debug builds only: in a release build no other app can swap the key.
     */
    private fun applyApiKeyFromIntent(intent: Intent?) {
        if (!BuildConfig.DEBUG) return
        val key = intent?.getStringExtra(EXTRA_API_KEY) ?: return
        intent.removeExtra(EXTRA_API_KEY) // don't re-apply when the activity is recreated
        viewModel.saveApiKey(key)
    }

    companion object {
        const val EXTRA_API_KEY = "mta_api_key"
    }
}

internal val LOCATION_PERMISSIONS =
    arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

/** While the screen is on, check this often whether the results are old enough to refresh. */
internal const val AUTO_REFRESH_CHECK_MS = 30_000L

internal fun Context.hasLocationPermission(): Boolean =
    LOCATION_PERMISSIONS.any {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }
