package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.GameInputState
import com.example.engine.GlbCityScene
import com.example.engine.GlbLoader
import com.example.engine.HudSnapshot
import com.example.engine.SimpleAudioManager
import com.example.engine.WorldCollision
import com.example.engine.WorldData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ExplorerLoadState {
    data object Loading : ExplorerLoadState
    data class Ready(
        val cityScene: GlbCityScene,
        val collision: WorldCollision
    ) : ExplorerLoadState
    data class Error(val message: String) : ExplorerLoadState
}

data class SettingsState(
    val isPaused: Boolean = false,
    val lookSensitivity: Float = WorldData.DEFAULT_TOUCH_SENSITIVITY,
    val autoCycle: Boolean = false,
    val audioEnabled: Boolean = true,
    val victoryDismissed: Boolean = false
)

class ExplorerViewModel(application: Application) : AndroidViewModel(application) {
    val input = GameInputState()
    val audioManager = SimpleAudioManager()

    private val _loadState = MutableStateFlow<ExplorerLoadState>(ExplorerLoadState.Loading)
    val loadState: StateFlow<ExplorerLoadState> = _loadState.asStateFlow()

    private val _hud = MutableStateFlow(HudSnapshot())
    val hud: StateFlow<HudSnapshot> = _hud.asStateFlow()

    private val _settings = MutableStateFlow(SettingsState())
    val settings: StateFlow<SettingsState> = _settings.asStateFlow()

    private var loadedScene: GlbCityScene? = null
    private var loadJob: kotlinx.coroutines.Job? = null

    init {
        loadCityWorld()
    }

    fun loadCityWorld() {
        loadJob?.cancel()
        _loadState.value = ExplorerLoadState.Loading
        loadJob = viewModelScope.launch {
            try {
                val scene = withContext(Dispatchers.IO) {
                    GlbLoader.loadFromAssets(getApplication(), "big_city_unity_map.glb")
                }
                val collision = withContext(Dispatchers.Default) {
                    WorldCollision(scene)
                }
                val previous = loadedScene
                loadedScene = scene
                _loadState.value = ExplorerLoadState.Ready(scene, collision)
                if (previous != null && previous !== scene) {
                    previous.markDisposedAndRecycle()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                _loadState.value = ExplorerLoadState.Error(t.message ?: "Unable to read city map")
            }
        }
    }

    fun onHudSnapshot(snapshot: HudSnapshot) {
        _hud.value = snapshot
    }

    fun togglePause() {
        val next = !_settings.value.isPaused
        input.isPaused = next
        if (next) input.clearDriveTouchInputs()
        _settings.update { it.copy(isPaused = next) }
    }

    fun setPaused(paused: Boolean) {
        input.isPaused = paused
        if (paused) input.clearDriveTouchInputs()
        _settings.update { it.copy(isPaused = paused) }
    }

    fun toggleCameraMode() {
        input.isThirdPerson = !input.isThirdPerson
    }

    fun enterOrExitVehicle() {
        input.queueEnterExit()
    }

    fun honkHorn() {
        input.queueHorn()
    }

    fun cycleAtmosphere() {
        input.queueCycleAtmosphere()
    }

    fun setAtmosphere(index: Int) {
        input.queueSetAtmosphere(index)
    }

    fun setAutoCycle(enabled: Boolean) {
        input.autoCycle = enabled
        _settings.update { it.copy(autoCycle = enabled) }
    }

    fun setAudioEnabled(enabled: Boolean) {
        audioManager.enabled = enabled
        _settings.update { it.copy(audioEnabled = enabled) }
    }

    fun setLookSensitivity(value: Float) {
        val clamped = value.coerceIn(WorldData.MIN_TOUCH_SENSITIVITY, WorldData.MAX_TOUCH_SENSITIVITY)
        input.touchSensitivity = clamped
        _settings.update { it.copy(lookSensitivity = clamped) }
    }

    fun respawnAtPark() {
        input.queueRespawn()
        setPaused(false)
    }

    fun resetOrbs() {
        input.queueResetOrbs()
        _settings.update { it.copy(victoryDismissed = false, isPaused = false) }
        input.isPaused = false
    }

    fun dismissVictory() {
        _settings.update { it.copy(victoryDismissed = true) }
    }

    override fun onCleared() {
        super.onCleared()
        loadJob?.cancel()
        loadJob = null
        audioManager.release()
        loadedScene?.markDisposedAndRecycle()
        loadedScene = null
    }
}
