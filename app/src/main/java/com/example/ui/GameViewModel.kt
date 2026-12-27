package com.example.ui

import android.app.Application
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Display
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import com.example.data.CameraMode
import com.example.data.CarCatalog
import com.example.data.CarSpec
import com.example.data.ControlInput
import com.example.data.GameSettings
import com.example.data.GraphicsQuality
import com.example.data.HudSnapshot
import com.example.data.ScreenMode
import com.example.data.SettingsStore
import com.example.data.SteeringMode
import com.example.data.TimeOfDay
import com.example.engine.AudioEngine
import com.example.engine.GameRenderer
import com.example.engine.WorldMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class GameViewModel(application: Application) : AndroidViewModel(application), SensorEventListener {
    private val store = SettingsStore(application)
    val worldMap = WorldMap()
    val controlInput = ControlInput()
    val audioEngine = AudioEngine()

    private val _settings = MutableStateFlow(store.load())
    val settings: StateFlow<GameSettings> = _settings.asStateFlow()

    private val _screenMode = MutableStateFlow(ScreenMode.MENU)
    val screenMode: StateFlow<ScreenMode> = _screenMode.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    private val _hud = MutableStateFlow(HudSnapshot())
    val hud: StateFlow<HudSnapshot> = _hud.asStateFlow()

    val renderer = GameRenderer(
        worldMap = worldMap,
        controlInput = controlInput,
        audioEngine = audioEngine,
        onHudUpdate = { snap -> _hud.value = snap },
        onCollisionHaptic = { strength -> triggerHaptic(strength) }
    ).apply {
        settings = _settings.value
        audioEngine.enabled = _settings.value.soundEnabled
    }

    private val sensorManager = application.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val displayManager = application.getSystemService(DisplayManager::class.java)
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (application.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        application.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    val selectedCar: CarSpec
        get() = CarCatalog.byId(_settings.value.selectedCarId)

    fun startRace() {
        controlInput.reset()
        _showSettings.value = false
        _screenMode.value = ScreenMode.PLAYING
        renderer.screenMode = ScreenMode.PLAYING
        updateTiltRegistration()
    }

    fun openGarage() {
        controlInput.reset()
        _showSettings.value = false
        _screenMode.value = ScreenMode.GARAGE
        renderer.screenMode = ScreenMode.GARAGE
        renderer.garageOrbitYaw = 0.72f
        updateTiltRegistration()
    }

    fun openMenu() {
        controlInput.reset()
        _showSettings.value = false
        _screenMode.value = ScreenMode.MENU
        renderer.screenMode = ScreenMode.MENU
        updateTiltRegistration()
    }

    fun togglePause() {
        if (_screenMode.value == ScreenMode.PLAYING) {
            controlInput.reset()
            _screenMode.value = ScreenMode.PAUSED
            renderer.screenMode = ScreenMode.PAUSED
            updateTiltRegistration()
        } else if (_screenMode.value == ScreenMode.PAUSED) {
            _showSettings.value = false
            _screenMode.value = ScreenMode.PLAYING
            renderer.screenMode = ScreenMode.PLAYING
            updateTiltRegistration()
        }
    }

    fun setSettingsVisible(visible: Boolean) {
        _showSettings.value = visible
    }

    fun selectCar(carId: String) {
        updateSettings(_settings.value.copy(selectedCarId = carId))
    }

    fun setQuality(quality: GraphicsQuality) {
        updateSettings(_settings.value.copy(quality = quality))
    }

    fun setTimeOfDay(tod: TimeOfDay) {
        updateSettings(_settings.value.copy(timeOfDay = tod))
    }

    fun cycleTimeOfDay() {
        val next = when (_settings.value.timeOfDay) {
            TimeOfDay.DAY -> TimeOfDay.SUNSET
            TimeOfDay.SUNSET -> TimeOfDay.NIGHT
            TimeOfDay.NIGHT -> TimeOfDay.DAY
        }
        setTimeOfDay(next)
    }

    fun setSteeringMode(mode: SteeringMode) {
        updateSettings(_settings.value.copy(steeringMode = mode))
        updateTiltRegistration()
    }

    fun toggleFpsLock() {
        updateSettings(_settings.value.copy(targetFps30 = !_settings.value.targetFps30))
    }

    fun toggleSound() {
        val next = !_settings.value.soundEnabled
        audioEngine.enabled = next
        updateSettings(_settings.value.copy(soundEnabled = next))
    }

    fun cycleCameraMode() {
        val next = when (renderer.cameraMode) {
            CameraMode.CHASE_NEAR -> CameraMode.CHASE_FAR
            CameraMode.CHASE_FAR -> CameraMode.HOOD
            CameraMode.HOOD -> CameraMode.CHASE_NEAR
        }
        renderer.cameraMode = next
    }

    fun resetCarOnRoad() {
        renderer.resetRequested = true
        if (_screenMode.value == ScreenMode.PAUSED) {
            togglePause()
        }
    }

    fun orbitGarage(deltaX: Float, deltaY: Float) {
        renderer.garageOrbitYaw -= deltaX * 0.0085f
        renderer.garageOrbitPitch = (renderer.garageOrbitPitch + deltaY * 0.004f).coerceIn(0.06f, 0.55f)
    }

    private fun updateSettings(updated: GameSettings) {
        _settings.value = updated
        renderer.settings = updated
        store.save(updated)
    }

    fun onResume() {
        audioEngine.start()
        updateTiltRegistration()
    }

    fun onPause() {
        controlInput.reset()
        sensorManager?.unregisterListener(this)
        audioEngine.stop()
    }

    private fun updateTiltRegistration() {
        sensorManager?.unregisterListener(this)
        if (_screenMode.value == ScreenMode.PLAYING &&
            _settings.value.steeringMode == SteeringMode.TILT &&
            accelSensor != null
        ) {
            sensorManager?.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_GAME)
        } else {
            controlInput.tiltSteer = 0f
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || _settings.value.steeringMode != SteeringMode.TILT) return
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val raw = when (rotation) {
            Surface.ROTATION_90 -> event.values[1]
            Surface.ROTATION_270 -> -event.values[1]
            Surface.ROTATION_180 -> event.values[0]
            else -> -event.values[0]
        }
        val deadzone = if (kotlin.math.abs(raw) < 0.45f) 0f else raw
        controlInput.tiltSteer = (deadzone / 4.2f).coerceIn(-1f, 1f)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun triggerHaptic(strength: Float) {
        val v = vibrator ?: return
        val dur = (strength * 2.5f).toLong().coerceIn(22L, 85L)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(dur, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(dur)
            }
        } catch (_: Throwable) {}
    }

    override fun onCleared() {
        super.onCleared()
        audioEngine.stop()
        sensorManager?.unregisterListener(this)
    }
}
