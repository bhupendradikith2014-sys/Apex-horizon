package com.example.engine

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class TrafficCar(
    var splinePos: Float,       // index along roadSamples (continuous float)
    var laneOffset: Float,      // lateral offset from centerline (+right / -left)
    var speedSamples: Float,    // samples/sec (positive forward, negative oncoming)
    val isSuv: Boolean,
    val colorR: Float,
    val colorG: Float,
    val colorB: Float,
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var yaw: Float = 0f,
    var pitch: Float = 0f,
    var wheelSpin: Float = 0f,
    var nearMissCooldown: Float = 0f
)

/**
 * Simulates lively bi-directional AI traffic cars along the open-world city & mountain loop
 * with collision impulse & high-speed near-miss nitro bonuses!
 */
class TrafficSystem(private val worldMap: WorldMap, count: Int = 14) {
    val cars = ArrayList<TrafficCar>(count)

    private val palette = arrayOf(
        floatArrayOf(0.84f, 0.86f, 0.89f), // Pearl White
        floatArrayOf(0.16f, 0.18f, 0.22f), // Graphite Black
        floatArrayOf(0.10f, 0.30f, 0.56f), // Deep Navy
        floatArrayOf(0.68f, 0.14f, 0.16f), // Burgundy
        floatArrayOf(0.55f, 0.58f, 0.62f), // Silver Metallic
        floatArrayOf(0.14f, 0.42f, 0.34f), // British Racing Green
        floatArrayOf(0.82f, 0.54f, 0.14f)  // Copper Gold
    )

    init {
        val n = worldMap.roadSamples.size
        for (i in 0 until count) {
            val sPos = ((i.toFloat() / count) * n + 26f) % n
            val oncoming = i % 2 == 1
            val lane = if (oncoming) -4.2f else 4.2f
            val baseSpeed = (if (oncoming) -1f else 1f) * (2.4f + (i % 4) * 0.55f)
            val col = palette[i % palette.size]
            val car = TrafficCar(
                splinePos = sPos,
                laneOffset = lane,
                speedSamples = baseSpeed,
                isSuv = i % 3 == 0,
                colorR = col[0],
                colorG = col[1],
                colorB = col[2]
            )
            placeOnSpline(car)
            cars.add(car)
        }
    }

    private fun placeOnSpline(car: TrafficCar) {
        val samples = worldMap.roadSamples
        val n = samples.size
        var idx = car.splinePos.toInt() % n
        if (idx < 0) idx += n
        val frac = car.splinePos - kotlin.math.floor(car.splinePos)
        val a = samples[idx]
        val b = samples[(idx + 1) % n]

        val cx = Math3D.lerp(a.x, b.x, frac)
        val cy = Math3D.lerp(a.y, b.y, frac)
        val cz = Math3D.lerp(a.z, b.z, frac)
        val rx = Math3D.lerp(a.rx, b.rx, frac)
        val ry = Math3D.lerp(a.ry, b.ry, frac)
        val rz = Math3D.lerp(a.rz, b.rz, frac)
        val tx = Math3D.lerp(a.tx, b.tx, frac)
        val ty = Math3D.lerp(a.ty, b.ty, frac)
        val tz = Math3D.lerp(a.tz, b.tz, frac)

        val lat = car.laneOffset.coerceIn(-a.halfWidth + 2.2f, a.halfWidth - 2.2f)
        car.x = cx + rx * lat
        car.y = cy + ry * lat
        car.z = cz + rz * lat

        val dir = if (car.speedSamples >= 0f) 1f else -1f
        car.yaw = atan2(tx * dir, tz * dir)
        car.pitch = -atan2(ty * dir, sqrt(tx * tx + tz * tz).coerceAtLeast(0.01f))
    }

    fun update(dt: Float, player: CarPhysics, particles: ParticleSystem, particleCap: Int, isPlaying: Boolean) {
        val n = worldMap.roadSamples.size
        for (car in cars) {
            car.splinePos += car.speedSamples * dt
            while (car.splinePos >= n) car.splinePos -= n
            while (car.splinePos < 0f) car.splinePos += n
            car.wheelSpin += abs(car.speedSamples) * dt * 16f
            if (car.nearMissCooldown > 0f) car.nearMissCooldown -= dt
            placeOnSpline(car)

            if (!isPlaying) continue

            // Check player collision / near-miss
            val dx = player.x - car.x
            val dz = player.z - car.z
            val dy = abs(player.y - car.y)
            if (dy > 3.2f) continue

            val dist2 = dx * dx + dz * dz
            if (dist2 < 3.4f * 3.4f) {
                val dist = sqrt(dist2).coerceAtLeast(0.05f)
                val impact = player.speedMs.coerceAtLeast(8f)
                // Only hit once if close in car bounding radius
                if (dist < 2.85f) {
                    player.applyTrafficHit(dx, dz, impact, particles, particleCap)
                }
            } else if (dist2 < 5.6f * 5.6f && player.speedKmh > 95f && car.nearMissCooldown <= 0f) {
                car.nearMissCooldown = 3.0f
                val bonus = if (player.isNitroActive) 250 else 150
                player.registerNearMiss(bonus)
            }
        }
    }
}
