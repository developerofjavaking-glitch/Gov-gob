package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.CityGlSurfaceView
import com.example.ui.components.ErrorScreen
import com.example.ui.components.GameHudOverlay
import com.example.ui.components.LoadingScreen
import com.example.ui.components.PauseMenuOverlay
import com.example.ui.components.VictoryOverlay
import com.example.ui.theme.ExplorerTheme
import com.example.viewmodel.ExplorerLoadState
import com.example.viewmodel.ExplorerViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: ExplorerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        setContent {
            ExplorerTheme {
                val loadState by viewModel.loadState.collectAsStateWithLifecycle()
                val hud by viewModel.hud.collectAsStateWithLifecycle()
                val settings by viewModel.settings.collectAsStateWithLifecycle()

                BackHandler(enabled = loadState is ExplorerLoadState.Ready) {
                    viewModel.togglePause()
                }

                when (val state = loadState) {
                    is ExplorerLoadState.Loading -> LoadingScreen()
                    is ExplorerLoadState.Error -> ErrorScreen(
                        message = state.message,
                        onRetry = viewModel::loadCityWorld
                    )
                    is ExplorerLoadState.Ready -> {
                        val context = LocalContext.current
                        val lifecycleOwner = LocalLifecycleOwner.current
                        val glView = remember(state.cityScene) {
                            CityGlSurfaceView(
                                context = context,
                                cityScene = state.cityScene,
                                collision = state.collision,
                                audioManager = viewModel.audioManager,
                                input = viewModel.input,
                                onHudUpdate = viewModel::onHudSnapshot
                            )
                        }

                        DisposableEffect(lifecycleOwner, glView) {
                            val observer = LifecycleEventObserver { _, event ->
                                when (event) {
                                    Lifecycle.Event.ON_RESUME -> glView.onResume()
                                    Lifecycle.Event.ON_PAUSE -> glView.onPause()
                                    else -> Unit
                                }
                            }
                            lifecycleOwner.lifecycle.addObserver(observer)
                            onDispose {
                                lifecycleOwner.lifecycle.removeObserver(observer)
                                glView.onPause()
                            }
                        }

                        Box(modifier = Modifier.fillMaxSize()) {
                            AndroidView(
                                factory = { glView },
                                modifier = Modifier.fillMaxSize()
                            )

                            GameHudOverlay(
                                hud = hud,
                                settings = settings,
                                minimapRects = state.collision.minimapRects,
                                onMoveInput = { x, y ->
                                    viewModel.input.moveX = x
                                    viewModel.input.moveY = y
                                },
                                onLookDelta = viewModel.input::addLookDelta,
                                onJump = viewModel.input::queueJump,
                                onSprintChange = { viewModel.input.sprintHeld = it },
                                onToggleCrouch = viewModel.input::queueCrouchToggle,
                                onToggleCamera = viewModel::toggleCameraMode,
                                onCycleAtmosphere = viewModel::cycleAtmosphere,
                                onTogglePause = viewModel::togglePause,
                                onEnterExitVehicle = viewModel::enterOrExitVehicle,
                                onThrottleChange = { viewModel.input.driveThrottle = it },
                                onBrakeChange = { viewModel.input.driveBrake = it },
                                onSteerLeftChange = { viewModel.input.driveSteerLeft = it },
                                onSteerRightChange = { viewModel.input.driveSteerRight = it },
                                onHorn = viewModel::honkHorn
                            )

                            if (hud.allCollected && !settings.victoryDismissed && !settings.isPaused) {
                                VictoryOverlay(
                                    onKeepExploring = viewModel::dismissVictory,
                                    onPlayAgain = viewModel::resetOrbs
                                )
                            }

                            if (settings.isPaused) {
                                PauseMenuOverlay(
                                    hud = hud,
                                    settings = settings,
                                    onResume = { viewModel.setPaused(false) },
                                    onRespawn = viewModel::respawnAtPark,
                                    onResetOrbs = viewModel::resetOrbs,
                                    onSetAtmosphere = viewModel::setAtmosphere,
                                    onAutoCycleChange = viewModel::setAutoCycle,
                                    onAudioChange = viewModel::setAudioEnabled,
                                    onSensitivityChange = viewModel::setLookSensitivity
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
