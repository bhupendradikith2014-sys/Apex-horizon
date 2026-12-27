package com.example.data

enum class GraphicsQuality(
    val displayName: String,
    val shadowMapSize: Int,
    val shadowTaps: Int,
    val reflectionScale: Float,
    val renderScale: Float,
    val maxParticles: Int,
    val enablePlanarReflection: Boolean,
    val enableVolumetricFog: Boolean,
    val enableColorGrading: Boolean,
    val enableHeadlightCones: Boolean,
    val enableBakedFallback: Boolean
) {
    LOW(
        displayName = "LOW",
        shadowMapSize = 0,
        shadowTaps = 0,
        reflectionScale = 0f,
        renderScale = 0.78f,
        maxParticles = 96,
        enablePlanarReflection = false,
        enableVolumetricFog = false,
        enableColorGrading = false,
        enableHeadlightCones = false,
        enableBakedFallback = true
    ),
    MEDIUM(
        displayName = "MEDIUM",
        shadowMapSize = 512,
        shadowTaps = 5,
        reflectionScale = 0.35f,
        renderScale = 0.92f,
        maxParticles = 220,
        enablePlanarReflection = true,
        enableVolumetricFog = true,
        enableColorGrading = true,
        enableHeadlightCones = true,
        enableBakedFallback = false
    ),
    HIGH(
        displayName = "HIGH",
        shadowMapSize = 1024,
        shadowTaps = 9,
        reflectionScale = 0.5f,
        renderScale = 1.0f,
        maxParticles = 400,
        enablePlanarReflection = true,
        enableVolumetricFog = true,
        enableColorGrading = true,
        enableHeadlightCones = true,
        enableBakedFallback = false
    )
}

enum class TimeOfDay(val displayName: String) {
    DAY("DAY"),
    SUNSET("SUNSET"),
    NIGHT("NIGHT")
}

enum class SteeringMode(val displayName: String) {
    TOUCH("TOUCH"),
    TILT("TILT")
}

enum class CameraMode(val displayName: String) {
    CHASE_NEAR("CHASE"),
    CHASE_FAR("WIDE"),
    HOOD("HOOD")
}

enum class ScreenMode {
    MENU,
    GARAGE,
    PLAYING,
    PAUSED
}

data class CarSpec(
    val id: String,
    val name: String,
    val classTag: String,
    val bodyColor: FloatArray,      // RGB 0..1
    val accentColor: FloatArray,    // Caliper/accent RGB 0..1
    val rimColor: FloatArray,       // Alloy rim RGB 0..1
    val metallic: Float,
    val roughness: Float,
    val clearcoat: Float,
    val wingStyle: Int,             // 0 = GT Swan-neck, 1 = Ducktail, 2 = High Twin-Blade, 3 = Low Street
    val widthScale: Float,
    val noseSharpness: Float,
    val topSpeedKmh: Float,
    val accelForce: Float,
    val handlingGrip: Float,
    val nitroPower: Float,
    val statSpeed: Float,           // 0..1 for UI bars
    val statHandling: Float,
    val statAccel: Float,
    val statNitro: Float
) {
    val bodyHex: Long
        get() {
            val r = (bodyColor[0].coerceIn(0f, 1f) * 255).toInt()
            val g = (bodyColor[1].coerceIn(0f, 1f) * 255).toInt()
            val b = (bodyColor[2].coerceIn(0f, 1f) * 255).toInt()
            return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
        }
}

object CarCatalog {
    val cars = listOf(
        CarSpec(
            id = "valkyrie_gt",
            name = "VALKYRIE GT",
            classTag = "SUPER GT",
            bodyColor = floatArrayOf(0.84f, 0.08f, 0.14f),
            accentColor = floatArrayOf(1.0f, 0.80f, 0.12f),
            rimColor = floatArrayOf(0.76f, 0.79f, 0.84f),
            metallic = 0.78f,
            roughness = 0.16f,
            clearcoat = 1.0f,
            wingStyle = 0,
            widthScale = 1.0f,
            noseSharpness = 1.0f,
            topSpeedKmh = 318f,
            accelForce = 31f,
            handlingGrip = 1.05f,
            nitroPower = 1.38f,
            statSpeed = 0.88f,
            statHandling = 0.90f,
            statAccel = 0.86f,
            statNitro = 0.84f
        ),
        CarSpec(
            id = "apex_stradale",
            name = "APEX STRADALE",
            classTag = "TRACK COUPE",
            bodyColor = floatArrayOf(0.06f, 0.36f, 0.92f),
            accentColor = floatArrayOf(0.10f, 0.92f, 1.0f),
            rimColor = floatArrayOf(0.86f, 0.89f, 0.94f),
            metallic = 0.82f,
            roughness = 0.14f,
            clearcoat = 1.0f,
            wingStyle = 1,
            widthScale = 0.98f,
            noseSharpness = 1.12f,
            topSpeedKmh = 304f,
            accelForce = 33f,
            handlingGrip = 1.18f,
            nitroPower = 1.34f,
            statSpeed = 0.82f,
            statHandling = 0.98f,
            statAccel = 0.93f,
            statNitro = 0.80f
        ),
        CarSpec(
            id = "obsidian_rs",
            name = "OBSIDIAN RS",
            classTag = "HYPERCAR",
            bodyColor = floatArrayOf(0.18f, 0.21f, 0.27f),
            accentColor = floatArrayOf(1.0f, 0.38f, 0.08f),
            rimColor = floatArrayOf(0.28f, 0.30f, 0.34f),
            metallic = 0.92f,
            roughness = 0.12f,
            clearcoat = 1.0f,
            wingStyle = 2,
            widthScale = 1.04f,
            noseSharpness = 1.18f,
            topSpeedKmh = 342f,
            accelForce = 34f,
            handlingGrip = 1.02f,
            nitroPower = 1.44f,
            statSpeed = 0.98f,
            statHandling = 0.86f,
            statAccel = 0.96f,
            statNitro = 0.90f
        ),
        CarSpec(
            id = "solaris_evo",
            name = "SOLARIS EVO",
            classTag = "DRIFT WIDEBODY",
            bodyColor = floatArrayOf(0.94f, 0.60f, 0.06f),
            accentColor = floatArrayOf(0.95f, 0.15f, 0.22f),
            rimColor = floatArrayOf(0.14f, 0.15f, 0.18f),
            metallic = 0.72f,
            roughness = 0.15f,
            clearcoat = 1.0f,
            wingStyle = 3,
            widthScale = 1.08f,
            noseSharpness = 0.90f,
            topSpeedKmh = 310f,
            accelForce = 32f,
            handlingGrip = 0.96f,
            nitroPower = 1.54f,
            statSpeed = 0.85f,
            statHandling = 0.84f,
            statAccel = 0.89f,
            statNitro = 0.98f
        )
    )

    fun byId(id: String): CarSpec = cars.find { it.id == id } ?: cars.first()
}

data class GameSettings(
    val quality: GraphicsQuality = GraphicsQuality.MEDIUM,
    val timeOfDay: TimeOfDay = TimeOfDay.SUNSET,
    val steeringMode: SteeringMode = SteeringMode.TOUCH,
    val targetFps30: Boolean = true,
    val soundEnabled: Boolean = true,
    val selectedCarId: String = CarCatalog.cars.first().id
)

data class TrafficDot(val x: Float, val z: Float)

data class HudSnapshot(
    val speedKmh: Int = 0,
    val rpmNormalized: Float = 0.15f,
    val gear: Int = 1,
    val nitro: Float = 1.0f,
    val isNitroActive: Boolean = false,
    val isDrifting: Boolean = false,
    val activeDriftScore: Int = 0,
    val totalScore: Int = 0,
    val nearMissBanner: Int = 0,
    val distanceKm: Float = 0f,
    val fps: Int = 30,
    val activeZone: String = "CITY CENTER",
    val cameraMode: CameraMode = CameraMode.CHASE_NEAR,
    val playerX: Float = 0f,
    val playerZ: Float = 0f,
    val playerHeadingRad: Float = 0f,
    val trafficDots: List<TrafficDot> = emptyList(),
    val collisionFlash: Float = 0f
)

class ControlInput {
    @Volatile var throttle: Float = 0f
    @Volatile var brake: Float = 0f
    @Volatile var steerLeft: Float = 0f
    @Volatile var steerRight: Float = 0f
    @Volatile var tiltSteer: Float = 0f
    @Volatile var handbrake: Boolean = false
    @Volatile var nitro: Boolean = false

    fun reset() {
        throttle = 0f
        brake = 0f
        steerLeft = 0f
        steerRight = 0f
        handbrake = false
        nitro = false
    }
}
