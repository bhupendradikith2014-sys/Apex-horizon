package com.example.engine

import com.example.data.CarSpec
import com.example.data.ControlInput
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Responsive arcade-sim car physics tuned for exhilarating touch racing on city boulevards
 * and sweeping mountain switchbacks.
 */
class CarPhysics(private val worldMap: WorldMap) {
    var x = 0f
    var y = 0f
    var z = 0f
    var vx = 0f
    var vz = 0f
    var heading = 0f        // radians, 0 = +Z
    var pitch = 0f          // chassis slope + dynamic accel/brake squat
    var roll = 0f           // body roll into corners
    var steerVisual = 0f    // front wheel steer angle
    var wheelSpin = 0f      // cumulative tire rotation

    var speedMs = 0f
    var speedKmh = 0f
    var lateralSlip = 0f
    var isBraking = false
    var isDrifting = false
    var isNitroActive = false
    var nitro = 1.0f
    var gear = 1
    var rpm = 0.16f
    var distanceMeters = 0f

    var activeDriftScore = 0f
    var totalScore = 0
    var driftCooldown = 0f
    var nearMissFlash = 0
    var nearMissTimer = 0f
    var collisionFlash = 0f
    var screenShake = 0f
    var lastZone = "CITY CENTER"
    var roadIndexHint = 0
    var currentGround: GroundInfo? = null
    var sparkEvent = false
    var sparkX = 0f; var sparkY = 0f; var sparkZ = 0f
    var sparkNx = 0f; var sparkNz = 1f
    var sparkStrength = 0f

    private var smoothSteer = 0f
    private var prevGear = 1

    init {
        resetOnRoad()
    }

    fun resetOnRoad() {
        val rs = worldMap.startSample()
        x = rs.x
        y = rs.y
        z = rs.z
        heading = atan2(rs.tx, rs.tz)
        vx = 0f; vz = 0f
        speedMs = 0f; speedKmh = 0f
        lateralSlip = 0f
        pitch = 0f; roll = 0f
        steerVisual = 0f
        smoothSteer = 0f
        isDrifting = false
        isNitroActive = false
        nitro = 1.0f
        gear = 1; prevGear = 1; rpm = 0.16f
        roadIndexHint = 16
        lastZone = rs.zone
        currentGround = worldMap.getGroundInfo(x, z, roadIndexHint)
    }

    fun resetToNearestRoad() {
        val g = currentGround ?: worldMap.getGroundInfo(x, z, roadIndexHint)
        val rs = worldMap.roadSamples[g.sampleIndex]
        x = rs.x
        y = rs.y
        z = rs.z
        heading = atan2(rs.tx, rs.tz)
        vx = 0f; vz = 0f
        speedMs = 0f; speedKmh = 0f
        pitch = 0f; roll = 0f
        lateralSlip = 0f
    }

    fun update(dt: Float, spec: CarSpec, input: ControlInput, particles: ParticleSystem, particleCap: Int) {
        sparkEvent = false
        val rawSteer = Math3D.clamp((input.steerRight - input.steerLeft) + input.tiltSteer, -1f, 1f)
        // Speed-sensitive smooth steering response
        smoothSteer = Math3D.lerp(smoothSteer, rawSteer, (dt * 9.5f).coerceAtMost(1f))
        steerVisual = Math3D.lerp(steerVisual, -smoothSteer * 0.42f, (dt * 12f).coerceAtMost(1f))

        val fwdX = sin(heading)
        val fwdZ = cos(heading)
        val rightX = -cos(heading)
        val rightZ = sin(heading)

        var fwdVel = vx * fwdX + vz * fwdZ
        var latVel = vx * rightX + vz * rightZ

        val g = currentGround ?: worldMap.getGroundInfo(x, z, roadIndexHint)
        val offroadDrag = if (g.isOffroad) 0.96f else 1.0f
        val gripMult = if (g.isOffroad) 0.62f else if (g.isOnCurb) 0.85f else 1.0f

        // Nitro activation
        val wantsNitro = input.nitro && nitro > 0.04f && input.brake < 0.3f
        isNitroActive = wantsNitro
        if (isNitroActive) {
            nitro = (nitro - dt * 0.24f).coerceAtLeast(0f)
            screenShake = max(screenShake, 0.22f)
        } else {
            // Steady passive trickle + faster refill at high speed!
            val speedBonus = Math3D.clamp(abs(fwdVel) / 60f, 0f, 1f) * 0.055f
            nitro = (nitro + dt * (0.045f + speedBonus)).coerceAtMost(1f)
        }

        val maxSpeedMs = (spec.topSpeedKmh / 3.6f) * (if (isNitroActive) 1.24f else 1.0f) * offroadDrag

        // Acceleration & braking
        var accelInput = input.throttle
        val brakeInput = input.brake
        isBraking = brakeInput > 0.1f && fwdVel > 1.2f

        val longAccel = when {
            isNitroActive -> spec.accelForce * spec.nitroPower
            accelInput > 0.01f -> {
                // Realistic tapered torque curve toward top speed
                val ratio = (abs(fwdVel) / maxSpeedMs).coerceIn(0f, 1f)
                spec.accelForce * accelInput * (1.12f - ratio * 0.72f)
            }
            brakeInput > 0.01f -> {
                if (fwdVel > 1.5f) -36f * brakeInput else -12f * brakeInput
            }
            else -> 0f
        }

        fwdVel += longAccel * dt

        // Aerodynamic drag & rolling resistance
        val dragFactor = if (g.isOffroad) 0.85f else 0.16f
        if (accelInput < 0.02f && !isNitroActive && brakeInput < 0.02f) {
            fwdVel *= (1f - (0.62f + dragFactor) * dt).coerceAtLeast(0.85f)
        }
        if (input.handbrake) {
            fwdVel *= (1f - 0.88f * dt).coerceAtLeast(0.85f)
        }
        fwdVel = Math3D.clamp(fwdVel, -18f, maxSpeedMs)

        // Steering angular velocity
        val speedTurnFactor = Math3D.smoothstep(0.6f, 9.5f, abs(fwdVel)) *
            (1.18f - Math3D.clamp(abs(fwdVel) / 88f, 0f, 0.45f))
        val dirSign = if (fwdVel >= -0.2f) 1f else -1f
        val driftBoostYaw = if (input.handbrake) 1.48f else 1.0f
        heading += -smoothSteer * spec.handlingGrip * 1.62f * speedTurnFactor * driftBoostYaw * dirSign * dt

        // Re-project velocity onto new car basis with realistic lateral tire grip / drift slip!
        val nFwdX = sin(heading)
        val nFwdZ = cos(heading)
        val nRightX = -cos(heading)
        val nRightZ = sin(heading)

        val latGrip = if (input.handbrake) 2.2f else (6.8f * spec.handlingGrip * gripMult)
        latVel = Math3D.lerp(latVel, 0f, (latGrip * dt).coerceAtMost(1f))
        if (input.handbrake && abs(smoothSteer) > 0.1f && abs(fwdVel) > 10f) {
            // Kick the tail out cleanly for Hollywood drifts around mountain hairpins!
            latVel -= smoothSteer * 7.5f * dt
        }

        vx = nFwdX * fwdVel + nRightX * latVel
        vz = nFwdZ * fwdVel + nRightZ * latVel

        // Integrate world position
        val prevX = x; val prevZ = z
        x += vx * dt
        z += vz * dt

        val newGround = worldMap.getGroundInfo(x, z, roadIndexHint)
        roadIndexHint = newGround.sampleIndex
        lastZone = newGround.zone

        // Smooth wall / guardrail collision slide with sparks & haptic shake
        if (newGround.wallHitStrength > 0.01f) {
            x += newGround.wallPushX
            z += newGround.wallPushZ
            val pushLen = sqrt(newGround.wallPushX * newGround.wallPushX + newGround.wallPushZ * newGround.wallPushZ).coerceAtLeast(1e-4f)
            val nx = newGround.wallPushX / pushLen
            val nz = newGround.wallPushZ / pushLen
            val vDot = vx * nx + vz * nz
            if (vDot < 0f) {
                // Slide cleanly along guardrail while scrubbing modest speed
                vx -= nx * vDot * 1.25f
                vz -= nz * vDot * 1.25f
                vx *= 0.88f; vz *= 0.88f
                val impact = abs(vDot)
                if (impact > 4.0f) {
                    collisionFlash = (impact / 28f).coerceIn(0.25f, 1.0f)
                    screenShake = max(screenShake, (impact / 22f).coerceIn(0.25f, 0.85f))
                    sparkEvent = true
                    sparkX = x - nx * 0.9f
                    sparkY = newGround.height + 0.35f
                    sparkZ = z - nz * 0.9f
                    sparkNx = nx; sparkNz = nz
                    sparkStrength = impact
                    particles.emitSparks(sparkX, sparkY, sparkZ, nx, nz, 10, particleCap)
                }
            }
        }

        currentGround = newGround
        // Smooth chassis height follow
        y = Math3D.lerp(y, newGround.height, (dt * 18f).coerceAtMost(1f))

        val stepDx = x - prevX
        val stepDz = z - prevZ
        distanceMeters += sqrt(stepDx * stepDx + stepDz * stepDz)

        speedMs = sqrt(vx * vx + vz * vz)
        speedKmh = speedMs * 3.6f
        lateralSlip = abs(latVel)
        wheelSpin += fwdVel * dt * 2.8f

        // Compute realistic pitch (road slope + dynamic squat/dive) & lateral body roll
        val slopeDot = newGround.normalX * nFwdX + newGround.normalZ * nFwdZ
        val roadPitch = atan2(slopeDot, newGround.normalY.coerceAtLeast(0.1f))
        val targetPitch = roadPitch - Math3D.clamp(longAccel * 0.0020f, -0.055f, 0.055f)
        val targetRoll = Math3D.clamp(smoothSteer * (speedKmh / 180f) * 0.058f + (latVel * 0.003f), -0.08f, 0.08f)
        pitch = Math3D.lerp(pitch, targetPitch, (dt * 10f).coerceAtMost(1f))
        roll = Math3D.lerp(roll, targetRoll, (dt * 10f).coerceAtMost(1f))

        // 6-speed Automatic Gearbox & RPM simulation
        val gearRatios = floatArrayOf(0f, 54f, 104f, 158f, 214f, 270f, 390f)
        var newGear = 1
        for (gi in 1..6) {
            if (speedKmh >= gearRatios[gi - 1] * 0.90f) newGear = gi
        }
        gear = newGear
        val lowK = gearRatios[gear - 1]
        val highK = gearRatios[gear]
        val rawRpm = ((speedKmh - lowK * 0.72f) / (highK - lowK * 0.72f).coerceAtLeast(25f)).coerceIn(0.14f, 0.98f)
        rpm = Math3D.lerp(rpm, if (isNitroActive) max(rawRpm, 0.88f) else rawRpm, (dt * 12f).coerceAtMost(1f))
        if (gear > prevGear && accelInput > 0.3f) {
            // Brief exhaust pop on upshift!
            particles.emitNitroFlame(x - nFwdX * 2.25f, y + 0.30f, z - nFwdZ * 2.25f, -nFwdX, -nFwdZ, speedMs, particleCap)
        }
        prevGear = gear

        // Drift detection, tire smoke & drift score rewards!
        isDrifting = (lateralSlip > 3.6f || (input.handbrake && speedMs > 9f)) && speedKmh > 28f
        if (isDrifting) {
            activeDriftScore += lateralSlip * speedKmh * dt * 0.42f
            driftCooldown = 1.15f
            nitro = (nitro + dt * 0.09f).coerceAtMost(1f)

            // Emit lush tire smoke from rear left & right tires
            val rlX = x - nFwdX * 1.38f - nRightX * 0.90f
            val rlZ = z - nFwdZ * 1.38f - nRightZ * 0.90f
            val rrX = x - nFwdX * 1.38f + nRightX * 0.90f
            val rrZ = z - nFwdZ * 1.38f + nRightZ * 0.90f
            val smokeInt = (lateralSlip / 10f).coerceIn(0.35f, 1.0f)
            particles.emitSmoke(rlX, y + 0.05f, rlZ, -vx, 0f, -vz, smokeInt, particleCap)
            particles.emitSmoke(rrX, y + 0.05f, rrZ, -vx, 0f, -vz, smokeInt, particleCap)
        } else if (driftCooldown > 0f) {
            driftCooldown -= dt
            if (driftCooldown <= 0f && activeDriftScore > 25f) {
                totalScore += activeDriftScore.toInt()
                activeDriftScore = 0f
            }
        }

        // Extra braking smoke
        if (isBraking && speedKmh > 55f) {
            val rlX = x - nFwdX * 1.38f - nRightX * 0.88f
            val rlZ = z - nFwdZ * 1.38f - nRightZ * 0.88f
            val rrX = x - nFwdX * 1.38f + nRightX * 0.88f
            val rrZ = z - nFwdZ * 1.38f + nRightZ * 0.88f
            particles.emitSmoke(rlX, y + 0.05f, rlZ, 0f, 0f, 0f, 0.5f, particleCap)
            particles.emitSmoke(rrX, y + 0.05f, rrZ, 0f, 0f, 0f, 0.5f, particleCap)
        }

        // Off-road mountain dirt dust plumes
        if ((newGround.isOffroad || newGround.isOnCurb) && speedKmh > 20f) {
            val side = if ((distanceMeters * 2f).toInt() % 2 == 0) -0.9f else 0.9f
            particles.emitDust(
                x - nFwdX * 1.45f + nRightX * side,
                y + 0.08f,
                z - nFwdZ * 1.45f + nRightZ * side,
                -vx, -vz, particleCap
            )
        }

        // Twin exhaust nitro jet flames
        if (isNitroActive) {
            for (side in floatArrayOf(-0.34f, 0.34f)) {
                particles.emitNitroFlame(
                    x - nFwdX * 2.28f + nRightX * side,
                    y + 0.30f,
                    z - nFwdZ * 2.28f + nRightZ * side,
                    -nFwdX, -nFwdZ, speedMs, particleCap
                )
            }
        }

        // Decay screen flashes & timers
        collisionFlash = (collisionFlash - dt * 2.8f).coerceAtLeast(0f)
        screenShake = (screenShake - dt * 2.6f).coerceAtLeast(0f)
        if (nearMissTimer > 0f) {
            nearMissTimer -= dt
            if (nearMissTimer <= 0f) nearMissFlash = 0
        }
    }

    fun applyTrafficHit(pushX: Float, pushZ: Float, impactSpeed: Float, particles: ParticleSystem, cap: Int) {
        val len = sqrt(pushX * pushX + pushZ * pushZ).coerceAtLeast(1e-4f)
        val nx = pushX / len
        val nz = pushZ / len
        x += nx * 1.1f
        z += nz * 1.1f
        vx = vx * 0.62f + nx * impactSpeed * 0.5f
        vz = vz * 0.62f + nz * impactSpeed * 0.5f
        collisionFlash = 0.85f
        screenShake = max(screenShake, 0.72f)
        sparkEvent = true
        sparkX = x - nx * 0.9f; sparkY = y + 0.55f; sparkZ = z - nz * 0.9f
        sparkNx = nx; sparkNz = nz; sparkStrength = impactSpeed
        particles.emitSparks(sparkX, sparkY, sparkZ, nx, nz, 14, cap)
    }

    fun registerNearMiss(bonusPoints: Int) {
        nearMissFlash = bonusPoints
        nearMissTimer = 1.6f
        totalScore += bonusPoints
        nitro = (nitro + 0.18f).coerceAtMost(1f)
    }
}
