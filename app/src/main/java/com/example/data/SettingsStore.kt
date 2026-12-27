package com.example.data

import android.content.Context

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("apex_horizon_prefs", Context.MODE_PRIVATE)

    fun load(): GameSettings {
        val qualityName = prefs.getString("quality", GraphicsQuality.MEDIUM.name) ?: GraphicsQuality.MEDIUM.name
        val timeName = prefs.getString("time_of_day", TimeOfDay.SUNSET.name) ?: TimeOfDay.SUNSET.name
        val steerName = prefs.getString("steering_mode", SteeringMode.TOUCH.name) ?: SteeringMode.TOUCH.name
        return GameSettings(
            quality = runCatching { GraphicsQuality.valueOf(qualityName) }.getOrDefault(GraphicsQuality.MEDIUM),
            timeOfDay = runCatching { TimeOfDay.valueOf(timeName) }.getOrDefault(TimeOfDay.SUNSET),
            steeringMode = runCatching { SteeringMode.valueOf(steerName) }.getOrDefault(SteeringMode.TOUCH),
            targetFps30 = prefs.getBoolean("target_fps_30", true),
            soundEnabled = prefs.getBoolean("sound_enabled", true),
            selectedCarId = prefs.getString("selected_car", CarCatalog.cars.first().id) ?: CarCatalog.cars.first().id
        )
    }

    fun save(settings: GameSettings) {
        prefs.edit()
            .putString("quality", settings.quality.name)
            .putString("time_of_day", settings.timeOfDay.name)
            .putString("steering_mode", settings.steeringMode.name)
            .putBoolean("target_fps_30", settings.targetFps30)
            .putBoolean("sound_enabled", settings.soundEnabled)
            .putString("selected_car", settings.selectedCarId)
            .apply()
    }
}
