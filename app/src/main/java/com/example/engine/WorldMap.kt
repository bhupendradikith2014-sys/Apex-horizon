package com.example.engine

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class RoadSample(
    val s: Float,
    val x: Float,
    val y: Float,
    val z: Float,
    val tx: Float, val ty: Float, val tz: Float, // unit forward tangent
    val rx: Float, val ry: Float, val rz: Float, // unit right vector
    val halfWidth: Float,
    val zone: String,
    val bankRad: Float,
    val wetness: Float,     // 0..1 extra wet planar-reflection intensity (city waterfront!)
    val isBridge: Boolean,
    val isMountain: Boolean,
    val hasCurb: Boolean
)

data class GroundInfo(
    val height: Float,
    val normalX: Float,
    val normalY: Float,
    val normalZ: Float,
    val roadDist: Float,
    val halfWidth: Float,
    val isOnRoad: Boolean,
    val isOnCurb: Boolean,
    val isOffroad: Boolean,
    val wetness: Float,
    val tangentX: Float,
    val tangentZ: Float,
    val sampleIndex: Int,
    val zone: String,
    val wallPushX: Float,
    val wallPushZ: Float,
    val wallHitStrength: Float
)

data class BuildingDef(
    val x: Float, val y: Float, val z: Float,
    val w: Float, val h: Float, val d: Float,
    val yaw: Float,
    val tintR: Float, val tintG: Float, val tintB: Float
)

data class TreeDef(val x: Float, val y: Float, val z: Float, val scale: Float, val isPine: Boolean)
data class LampDef(val x: Float, val y: Float, val z: Float, val yaw: Float)
data class SignDef(val x: Float, val y: Float, val z: Float, val yaw: Float)

/**
 * Open-world loop combining:
 * - Wide Illuminated Downtown City Boulevard + reflective wet puddles
 * - High-speed Waterfront Bay Bridge straightaway
 * - Sweeping Curved Mountain Pass climbing to y = +44m with switchbacks & guardrails
 * - Cross-town open city avenue so players can explore freely!
 */
class WorldMap {
    val roadSamples = ArrayList<RoadSample>()
    val buildings = ArrayList<BuildingDef>()
    val trees = ArrayList<TreeDef>()
    val lamps = ArrayList<LampDef>()
    val curveSigns = ArrayList<SignDef>()
    val bridgePylons = ArrayList<FloatArray>() // x, y, z, yaw
    var totalLength = 0f

    // Spatial bounds for minimap normalization
    var minX = -450f
    var maxX = 450f
    var minZ = -450f
    var maxZ = 450f

    init {
        generateSpline()
        generateCityAndMountainProps()
        computeBounds()
    }

    private fun generateSpline() {
        // Control points: (x, y, z, halfWidth, bankDeg, wetness, zoneCode)
        // Loop runs smoothly counter-clockwise:
        // Start (0,0,0) heading +Z down Downtown City Boulevard -> curve into Waterfront Bridge ->
        // climb Curved Mountain Pass -> sweeping alpine S-curves -> sweeping downhill back to City!
        val ctrl = arrayOf(
            // Downtown City Center (long glamorous wet avenue framed by glass towers)
            floatArrayOf(0f, 0f, -120f, 10.5f, 0f, 0.72f, 0f),
            floatArrayOf(0f, 0f, 0f, 10.8f, 0f, 0.85f, 0f),
            floatArrayOf(0f, 0f, 130f, 10.5f, 0f, 0.75f, 0f),
            floatArrayOf(40f, 0f, 240f, 10.2f, 2.5f, 0.60f, 0f),

            // East Waterfront Bay Bridge Straightaway (fast nitro stretch!)
            floatArrayOf(155f, 2.0f, 285f, 9.8f, 0f, 0.78f, 1f),
            floatArrayOf(295f, 3.8f, 260f, 9.8f, 0f, 0.68f, 1f),
            floatArrayOf(395f, 2.5f, 165f, 9.5f, -3.5f, 0.55f, 1f),

            // Mountain Pass Ascent (curved hairpins climbing smoothly!)
            floatArrayOf(420f, 10f, 45f, 8.8f, -5.0f, 0.25f, 2f),
            floatArrayOf(355f, 22f, -45f, 8.6f, -6.0f, 0.18f, 2f),
            floatArrayOf(390f, 34f, -165f, 8.6f, 5.5f, 0.15f, 2f),
            floatArrayOf(295f, 43f, -275f, 8.6f, -6.5f, 0.12f, 2f),
            // Alpine Summit Sweeper (dramatic view overlooking city below!)
            floatArrayOf(165f, 44f, -250f, 8.8f, 4.0f, 0.12f, 2f),
            floatArrayOf(90f, 36f, -335f, 8.8f, -6.0f, 0.18f, 2f),
            floatArrayOf(-50f, 25f, -355f, 9.0f, -4.5f, 0.22f, 2f),
            // Sweeping Mountain Descent back toward Downtown Skyline
            floatArrayOf(-155f, 12f, -280f, 9.4f, -3.5f, 0.35f, 2f),
            floatArrayOf(-135f, 3f, -175f, 10.0f, -2.5f, 0.58f, 0f),
            floatArrayOf(-45f, 0f, -185f, 10.4f, 0f, 0.68f, 0f)
        )

        val n = ctrl.size
        val subDiv = 16
        val raw = ArrayList<FloatArray>(n * subDiv)
        for (i in 0 until n) {
            val p0 = ctrl[(i - 1 + n) % n]
            val p1 = ctrl[i]
            val p2 = ctrl[(i + 1) % n]
            val p3 = ctrl[(i + 2) % n]
            for (j in 0 until subDiv) {
                val t = j.toFloat() / subDiv
                val x = Math3D.catmullRom(p0[0], p1[0], p2[0], p3[0], t)
                val y = Math3D.catmullRom(p0[1], p1[1], p2[1], p3[1], t)
                val z = Math3D.catmullRom(p0[2], p1[2], p2[2], p3[2], t)
                val hw = Math3D.catmullRom(p0[3], p1[3], p2[3], p3[3], t).coerceIn(8.2f, 11.4f)
                val bank = Math3D.catmullRom(p0[4], p1[4], p2[4], p3[4], t)
                val wet = Math3D.catmullRom(p0[5], p1[5], p2[5], p3[5], t).coerceIn(0f, 1f)
                val zc = p1[6].toInt()
                raw.add(floatArrayOf(x, y, z, hw, bank * Math3D.DEG2RAD, wet, zc.toFloat()))
            }
        }

        val count = raw.size
        var sAcc = 0f
        for (i in 0 until count) {
            val prev = raw[(i - 1 + count) % count]
            val cur = raw[i]
            val next = raw[(i + 1) % count]

            if (i > 0) {
                val dx = cur[0] - prev[0]
                val dy = cur[1] - prev[1]
                val dz = cur[2] - prev[2]
                sAcc += sqrt(dx * dx + dy * dy + dz * dz)
            }

            var tx = next[0] - prev[0]
            var ty = next[1] - prev[1]
            var tz = next[2] - prev[2]
            val tl = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
            tx /= tl; ty /= tl; tz /= tl

            // Right vector = normalize(cross(forward, worldUp))
            var rx = -tz
            var rz = tx
            val rl = sqrt(rx * rx + rz * rz).coerceAtLeast(1e-5f)
            rx /= rl; rz /= rl
            val ry = sin(cur[4]) * 0.65f

            val zc = cur[6].toInt()
            val zone = when (zc) {
                1 -> "BAY BRIDGE"
                2 -> "ALPINE PASS"
                else -> "CITY CENTER"
            }

            // Detect tighter curves for apex rumble curbs & chevron signs
            val p2x = raw[(i + 3) % count][0] - cur[0]
            val p2z = raw[(i + 3) % count][2] - cur[2]
            val p0x = cur[0] - raw[(i - 3 + count) % count][0]
            val p0z = cur[2] - raw[(i - 3 + count) % count][2]
            val cross = (p0x * p2z - p0z * p2x)
            val norm = (sqrt(p0x * p0x + p0z * p0z) * sqrt(p2x * p2x + p2z * p2z)).coerceAtLeast(1f)
            val hasCurb = abs(cross / norm) > 0.14f

            roadSamples.add(
                RoadSample(
                    s = sAcc,
                    x = cur[0], y = cur[1], z = cur[2],
                    tx = tx, ty = ty, tz = tz,
                    rx = rx, ry = ry, rz = rz,
                    halfWidth = cur[3],
                    zone = zone,
                    bankRad = cur[4],
                    wetness = cur[5],
                    isBridge = zc == 1,
                    isMountain = zc == 2,
                    hasCurb = hasCurb
                )
            )
        }
        totalLength = sAcc
    }

    private fun generateCityAndMountainProps() {
        val count = roadSamples.size

        // Skyscrapers lining downtown city boulevard & distant glowing skyline core
        for (i in 0 until count step 3) {
            val rs = roadSamples[i]
            val yaw = atan2(rs.tx, rs.tz)
            if (rs.zone == "CITY CENTER") {
                for (side in floatArrayOf(-1f, 1f)) {
                    val hSeed = Math3D.hash(i * 43 + if (side > 0) 7 else 19)
                    val dist = rs.halfWidth + 13f + hSeed * 9f
                    val bx = rs.x + rs.rx * side * dist
                    val bz = rs.z + rs.rz * side * dist
                    if (isClearOfRoad(bx, bz, rs.halfWidth + 6.5f)) {
                        val bw = 13f + Math3D.hash(i * 97 + side.toInt()) * 12f
                        val bd = 14f + Math3D.hash(i * 131 + side.toInt()) * 12f
                        val bh = 28f + Math3D.hash(i * 211 + if (side > 0) 3 else 11) * 66f
                        val tint = Math3D.hash(i * 53 + side.toInt())
                        buildings.add(
                            BuildingDef(
                                x = bx, y = rs.y, z = bz,
                                w = bw, h = bh, d = bd,
                                yaw = yaw,
                                tintR = Math3D.lerp(0.55f, 0.90f, tint),
                                tintG = Math3D.lerp(0.62f, 0.92f, tint),
                                tintB = Math3D.lerp(0.76f, 1.0f, tint)
                            )
                        )
                    }
                }
            }
            // Streetlamps along city & bridge (every 6th sample)
            if (i % 4 == 0 && (rs.zone == "CITY CENTER" || rs.isBridge)) {
                for (side in floatArrayOf(-1f, 1f)) {
                    val d = rs.halfWidth + 1.2f
                    lamps.add(LampDef(rs.x + rs.rx * side * d, rs.y, rs.z + rs.rz * side * d, yaw))
                }
            }
            // Cable-stayed bridge pylons on Waterfront Bridge
            if (rs.isBridge && i % 14 == 0) {
                bridgePylons.add(floatArrayOf(rs.x, rs.y, rs.z, yaw, rs.halfWidth + 1.8f))
            }
            // Chevron warning signs on sharp mountain curves
            if (rs.isMountain && rs.hasCurb && i % 5 == 0) {
                val next = roadSamples[(i + 2) % count]
                val prev = roadSamples[(i - 2 + count) % count]
                val cross = (rs.tx * (next.z - prev.z) - rs.tz * (next.x - prev.x))
                val outSide = if (cross > 0f) -1f else 1f
                val d = rs.halfWidth + 1.9f
                curveSigns.add(SignDef(rs.x + rs.rx * outSide * d, rs.y, rs.z + rs.rz * outSide * d, yaw))
            }
            // Lush trees flanking city parks and alpine pine forests along mountain pass!
            if (i % 2 == 0 && !rs.isBridge) {
                for (side in floatArrayOf(-1f, 1f)) {
                    val seed = Math3D.hash(i * 613 + if (side > 0) 29 else 41)
                    val extraDist = rs.halfWidth + if (rs.isMountain) 6.5f + seed * 18f else 5.2f + seed * 4f
                    val tx = rs.x + rs.rx * side * extraDist
                    val tz = rs.z + rs.rz * side * extraDist
                    if (isClearOfRoad(tx, tz, rs.halfWidth + 4.0f) && isClearOfBuildings(tx, tz)) {
                        trees.add(
                            TreeDef(
                                x = tx,
                                y = sampleTerrainHeight(tx, tz),
                                z = tz,
                                scale = if (rs.isMountain) 1.0f + seed * 0.9f else 0.78f + seed * 0.35f,
                                isPine = rs.isMountain
                            )
                        )
                    }
                }
            }
        }

        // Fill inner downtown skyline plaza with dramatic hero skyscrapers visible from every angle!
        val heroTowers = arrayOf(
            floatArrayOf(-58f, 0f, -40f, 22f, 115f, 22f),
            floatArrayOf(-58f, 0f, 25f, 20f, 88f, 24f),
            floatArrayOf(-62f, 0f, 95f, 24f, 102f, 22f),
            floatArrayOf(58f, 0f, -35f, 22f, 96f, 22f),
            floatArrayOf(56f, 0f, 40f, 20f, 128f, 20f),
            floatArrayOf(65f, 0f, 110f, 26f, 78f, 24f),
            floatArrayOf(-115f, 0f, -20f, 28f, 134f, 26f),
            floatArrayOf(-110f, 0f, 65f, 24f, 92f, 24f),
            floatArrayOf(122f, 0f, 15f, 26f, 108f, 26f),
            floatArrayOf(115f, 0f, 98f, 24f, 82f, 22f),
            floatArrayOf(180f, 0f, -65f, 26f, 94f, 26f),
            floatArrayOf(-92f, 0f, 165f, 28f, 76f, 24f),
            floatArrayOf(-20f, 0f, 215f, 22f, 68f, 20f)
        )
        for ((idx, ht) in heroTowers.withIndex()) {
            if (isClearOfRoad(ht[0], ht[2], 22f)) {
                val t = Math3D.hash(idx * 307)
                buildings.add(
                    BuildingDef(
                        x = ht[0], y = ht[1], z = ht[2],
                        w = ht[3], h = ht[4], d = ht[5],
                        yaw = 0f,
                        tintR = Math3D.lerp(0.52f, 0.85f, t),
                        tintG = Math3D.lerp(0.62f, 0.90f, t),
                        tintB = Math3D.lerp(0.78f, 1.0f, t)
                    )
                )
            }
        }
    }

    private fun isClearOfRoad(x: Float, z: Float, minDist: Float): Boolean {
        val m2 = minDist * minDist
        for (i in 0 until roadSamples.size step 2) {
            val rs = roadSamples[i]
            val dx = x - rs.x
            val dz = z - rs.z
            if (dx * dx + dz * dz < m2) return false
        }
        return true
    }

    private fun isClearOfBuildings(x: Float, z: Float): Boolean {
        for (b in buildings) {
            val dx = abs(x - b.x)
            val dz = abs(z - b.z)
            if (dx < b.w * 0.65f + 2f && dz < b.d * 0.65f + 2f) return false
        }
        return true
    }

    private fun computeBounds() {
        var lx = Float.MAX_VALUE; var hx = -Float.MAX_VALUE
        var lz = Float.MAX_VALUE; var hz = -Float.MAX_VALUE
        for (rs in roadSamples) {
            lx = min(lx, rs.x); hx = max(hx, rs.x)
            lz = min(lz, rs.z); hz = max(hz, rs.z)
        }
        minX = lx - 40f; maxX = hx + 40f
        minZ = lz - 40f; maxZ = hz + 40f
    }

    /** Fast road-distance height field used for mountains, city plain, and waterfront bay. */
    fun sampleTerrainHeight(x: Float, z: Float): Float {
        // Find nearest road sample quickly (subsampled then local refine)
        var bestIdx = 0
        var bestD2 = Float.MAX_VALUE
        val n = roadSamples.size
        for (i in 0 until n step 4) {
            val rs = roadSamples[i]
            val dx = x - rs.x
            val dz = z - rs.z
            val d2 = dx * dx + dz * dz
            if (d2 < bestD2) {
                bestD2 = d2; bestIdx = i
            }
        }
        for (off in -3..3) {
            val i = (bestIdx + off + n) % n
            val rs = roadSamples[i]
            val dx = x - rs.x
            val dz = z - rs.z
            val d2 = dx * dx + dz * dz
            if (d2 < bestD2) {
                bestD2 = d2; bestIdx = i
            }
        }
        val rs = roadSamples[bestIdx]
        val d = sqrt(bestD2)
        val mountainFactor = Math3D.smoothstep(2.0f, 18.0f, rs.y)

        // Blend smoothly from road bed into natural rolling mountain ridges or flat city ground
        val shoulder = rs.halfWidth + 2.5f
        val ridgeNoise = Math3D.fbm2D(x * 0.0085f + 3.1f, z * 0.0085f + 1.9f, 3)
        val peakHeight = mountainFactor * (ridgeNoise * 56f + Math3D.smoothstep(shoulder, 110f, d) * 34f)
        val farAlps = Math3D.smoothstep(180f, 480f, sqrt((x - 160f) * (x - 160f) + (z + 180f) * (z + 180f))) *
            (ridgeNoise * 95f) * Math3D.smoothstep(60f, 160f, d)

        val roadBaseY = if (rs.isBridge) -6.5f else rs.y - 0.14f
        val blendOut = Math3D.smoothstep(shoulder, shoulder + 28f, d)
        var h = Math3D.lerp(roadBaseY, roadBaseY * (1f - blendOut * 0.35f) + peakHeight * blendOut, blendOut)
        h += farAlps

        // Flatten coastal waterfront bay on East-South side so bridge spans real reflective water!
        val bayFactor = Math3D.smoothstep(140f, 220f, x) * Math3D.smoothstep(130f, 210f, z)
        if (bayFactor > 0f && !rs.isMountain) {
            h = Math3D.lerp(h, -7.2f, bayFactor * 0.92f)
        }
        // Keep downtown flat so skyscrapers rest flush on city asphalt
        val cityFlat = 1f - Math3D.smoothstep(145f, 210f, sqrt(x * x + z * z))
        if (cityFlat > 0f) {
            h = Math3D.lerp(h, -0.06f, cityFlat)
        }
        return h
    }

    /** Exact road height, banking normal, surface type, and guardrail collision pushback for physics. */
    fun getGroundInfo(x: Float, z: Float, hintIdx: Int = -1): GroundInfo {
        val n = roadSamples.size
        var bestIdx = 0
        var bestD2 = Float.MAX_VALUE
        if (hintIdx >= 0) {
            for (off in -14..14) {
                val i = (hintIdx + off + n) % n
                val rs = roadSamples[i]
                val dx = x - rs.x
                val dz = z - rs.z
                val d2 = dx * dx + dz * dz
                if (d2 < bestD2) {
                    bestD2 = d2; bestIdx = i
                }
            }
        }
        if (bestD2 > 42f * 42f) {
            for (i in 0 until n) {
                val rs = roadSamples[i]
                val dx = x - rs.x
                val dz = z - rs.z
                val d2 = dx * dx + dz * dz
                if (d2 < bestD2) {
                    bestD2 = d2; bestIdx = i
                }
            }
        }

        val cur = roadSamples[bestIdx]
        val next = roadSamples[(bestIdx + 1) % n]
        val prev = roadSamples[(bestIdx - 1 + n) % n]

        // Project player onto exact local spline segment for butter-smooth height interpolation
        val sx = next.x - cur.x
        val sz = next.z - cur.z
        val segLen2 = (sx * sx + sz * sz).coerceAtLeast(1e-4f)
        var t = ((x - cur.x) * sx + (z - cur.z) * sz) / segLen2
        val a: RoadSample
        val b: RoadSample
        if (t < 0f) {
            val px = cur.x - prev.x
            val pz = cur.z - prev.z
            val pLen2 = (px * px + pz * pz).coerceAtLeast(1e-4f)
            t = Math3D.clamp(((x - prev.x) * px + (z - prev.z) * pz) / pLen2, 0f, 1f)
            a = prev; b = cur
        } else {
            t = Math3D.clamp(t, 0f, 1f)
            a = cur; b = next
        }

        val cx = Math3D.lerp(a.x, b.x, t)
        val cy = Math3D.lerp(a.y, b.y, t)
        val cz = Math3D.lerp(a.z, b.z, t)
        val tx = Math3D.lerp(a.tx, b.tx, t)
        val ty = Math3D.lerp(a.ty, b.ty, t)
        val tz = Math3D.lerp(a.tz, b.tz, t)
        val rx = Math3D.lerp(a.rx, b.rx, t)
        val ry = Math3D.lerp(a.ry, b.ry, t)
        val rz = Math3D.lerp(a.rz, b.rz, t)
        val hw = Math3D.lerp(a.halfWidth, b.halfWidth, t)
        val wetness = Math3D.lerp(a.wetness, b.wetness, t)

        val dx = x - cx
        val dz = z - cz
        val signedLat = dx * rx + dz * rz
        val absLat = abs(signedLat)

        // Exact road surface elevation including subtle banking
        val height = cy + signedLat * ry

        // Compute smooth upward surface normal = normalize(cross(right, forward))
        var nx = ry * tz - rz * ty
        var ny = rz * tx - rx * tz
        var nz = rx * ty - ry * tx
        if (ny < 0f) { nx = -nx; ny = -ny; nz = -nz }
        val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= nl; ny /= nl; nz /= nl

        val isOnRoad = absLat <= hw
        val isOnCurb = absLat > hw && absLat <= hw + 1.35f
        val isOffroad = absLat > hw + 1.35f

        // Smooth guardrail boundary containment so car never drops off mountain cliffs or bridges
        var wpx = 0f; var wpz = 0f; var wHit = 0f
        val maxLat = hw + 2.0f
        if (absLat > maxLat) {
            val pushSign = if (signedLat > 0f) -1f else 1f
            val overlap = absLat - maxLat
            wpx = rx * pushSign * overlap
            wpz = rz * pushSign * overlap
            wHit = Math3D.clamp(overlap, 0f, 1.5f)
        }

        // Building AABB gentle push-out (extra safety for future intersections)
        for (bd in buildings) {
            val bx = x - bd.x
            val bz = z - bd.z
            val hx = bd.w * 0.5f + 1.4f
            val hz = bd.d * 0.5f + 1.4f
            if (abs(bx) < hx && abs(bz) < hz) {
                val ox = hx - abs(bx)
                val oz = hz - abs(bz)
                if (ox < oz) {
                    wpx += if (bx >= 0f) ox else -ox
                } else {
                    wpz += if (bz >= 0f) oz else -oz
                }
                wHit = max(wHit, 0.8f)
            }
        }

        return GroundInfo(
            height = height,
            normalX = nx, normalY = ny, normalZ = nz,
            roadDist = absLat,
            halfWidth = hw,
            isOnRoad = isOnRoad,
            isOnCurb = isOnCurb,
            isOffroad = isOffroad,
            wetness = wetness,
            tangentX = tx, tangentZ = tz,
            sampleIndex = bestIdx,
            zone = cur.zone,
            wallPushX = wpx,
            wallPushZ = wpz,
            wallHitStrength = wHit
        )
    }

    fun startSample(): RoadSample = roadSamples[16] // Clean straight downtown boulevard start!
}
