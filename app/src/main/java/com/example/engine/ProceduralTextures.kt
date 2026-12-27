package com.example.engine

import android.opengl.GLES20
import com.example.data.TimeOfDay
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates crisp procedural PBR textures and HDRI-like equirectangular environment maps
 * directly in native byte buffers for fast loading and compact APK size.
 */
class ProceduralTextures {
    var asphaltAlbedo = 0
    var asphaltRoughness = 0
    var buildingAlbedo = 0
    var buildingEmissive = 0
    var terrainAlbedo = 0
    var carbonAlbedo = 0
    var particleSprite = 0
    var whiteTex = 0

    var envDay = 0
    var envSunset = 0
    var envNight = 0

    fun createAll() {
        whiteTex = createSolidTexture(255, 255, 255)
        asphaltAlbedo = createAsphaltAlbedo(256)
        asphaltRoughness = createAsphaltRoughness(256)
        buildingAlbedo = createBuildingAlbedo(256)
        buildingEmissive = createBuildingEmissive(256)
        terrainAlbedo = createTerrainAlbedo(256)
        carbonAlbedo = createCarbonWeave(64)
        particleSprite = createSoftParticle(64)

        envDay = createEquirectEnv(256, 128, TimeOfDay.DAY)
        envSunset = createEquirectEnv(256, 128, TimeOfDay.SUNSET)
        envNight = createEquirectEnv(256, 128, TimeOfDay.NIGHT)
    }

    fun envFor(tod: TimeOfDay): Int = when (tod) {
        TimeOfDay.DAY -> envDay
        TimeOfDay.SUNSET -> envSunset
        TimeOfDay.NIGHT -> envNight
    }

    private fun uploadRgba(w: Int, h: Int, data: ByteArray, repeat: Boolean, linear: Boolean = true): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        val wrap = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        val minFilter = if (linear) GLES20.GL_LINEAR_MIPMAP_LINEAR else GLES20.GL_LINEAR
        val magFilter = if (linear) GLES20.GL_LINEAR else GLES20.GL_NEAREST
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, minFilter)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, magFilter)

        val buf = ByteBuffer.allocateDirect(data.size)
        buf.put(data).position(0)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        if (linear) {
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        }
        return id
    }

    private fun createSolidTexture(r: Int, g: Int, b: Int): Int {
        val px = byteArrayOf(r.toByte(), g.toByte(), b.toByte(), 255.toByte())
        return uploadRgba(1, 1, px, repeat = true, linear = false)
    }

    /**
     * Multi-lane realistic asphalt road texture:
     * U across road width (0..1), V along length (tiled every ~24m).
     */
    private fun createAsphaltAlbedo(size: Int): Int {
        val data = ByteArray(size * size * 4)
        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size
                val grain = Math3D.hash(x * 1973 + y * 9277 + 17)
                val patch = Math3D.fbm2D(u * 8f, v * 8f, 3)
                var base = 0.145f + (grain - 0.5f) * 0.055f + (patch - 0.5f) * 0.045f

                // Subtle darkened tire wear grooves in both lanes
                val track1 = abs(u - 0.27f)
                val track2 = abs(u - 0.73f)
                val track3 = abs(u - 0.40f)
                val track4 = abs(u - 0.60f)
                if (track1 < 0.045f || track2 < 0.045f || track3 < 0.04f || track4 < 0.04f) {
                    base -= 0.022f
                }

                // Slightly darker outer edge asphalt
                val edgeDist = min(u, 1f - u)
                if (edgeDist < 0.06f) base *= 0.86f

                var r = base * 0.96f
                var g = base * 0.98f
                var b = base * 1.04f

                // Crisp solid white edge lines
                if ((u > 0.055f && u < 0.075f) || (u > 0.925f && u < 0.945f)) {
                    r = 0.88f; g = 0.90f; b = 0.92f
                }

                // Double yellow center line
                if ((u > 0.480f && u < 0.493f) || (u > 0.507f && u < 0.520f)) {
                    r = 0.92f; g = 0.72f; b = 0.14f
                }

                // Dashed lane dividers inside each side
                val dashOn = (v * 4f) % 1f < 0.42f
                if (dashOn && ((u > 0.272f && u < 0.285f) || (u > 0.715f && u < 0.728f))) {
                    r = 0.82f; g = 0.84f; b = 0.86f
                }

                val idx = (y * size + x) * 4
                data[idx] = toByte(r)
                data[idx + 1] = toByte(g)
                data[idx + 2] = toByte(b)
                data[idx + 3] = 255.toByte()
            }
        }
        return uploadRgba(size, size, data, repeat = true)
    }

    /**
     * Packed texture:
     * R = roughness (0.08 wet puddle .. 0.88 rough dry asphalt)
     * G = puddle reflection mask (1.0 in damp reflective streaks)
     * B = height bump for micro-normal feel
     */
    private fun createAsphaltRoughness(size: Int): Int {
        val data = ByteArray(size * size * 4)
        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size
                val grain = Math3D.hash(x * 3511 + y * 5741 + 91)
                val puddleNoise = Math3D.fbm2D(u * 4.5f + 2.3f, v * 4.5f + 1.7f, 3)
                val centerWet = Math3D.smoothstep(0.49f, 0.72f, puddleNoise)
                val tirePolish = (
                    (1f - Math3D.smoothstep(0f, 0.06f, abs(u - 0.27f))) +
                        (1f - Math3D.smoothstep(0f, 0.06f, abs(u - 0.73f)))
                    ).coerceAtMost(1f) * 0.28f

                // Dry road slightly rough (~0.66), damp patches sleek glossy (~0.09)
                val rough = Math3D.lerp(0.68f - tirePolish * 0.22f + (grain - 0.5f) * 0.14f, 0.08f, centerWet)
                val puddleMask = (centerWet * 0.92f + tirePolish * 0.25f).coerceIn(0f, 1f)
                val height = Math3D.lerp(grain * 0.75f + 0.15f, 0.5f, centerWet)

                val idx = (y * size + x) * 4
                data[idx] = toByte(rough)
                data[idx + 1] = toByte(puddleMask)
                data[idx + 2] = toByte(height)
                data[idx + 3] = 255.toByte()
            }
        }
        return uploadRgba(size, size, data, repeat = true)
    }

    private fun createBuildingAlbedo(size: Int): Int {
        val data = ByteArray(size * size * 4)
        val cols = 8
        val rows = 16
        for (y in 0 until size) {
            val fy = (y.toFloat() / size) * rows
            val row = fy.toInt()
            val wy = fy - row
            for (x in 0 until size) {
                val fx = (x.toFloat() / size) * cols
                val col = fx.toInt()
                val wx = fx - col

                val isMullion = wx < 0.14f || wx > 0.86f || wy < 0.24f || wy > 0.88f
                val seed = Math3D.hash(row * 131 + col * 997 + 41)
                var r: Float
                var g: Float
                var b: Float
                if (isMullion) {
                    // Architectural brushed aluminum / concrete spandrel
                    val tone = if (wy < 0.20f) 0.19f else 0.24f
                    r = tone * 0.94f; g = tone * 0.98f; b = tone * 1.06f
                } else {
                    // Reflective dark blue-teal glass pane
                    val skyGrad = 1f - wy * 0.35f
                    r = (0.14f + seed * 0.08f) * skyGrad
                    g = (0.22f + seed * 0.11f) * skyGrad
                    b = (0.34f + seed * 0.14f) * skyGrad
                }
                val idx = (y * size + x) * 4
                data[idx] = toByte(r)
                data[idx + 1] = toByte(g)
                data[idx + 2] = toByte(b)
                // Alpha channel stores glossiness mask: glass panes smooth & reflective
                data[idx + 3] = toByte(if (isMullion) 0.22f else 0.92f)
            }
        }
        return uploadRgba(size, size, data, repeat = true)
    }

    private fun createBuildingEmissive(size: Int): Int {
        val data = ByteArray(size * size * 4)
        val cols = 8
        val rows = 16
        for (y in 0 until size) {
            val fy = (y.toFloat() / size) * rows
            val row = fy.toInt()
            val wy = fy - row
            for (x in 0 until size) {
                val fx = (x.toFloat() / size) * cols
                val col = fx.toInt()
                val wx = fx - col

                val isWindow = !(wx < 0.16f || wx > 0.84f || wy < 0.26f || wy > 0.86f)
                val litChance = Math3D.hash(row * 733 + col * 1543 + 7)
                val warmTone = Math3D.hash(row * 251 + col * 619 + 19)
                val idx = (y * size + x) * 4
                if (isWindow && litChance > 0.44f) {
                    val bright = 0.52f + litChance * 0.48f
                    val interiorGrad = 0.72f + (1f - wy) * 0.28f
                    val r = Math3D.lerp(0.68f, 1.0f, warmTone) * bright * interiorGrad
                    val g = Math3D.lerp(0.84f, 0.82f, warmTone) * bright * interiorGrad
                    val b = Math3D.lerp(1.0f, 0.50f, warmTone) * bright * interiorGrad
                    data[idx] = toByte(r)
                    data[idx + 1] = toByte(g)
                    data[idx + 2] = toByte(b)
                } else {
                    data[idx] = 0; data[idx + 1] = 0; data[idx + 2] = 0
                }
                data[idx + 3] = 255.toByte()
            }
        }
        return uploadRgba(size, size, data, repeat = true)
    }

    private fun createTerrainAlbedo(size: Int): Int {
        val data = ByteArray(size * size * 4)
        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size
                val n1 = Math3D.fbm2D(u * 10f, v * 10f, 4)
                val n2 = Math3D.hash(x * 787 + y * 3191)
                val r = 0.20f + n1 * 0.16f + (n2 - 0.5f) * 0.04f
                val g = 0.28f + n1 * 0.18f + (n2 - 0.5f) * 0.04f
                val b = 0.15f + n1 * 0.10f + (n2 - 0.5f) * 0.03f
                val idx = (y * size + x) * 4
                data[idx] = toByte(r)
                data[idx + 1] = toByte(g)
                data[idx + 2] = toByte(b)
                data[idx + 3] = 255.toByte()
            }
        }
        return uploadRgba(size, size, data, repeat = true)
    }

    private fun createCarbonWeave(size: Int): Int {
        val data = ByteArray(size * size * 4)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val diag = ((x + y) / 4) % 2
                val base = if (diag == 0) 0.10f else 0.17f
                val spec = ((x % 4) + (y % 4)) / 8f * 0.03f
                val idx = (y * size + x) * 4
                data[idx] = toByte(base + spec)
                data[idx + 1] = toByte(base + spec)
                data[idx + 2] = toByte((base + spec) * 1.06f)
                data[idx + 3] = 255.toByte()
            }
        }
        return uploadRgba(size, size, data, repeat = true)
    }

    private fun createSoftParticle(size: Int): Int {
        val data = ByteArray(size * size * 4)
        val half = size * 0.5f
        for (y in 0 until size) {
            val dy = (y + 0.5f - half) / half
            for (x in 0 until size) {
                val dx = (x + 0.5f - half) / half
                val r = sqrt(dx * dx + dy * dy)
                val alpha = (1f - Math3D.smoothstep(0.05f, 1.0f, r)).pow(1.65f)
                val idx = (y * size + x) * 4
                data[idx] = 255.toByte()
                data[idx + 1] = 255.toByte()
                data[idx + 2] = 255.toByte()
                data[idx + 3] = toByte(alpha)
            }
        }
        return uploadRgba(size, size, data, repeat = false)
    }

    /**
     * Synthesizes a 360-degree HDRI-like equirectangular environment map matching each TimeOfDay.
     * Used by car clearcoat paint, reflective glass, alloy wheels, and glossy wet asphalt.
     */
    private fun createEquirectEnv(w: Int, h: Int, tod: TimeOfDay): Int {
        val data = ByteArray(w * h * 4)

        val sunDir = when (tod) {
            TimeOfDay.DAY -> floatArrayOf(0.55f, 0.72f, 0.42f)
            TimeOfDay.SUNSET -> floatArrayOf(-0.68f, 0.24f, 0.69f)
            TimeOfDay.NIGHT -> floatArrayOf(-0.42f, 0.55f, 0.72f)
        }
        val sl = sqrt(sunDir[0] * sunDir[0] + sunDir[1] * sunDir[1] + sunDir[2] * sunDir[2])
        sunDir[0] /= sl; sunDir[1] /= sl; sunDir[2] /= sl

        for (y in 0 until h) {
            val v = (y + 0.5f) / h // 0 = zenith, 1 = nadir
            val theta = v * PI.toFloat()
            val sinT = sin(theta)
            val dy = cos(theta)
            for (x in 0 until w) {
                val u = (x + 0.5f) / w
                val phi = (u - 0.5f) * 2f * PI.toFloat()
                val dx = sinT * sin(phi)
                val dz = sinT * cos(phi)

                val sunDot = max(0f, dx * sunDir[0] + dy * sunDir[1] + dz * sunDir[2])
                val horizon = (1f - abs(dy)).coerceIn(0f, 1f).pow(4f)
                val cloud = Math3D.fbm2D(u * 9f, v * 5f, 3)

                var r: Float
                var g: Float
                var b: Float
                when (tod) {
                    TimeOfDay.DAY -> {
                        if (dy >= 0f) {
                            val skyT = dy.pow(0.55f)
                            r = Math3D.lerp(0.68f, 0.16f, skyT)
                            g = Math3D.lerp(0.82f, 0.44f, skyT)
                            b = Math3D.lerp(0.96f, 0.90f, skyT)
                            val cloudAmt = Math3D.smoothstep(0.48f, 0.78f, cloud) * (1f - skyT * 0.2f) * 0.42f
                            r = Math3D.lerp(r, 0.99f, cloudAmt)
                            g = Math3D.lerp(g, 0.99f, cloudAmt)
                            b = Math3D.lerp(b, 1.0f, cloudAmt)
                            val halo = sunDot.pow(18f) * 0.55f + sunDot.pow(180f) * 1.4f
                            r += halo * 1.0f; g += halo * 0.95f; b += halo * 0.80f
                        } else {
                            val gt = (-dy).pow(0.45f)
                            r = Math3D.lerp(0.42f, 0.11f, gt)
                            g = Math3D.lerp(0.46f, 0.12f, gt)
                            b = Math3D.lerp(0.50f, 0.14f, gt)
                        }
                    }
                    TimeOfDay.SUNSET -> {
                        if (dy >= 0f) {
                            val skyT = dy.pow(0.48f)
                            r = Math3D.lerp(1.0f, 0.12f, skyT)
                            g = Math3D.lerp(0.48f, 0.18f, skyT)
                            b = Math3D.lerp(0.28f, 0.42f, skyT)
                            val warmAz = sunDot.pow(3f) * horizon
                            r += warmAz * 0.65f; g += warmAz * 0.28f; b += warmAz * 0.08f
                            val cloudAmt = Math3D.smoothstep(0.50f, 0.76f, cloud) * 0.35f
                            r = Math3D.lerp(r, 1.0f, cloudAmt * (0.4f + sunDot * 0.6f))
                            g = Math3D.lerp(g, 0.60f, cloudAmt)
                            b = Math3D.lerp(b, 0.45f, cloudAmt)
                            val disc = sunDot.pow(22f) * 0.8f + sunDot.pow(180f) * 1.8f
                            r += disc * 1.0f; g += disc * 0.72f; b += disc * 0.34f
                        } else {
                            val gt = (-dy).pow(0.45f)
                            r = Math3D.lerp(0.48f, 0.09f, gt)
                            g = Math3D.lerp(0.28f, 0.07f, gt)
                            b = Math3D.lerp(0.24f, 0.10f, gt)
                        }
                    }
                    TimeOfDay.NIGHT -> {
                        if (dy >= 0f) {
                            val skyT = dy.pow(0.6f)
                            r = Math3D.lerp(0.08f, 0.015f, skyT)
                            g = Math3D.lerp(0.11f, 0.025f, skyT)
                            b = Math3D.lerp(0.22f, 0.075f, skyT)
                            // City skyline neon bounce bands along horizon for dramatic night car reflections!
                            val cityBands = (sin(u * 46f) * 0.5f + 0.5f).pow(3f) * horizon
                            r += cityBands * 0.34f
                            g += cityBands * 0.22f
                            b += cityBands * 0.48f
                            val streetStreak = (sin(u * 120f) * 0.5f + 0.5f).pow(8f) * horizon * 0.4f
                            r += streetStreak * 1.0f; g += streetStreak * 0.78f; b += streetStreak * 0.35f
                            val moon = sunDot.pow(24f) * 0.22f + sunDot.pow(260f) * 1.1f
                            r += moon * 0.78f; g += moon * 0.88f; b += moon * 1.0f
                        } else {
                            val gt = (-dy).pow(0.4f)
                            r = Math3D.lerp(0.12f, 0.025f, gt)
                            g = Math3D.lerp(0.10f, 0.028f, gt)
                            b = Math3D.lerp(0.18f, 0.045f, gt)
                        }
                    }
                }

                // Soft-compress bright HDR highlights into 0..1 with alpha flag encoding boost (approx 2.0x headroom)
                val lum = max(r, max(g, b))
                val scale = if (lum > 1f) 1f / lum else 1f
                val boost = if (lum > 1f) min(1f, (lum - 1f) / 2.0f) else 0f

                val idx = (y * w + x) * 4
                data[idx] = toByte(r * scale)
                data[idx + 1] = toByte(g * scale)
                data[idx + 2] = toByte(b * scale)
                data[idx + 3] = toByte(boost)
            }
        }
        return uploadRgba(w, h, data, repeat = true)
    }

    private fun toByte(v: Float): Byte = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte()
}
