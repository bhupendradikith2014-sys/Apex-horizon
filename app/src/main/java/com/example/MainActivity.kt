package com.example

import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ScreenMode
import com.example.ui.GameViewModel
import com.example.ui.GarageOverlay
import com.example.ui.MainMenuOverlay
import com.example.ui.PauseOverlay
import com.example.ui.RacingHudOverlay
import com.example.ui.SettingsOverlay
import com.example.ui.theme.ApexHorizonTheme

class MainActivity : ComponentActivity() {
    private val viewModel: GameViewModel by viewModels()
    private var glSurfaceView: GLSurfaceView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        setContent {
            ApexHorizonTheme {
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val screenMode by viewModel.screenMode.collectAsStateWithLifecycle()
                val showSettings by viewModel.showSettings.collectAsStateWithLifecycle()
                val hud by viewModel.hud.collectAsStateWithLifecycle()

                BackHandler(enabled = screenMode != ScreenMode.MENU || showSettings) {
                    when {
                        showSettings -> viewModel.setSettingsVisible(false)
                        screenMode == ScreenMode.PLAYING -> viewModel.togglePause()
                        screenMode == ScreenMode.PAUSED -> viewModel.togglePause()
                        screenMode == ScreenMode.GARAGE -> viewModel.openMenu()
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    // Live Full-Screen OpenGL ES 3D World & Showroom
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            GLSurfaceView(ctx).apply {
                                setEGLContextClientVersion(2)
                                setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                                preserveEGLContextOnPause = true
                                setRenderer(viewModel.renderer)
                                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                                glSurfaceView = this
                            }
                        }
                    )

                    // Active Overlay UI
                    when (screenMode) {
                        ScreenMode.MENU -> MainMenuOverlay(
                            settings = settings,
                            onPlay = { viewModel.startRace() },
                            onGarage = { viewModel.openGarage() },
                            onSettings = { viewModel.setSettingsVisible(true) },
                            onCycleTime = { viewModel.cycleTimeOfDay() },
                            onOrbitDrag = { dx, dy -> viewModel.orbitGarage(dx, dy) }
                        )
                        ScreenMode.GARAGE -> GarageOverlay(
                            settings = settings,
                            onSelectCar = { viewModel.selectCar(it) },
                            onDrive = { viewModel.startRace() },
                            onBack = { viewModel.openMenu() },
                            onOrbitDrag = { dx, dy -> viewModel.orbitGarage(dx, dy) }
                        )
                        ScreenMode.PLAYING -> RacingHudOverlay(
                            viewModel = viewModel,
                            settings = settings,
                            hud = hud
                        )
                        ScreenMode.PAUSED -> PauseOverlay(
                            onResume = { viewModel.togglePause() },
                            onReset = { viewModel.resetCarOnRoad() },
                            onGarage = { viewModel.openGarage() },
                            onSettings = { viewModel.setSettingsVisible(true) },
                            onMainMenu = { viewModel.openMenu() }
                        )
                    }

                    if (showSettings) {
                        SettingsOverlay(
                            settings = settings,
                            onQuality = { viewModel.setQuality(it) },
                            onTime = { viewModel.setTimeOfDay(it) },
                            onSteering = { viewModel.setSteeringMode(it) },
                            onToggleFps30 = { viewModel.toggleFpsLock() },
                            onToggleSound = { viewModel.toggleSound() },
                            onClose = { viewModel.setSettingsVisible(false) }
                        )
                    }
                }
            }
        }
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        glSurfaceView?.onResume()
        viewModel.onResume()
    }

    override fun onPause() {
        super.onPause()
        viewModel.onPause()
        glSurfaceView?.onPause()
    }
}
