package com.example.engine

import com.example.data.CarSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class CarMeshGroup(
    val body: GpuMesh,
    val glass: GpuMesh,
    val trim: GpuMesh,
    val headlights: GpuMesh,
    val taillights: GpuMesh,
    val wheelTire: GpuMesh,
    val wheelRim: GpuMesh,
    val caliper: GpuMesh
) {
    fun delete() {
        body.delete()
        glass.delete()
        trim.delete()
        headlights.delete()
        taillights.delete()
        wheelTire.delete()
        wheelRim.delete()
        caliper.delete()
    }
}

/**
 * Generates smooth, rounded exotic supercar geometry using multi-station lofted cross-sections,
 * curved glass canopy, aero kits, rounded torus tires, 5-twin-spoke alloy rims, and LED light bars.
 * Forward direction is +Z, Up is +Y, Right is +X.
 */
object CarMeshBuilder {

    // Longitudinal control stations (z, bottomY, beltY, topY, halfWidthBottom, halfWidthBelt, halfWidthTop, shoulderRound)
    private class Station(
        val z: Float,
        val botY: Float,
        val beltY: Float,
        val topY: Float,
        val wBot: Float,
        val wBelt: Float,
        val wTop: Float,
        val crown: Float
    )

    fun buildCar(spec: CarSpec): CarMeshGroup {
        val ws = spec.widthScale
        val nose = spec.noseSharpness

        val stations = arrayOf(
            // Rear diffuser / tail
            Station(-2.24f, 0.25f, 0.72f, 0.80f, 0.72f * ws, 0.86f * ws, 0.62f * ws, 0.04f),
            Station(-2.14f, 0.20f, 0.79f, 0.88f, 0.86f * ws, 0.99f * ws, 0.72f * ws, 0.06f),
            Station(-1.90f, 0.17f, 0.84f, 0.96f, 0.93f * ws, 1.04f * ws, 0.78f * ws, 0.07f),
            // Rear flared haunches over rear wheel arch (z ~ -1.36)
            Station(-1.55f, 0.16f, 0.86f, 1.06f, 0.97f * ws, 1.08f * ws, 0.74f * ws, 0.09f),
            Station(-1.26f, 0.16f, 0.84f, 1.13f, 0.96f * ws, 1.06f * ws, 0.68f * ws, 0.11f),
            // Mid-engine fastback roof taper
            Station(-0.82f, 0.15f, 0.79f, 1.19f, 0.92f * ws, 0.99f * ws, 0.64f * ws, 0.12f),
            // Cabin peak (above cockpit)
            Station(-0.20f, 0.14f, 0.77f, 1.21f, 0.90f * ws, 0.96f * ws, 0.62f * ws, 0.11f),
            Station(0.32f, 0.14f, 0.76f, 1.17f, 0.90f * ws, 0.96f * ws, 0.63f * ws, 0.10f),
            // A-pillar base / windshield foot
            Station(0.76f, 0.14f, 0.75f, 0.85f, 0.92f * ws, 0.99f * ws, 0.74f * ws, 0.08f),
            // Sculpted front fenders over front wheel arch (z ~ +1.36)
            Station(1.18f, 0.14f, 0.74f, 0.79f, 0.95f * ws, 1.03f * ws, 0.78f * ws, 0.08f),
            Station(1.56f, 0.14f, 0.68f, 0.72f, 0.93f * ws, 1.00f * ws, 0.74f * ws, 0.07f),
            // Low sweeping hood & nose cone
            Station(1.92f, 0.14f, 0.56f, 0.61f, 0.86f * ws, 0.90f * ws, 0.64f * ws, 0.06f),
            Station(2.16f, 0.15f, 0.42f, 0.48f, 0.74f / nose.pow(0.25f) * ws, 0.76f * ws, 0.50f * ws, 0.05f),
            Station(2.30f, 0.18f, 0.30f, 0.34f, 0.56f / nose.pow(0.3f) * ws, 0.56f * ws, 0.36f * ws, 0.03f)
        )

        // Build smooth lofted body shell with 24 longitudinal samples & 20 perimeter points
        val bodyMb = MeshBuilder(1600)
        val samplesZ = 22
        val ringN = 20
        val rings = ArrayList<IntArray>(samplesZ)

        for (si in 0..samplesZ) {
            val f = (si.toFloat() / samplesZ) * (stations.size - 1)
            val i1 = f.toInt().coerceIn(0, stations.size - 1)
            val i0 = (i1 - 1).coerceAtLeast(0)
            val i2 = (i1 + 1).coerceAtMost(stations.size - 1)
            val i3 = (i1 + 2).coerceAtMost(stations.size - 1)
            val t = f - i1

            val z = Math3D.catmullRom(stations[i0].z, stations[i1].z, stations[i2].z, stations[i3].z, t)
            var botY = Math3D.catmullRom(stations[i0].botY, stations[i1].botY, stations[i2].botY, stations[i3].botY, t)
            var beltY = Math3D.catmullRom(stations[i0].beltY, stations[i1].beltY, stations[i2].beltY, stations[i3].beltY, t)
            val topY = Math3D.catmullRom(stations[i0].topY, stations[i1].topY, stations[i2].topY, stations[i3].topY, t)
            val wBot = Math3D.catmullRom(stations[i0].wBot, stations[i1].wBot, stations[i2].wBot, stations[i3].wBot, t)
            var wBelt = Math3D.catmullRom(stations[i0].wBelt, stations[i1].wBelt, stations[i2].wBelt, stations[i3].wBelt, t)
            val wTop = Math3D.catmullRom(stations[i0].wTop, stations[i1].wTop, stations[i2].wTop, stations[i3].wTop, t)
            val crown = Math3D.catmullRom(stations[i0].crown, stations[i1].crown, stations[i2].crown, stations[i3].crown, t)

            // Smooth wheel arch sculpting flare & undercut around front (1.36) and rear (-1.36) axles
            val archF = (1f - Math3D.smoothstep(0.18f, 0.44f, abs(z - 1.36f)))
            val archR = (1f - Math3D.smoothstep(0.18f, 0.46f, abs(z + 1.36f)))
            val archFlare = max(archF, archR)
            wBelt += archFlare * 0.055f
            beltY += archFlare * 0.025f

            val archCut = max(
                (1f - Math3D.smoothstep(0.05f, 0.36f, abs(z - 1.36f))),
                (1f - Math3D.smoothstep(0.05f, 0.38f, abs(z + 1.36f)))
            )

            // Sculpt subtle door air-intake pinch near z = -0.35..-0.85
            val doorScoop = (1f - Math3D.smoothstep(0.0f, 0.48f, abs(z + 0.30f))) * 0.065f

            val ring = IntArray(ringN)
            for (ri in 0 until ringN) {
                val angle = (ri.toFloat() / ringN) * 2f * PI.toFloat() // 0 = top center, PI/2 = right, PI = bottom
                val sx = sin(angle)
                val cy = cos(angle)
                val absSx = abs(sx)

                val x: Float
                val y: Float
                if (cy >= 0f) {
                    // Upper rounded body half: hood / roof / shoulder
                    val blend = cy.pow(0.75f)
                    val sideCurve = sin(cy * PI.toFloat() * 0.5f)
                    val w = Math3D.lerp(wBelt - doorScoop * 0.6f, wTop, sideCurve.pow(1.4f))
                    x = sx * (w / max(absSx, 0.001f)) * absSx.pow(0.72f)
                    y = Math3D.lerp(beltY, topY + crown * (1f - absSx * absSx), blend.pow(0.9f))
                } else {
                    // Lower sculpted side skirt & underbody with subtle wheel-arch lift
                    val lt = (-cy).pow(0.7f)
                    var sideW = Math3D.lerp(wBelt - doorScoop, wBot, lt)
                    // Slight inward arch recess at bottom around wheels
                    if (lt < 0.6f) {
                        sideW -= archCut * 0.14f * (1f - lt / 0.6f)
                    }
                    val liftY = archCut * 0.25f * (1f - lt * 0.65f)
                    x = sx * (sideW / max(absSx, 0.001f)) * absSx.pow(0.72f)
                    y = Math3D.lerp(beltY, botY + liftY, lt)
                }

                ring[ri] = bodyMb.addVertex(x, y, z, 0f, 1f, 0f, absSx, si.toFloat() / samplesZ)
            }
            rings.add(ring)
        }

        // Connect loft rings (CCW outward winding)
        for (si in 0 until samplesZ) {
            val r0 = rings[si]
            val r1 = rings[si + 1]
            for (ri in 0 until ringN) {
                val rn = (ri + 1) % ringN
                bodyMb.addQuad(r0[ri], r1[ri], r1[rn], r0[rn])
            }
        }

        // Cap rounded nose & tail cleanly
        val tailCenter = bodyMb.addVertex(0f, 0.52f, -2.28f, 0f, 0f, -1f, 0.5f, 0f)
        for (ri in 0 until ringN) {
            val rn = (ri + 1) % ringN
            bodyMb.addTri(tailCenter, rings[0][rn], rings[0][ri])
        }
        val noseCenter = bodyMb.addVertex(0f, 0.26f, 2.34f, 0f, 0f, 1f, 0.5f, 1f)
        val lastR = rings.last()
        for (ri in 0 until ringN) {
            val rn = (ri + 1) % ringN
            bodyMb.addTri(noseCenter, lastR[ri], lastR[rn])
        }

        // Side mirrors (sleek aerodynamic teardrops)
        bodyMb.addRotatedBox(-0.98f * ws, 0.84f, 0.56f, 0.14f, 0.045f, 0.08f, -0.2f, 0f, 0.1f)
        bodyMb.addRotatedBox(0.98f * ws, 0.84f, 0.56f, 0.14f, 0.045f, 0.08f, 0.2f, 0f, -0.1f)
        bodyMb.recomputeSmoothNormals()

        // --- REFLECTIVE CURVED GLASS CANOPY ---
        val glassMb = MeshBuilder(420)
        // Curved wrap-around windshield
        addCurvedGlassStrip(
            glassMb,
            z0 = 0.26f, y0 = 1.185f, w0 = 0.61f * ws,
            z1 = 0.82f, y1 = 0.805f, w1 = 0.77f * ws,
            archDrop0 = 0.03f, archDrop1 = 0.09f, segments = 10
        )
        // Curved rear fastback glass
        addCurvedGlassStrip(
            glassMb,
            z0 = -1.16f, y0 = 0.99f, w0 = 0.56f * ws,
            z1 = -0.28f, y1 = 1.215f, w1 = 0.59f * ws,
            archDrop0 = 0.05f, archDrop1 = 0.03f, segments = 8
        )
        // Side cabin glass (left & right curving slightly outward over beltline)
        addSideGlass(glassMb, -1f, ws)
        addSideGlass(glassMb, 1f, ws)
        glassMb.recomputeSmoothNormals()

        // --- MATTE CARBON FIBER TRIM, DIFFUSER, SPLITTER, WING & MIRROR STALKS ---
        val trimMb = MeshBuilder(480)
        // Front aerodynamic splitter lip
        trimMb.addRotatedBox(0f, 0.155f, 2.24f, 0.82f * ws, 0.025f, 0.20f, 0f, 0.04f, 0f, 2f, 1f)
        // Side skirts
        trimMb.addBox(-0.95f * ws, 0.16f, 0.0f, 0.08f, 0.04f, 1.05f, 1f, 3f)
        trimMb.addBox(0.95f * ws, 0.16f, 0.0f, 0.08f, 0.04f, 1.05f, 1f, 3f)
        // Dark wheel well housings (prevents seeing straight through under arches!)
        val wheelPositions = arrayOf(
            floatArrayOf(-0.88f * ws, 0.35f, 1.36f),
            floatArrayOf(0.88f * ws, 0.35f, 1.36f),
            floatArrayOf(-0.90f * ws, 0.36f, -1.36f),
            floatArrayOf(0.90f * ws, 0.36f, -1.36f)
        )
        for (wp in wheelPositions) {
            trimMb.addBox(wp[0] * 0.72f, wp[1] + 0.08f, wp[2], 0.22f, 0.32f, 0.42f)
        }
        // Rear diffuser + vertical aero fins
        trimMb.addBox(0f, 0.24f, -2.18f, 0.76f * ws, 0.11f, 0.14f, 2f, 1f)
        for (fx in floatArrayOf(-0.56f, -0.28f, 0.0f, 0.28f, 0.56f)) {
            trimMb.addBox(fx * ws, 0.22f, -2.26f, 0.02f, 0.09f, 0.10f)
        }
        // Twin chrome exhaust tip housings
        trimMb.addBox(-0.34f * ws, 0.30f, -2.26f, 0.07f, 0.048f, 0.10f)
        trimMb.addBox(0.34f * ws, 0.30f, -2.26f, 0.07f, 0.048f, 0.10f)
        // Front air intake grilles
        trimMb.addBox(0f, 0.26f, 2.26f, 0.52f * ws, 0.09f, 0.06f, 2f, 1f)
        trimMb.addBox(-0.66f * ws, 0.27f, 2.18f, 0.14f, 0.08f, 0.08f)
        trimMb.addBox(0.66f * ws, 0.27f, 2.18f, 0.14f, 0.08f, 0.08f)
        // Mirror stalks
        trimMb.addBox(-0.88f * ws, 0.79f, 0.56f, 0.09f, 0.022f, 0.03f)
        trimMb.addBox(0.88f * ws, 0.79f, 0.56f, 0.09f, 0.022f, 0.03f)

        // Car-specific Rear Wing / Spoiler
        when (spec.wingStyle) {
            0 -> { // Valkyrie GT Swan-Neck Wing
                trimMb.addBox(-0.42f * ws, 1.00f, -2.02f, 0.025f, 0.17f, 0.13f)
                trimMb.addBox(0.42f * ws, 1.00f, -2.02f, 0.025f, 0.17f, 0.13f)
                trimMb.addRotatedBox(0f, 1.15f, -2.08f, 0.90f * ws, 0.026f, 0.18f, 0f, -0.14f, 0f, 3f, 1f)
                trimMb.addBox(-0.90f * ws, 1.14f, -2.09f, 0.018f, 0.11f, 0.21f)
                trimMb.addBox(0.90f * ws, 1.14f, -2.09f, 0.018f, 0.11f, 0.21f)
            }
            1 -> { // Stradale sleek integrated ducktail lip
                trimMb.addRotatedBox(0f, 0.92f, -2.12f, 0.84f * ws, 0.04f, 0.12f, 0f, -0.45f, 0f, 3f, 1f)
            }
            2 -> { // Obsidian Hypercar dual-blade aero wing
                trimMb.addBox(-0.48f * ws, 1.03f, -1.98f, 0.03f, 0.20f, 0.16f)
                trimMb.addBox(0.48f * ws, 1.03f, -1.98f, 0.03f, 0.20f, 0.16f)
                trimMb.addRotatedBox(0f, 1.19f, -2.05f, 0.96f * ws, 0.022f, 0.16f, 0f, -0.16f, 0f, 3f, 1f)
                trimMb.addRotatedBox(0f, 1.25f, -2.12f, 0.96f * ws, 0.018f, 0.09f, 0f, -0.26f, 0f, 3f, 1f)
                trimMb.addBox(-0.96f * ws, 1.18f, -2.08f, 0.018f, 0.15f, 0.24f)
                trimMb.addBox(0.96f * ws, 1.18f, -2.08f, 0.018f, 0.15f, 0.24f)
            }
            else -> { // Solaris widebody drift wing
                trimMb.addBox(-0.56f * ws, 0.96f, -2.04f, 0.028f, 0.14f, 0.12f)
                trimMb.addBox(0.56f * ws, 0.96f, -2.04f, 0.028f, 0.14f, 0.12f)
                trimMb.addRotatedBox(0f, 1.09f, -2.10f, 0.98f * ws, 0.03f, 0.19f, 0f, -0.10f, 0f, 3f, 1f)
                trimMb.addBox(-0.98f * ws, 1.08f, -2.10f, 0.02f, 0.13f, 0.22f)
                trimMb.addBox(0.98f * ws, 1.08f, -2.10f, 0.02f, 0.13f, 0.22f)
            }
        }

        // --- LED HEADLIGHTS & TAILLIGHT BAR ---
        val hlMb = MeshBuilder(120)
        hlMb.addRotatedBox(-0.62f * ws, 0.49f, 2.09f, 0.20f, 0.036f, 0.11f, -0.28f, 0.22f, -0.12f)
        hlMb.addRotatedBox(0.62f * ws, 0.49f, 2.09f, 0.20f, 0.036f, 0.11f, 0.28f, 0.22f, 0.12f)
        // Lower LED DRL accents
        hlMb.addRotatedBox(-0.65f * ws, 0.30f, 2.21f, 0.15f, 0.018f, 0.06f, -0.22f, 0f, 0f)
        hlMb.addRotatedBox(0.65f * ws, 0.30f, 2.21f, 0.15f, 0.018f, 0.06f, 0.22f, 0f, 0f)

        val tlMb = MeshBuilder(120)
        // Dramatic full-width sculpted crimson LED tailbar
        tlMb.addBox(0f, 0.72f, -2.23f, 0.78f * ws, 0.028f, 0.055f)
        tlMb.addBox(-0.66f * ws, 0.67f, -2.21f, 0.18f, 0.042f, 0.065f)
        tlMb.addBox(0.66f * ws, 0.67f, -2.21f, 0.18f, 0.042f, 0.065f)
        // Center high-mount stop lamp strip
        tlMb.addBox(0f, 0.99f, -1.98f, 0.22f, 0.015f, 0.04f)

        // --- ROUNDED TORUS WHEEL TIRE + 5-TWIN-SPOKE ALLOY RIM + BRAKE CALIPER ---
        val tireMb = MeshBuilder(800)
        buildTorusTire(tireMb, radius = 0.355f, width = 0.27f, radialSegs = 22, profileSegs = 10)
        tireMb.recomputeSmoothNormals()

        val rimMb = MeshBuilder(600)
        buildAlloyRim(rimMb, outerR = 0.245f, width = 0.23f, spokes = 5)

        val caliperMb = MeshBuilder(120)
        caliperMb.addBox(0f, 0.06f, -0.155f, 0.11f, 0.075f, 0.065f)

        return CarMeshGroup(
            body = bodyMb.build(),
            glass = glassMb.build(),
            trim = trimMb.build(),
            headlights = hlMb.build(),
            taillights = tlMb.build(),
            wheelTire = tireMb.build(),
            wheelRim = rimMb.build(),
            caliper = caliperMb.build()
        )
    }

    /** Builds a clean lightweight traffic vehicle (sedan or SUV) with rounded smooth normals */
    fun buildTrafficCar(isSuv: Boolean): CarMeshGroup {
        val ws = if (isSuv) 1.02f else 0.96f
        val roofY = if (isSuv) 1.62f else 1.38f
        val beltY = if (isSuv) 1.02f else 0.84f
        val backZ = if (isSuv) -2.18f else -2.10f

        val bodyMb = MeshBuilder(600)
        // Lower body sculpted slab
        bodyMb.addBox(0f, beltY * 0.56f + 0.14f, 0f, 0.92f * ws, beltY * 0.44f, 2.15f)
        // Smooth rounded cabin upper greenhouse
        val cabinStations = if (isSuv) {
            arrayOf(
                Station(-2.08f, beltY - 0.05f, beltY + 0.10f, roofY - 0.08f, 0.86f * ws, 0.82f * ws, 0.68f * ws, 0.05f),
                Station(-1.40f, beltY - 0.05f, beltY + 0.12f, roofY, 0.88f * ws, 0.84f * ws, 0.70f * ws, 0.06f),
                Station(0.25f, beltY - 0.05f, beltY + 0.12f, roofY, 0.88f * ws, 0.84f * ws, 0.70f * ws, 0.06f),
                Station(0.95f, beltY - 0.05f, beltY + 0.06f, beltY + 0.09f, 0.88f * ws, 0.85f * ws, 0.74f * ws, 0.03f)
            )
        } else {
            arrayOf(
                Station(-1.60f, beltY - 0.04f, beltY + 0.04f, beltY + 0.08f, 0.86f * ws, 0.83f * ws, 0.72f * ws, 0.04f),
                Station(-0.92f, beltY - 0.04f, beltY + 0.10f, roofY - 0.02f, 0.86f * ws, 0.80f * ws, 0.64f * ws, 0.06f),
                Station(0.18f, beltY - 0.04f, beltY + 0.10f, roofY, 0.86f * ws, 0.80f * ws, 0.64f * ws, 0.06f),
                Station(0.88f, beltY - 0.04f, beltY + 0.04f, beltY + 0.08f, 0.87f * ws, 0.84f * ws, 0.72f * ws, 0.03f)
            )
        }
        val ringN = 12
        val rings = cabinStations.map { s ->
            IntArray(ringN) { ri ->
                val a = (ri.toFloat() / ringN) * 2f * PI.toFloat()
                val sx = sin(a); val cy = cos(a)
                val x = if (cy >= 0f) sx * Math3D.lerp(s.wBelt, s.wTop, cy) else sx * Math3D.lerp(s.wBelt, s.wBot, -cy)
                val y = if (cy >= 0f) Math3D.lerp(s.beltY, s.topY, cy) else Math3D.lerp(s.beltY, s.botY, -cy)
                bodyMb.addVertex(x, y, s.z, 0f, 1f, 0f, 0.5f, 0.5f)
            }
        }
        for (i in 0 until rings.size - 1) {
            for (r in 0 until ringN) {
                val rn = (r + 1) % ringN
                bodyMb.addQuad(rings[i][r], rings[i + 1][r], rings[i + 1][rn], rings[i][rn])
            }
        }
        bodyMb.recomputeSmoothNormals()

        val glassMb = MeshBuilder(120)
        glassMb.addBox(0f, (beltY + roofY) * 0.5f + 0.02f, -0.35f, 0.77f * ws, (roofY - beltY) * 0.34f, if (isSuv) 1.32f else 0.96f)

        val trimMb = MeshBuilder(120)
        trimMb.addBox(0f, 0.25f, 2.16f, 0.75f * ws, 0.11f, 0.08f)
        trimMb.addBox(0f, 0.26f, backZ, 0.78f * ws, 0.12f, 0.08f)

        val hlMb = MeshBuilder(64)
        hlMb.addBox(-0.62f * ws, 0.66f, 2.16f, 0.18f, 0.07f, 0.05f)
        hlMb.addBox(0.62f * ws, 0.66f, 2.16f, 0.18f, 0.07f, 0.05f)

        val tlMb = MeshBuilder(64)
        tlMb.addBox(-0.62f * ws, 0.74f, backZ + 0.02f, 0.20f, 0.065f, 0.05f)
        tlMb.addBox(0.62f * ws, 0.74f, backZ + 0.02f, 0.20f, 0.065f, 0.05f)

        val tireMb = MeshBuilder(360)
        buildTorusTire(tireMb, radius = if (isSuv) 0.40f else 0.34f, width = 0.24f, radialSegs = 14, profileSegs = 8)
        tireMb.recomputeSmoothNormals()

        val rimMb = MeshBuilder(240)
        buildAlloyRim(rimMb, outerR = if (isSuv) 0.25f else 0.22f, width = 0.20f, spokes = 5)

        val calMb = MeshBuilder(32)
        calMb.addBox(0f, 0.04f, -0.12f, 0.09f, 0.06f, 0.05f)

        return CarMeshGroup(
            body = bodyMb.build(),
            glass = glassMb.build(),
            trim = trimMb.build(),
            headlights = hlMb.build(),
            taillights = tlMb.build(),
            wheelTire = tireMb.build(),
            wheelRim = rimMb.build(),
            caliper = calMb.build()
        )
    }

    private fun addCurvedGlassStrip(
        mb: MeshBuilder,
        z0: Float, y0: Float, w0: Float,
        z1: Float, y1: Float, w1: Float,
        archDrop0: Float, archDrop1: Float, segments: Int
    ) {
        val row0 = IntArray(segments + 1)
        val row1 = IntArray(segments + 1)
        for (i in 0..segments) {
            val u = i.toFloat() / segments
            val s = u * 2f - 1f // -1..1
            val curve = s * s
            val zOff0 = -curve * archDrop0 * 1.4f
            val zOff1 = -curve * archDrop1 * 1.4f
            row0[i] = mb.addVertex(s * w0, y0 - curve * archDrop0, z0 + zOff0, 0f, 0.6f, 0.8f, u, 0f)
            row1[i] = mb.addVertex(s * w1, y1 - curve * archDrop1, z1 + zOff1, 0f, 0.6f, 0.8f, u, 1f)
        }
        for (i in 0 until segments) {
            mb.addQuad(row0[i], row1[i], row1[i + 1], row0[i + 1])
        }
    }

    private fun addSideGlass(mb: MeshBuilder, side: Float, ws: Float) {
        val xTop = side * 0.64f * ws
        val xBot = side * 0.84f * ws
        val a = mb.addVertex(xBot, 0.81f, 0.72f, side, 0.3f, 0f, 0f, 0f)
        val b = mb.addVertex(xBot, 0.83f, -0.15f, side, 0.3f, 0f, 0.5f, 0f)
        val c = mb.addVertex(xBot * 0.99f, 0.88f, -0.96f, side, 0.3f, 0f, 1f, 0f)
        val d = mb.addVertex(xTop, 1.15f, 0.28f, side, 0.5f, 0f, 0.2f, 1f)
        val e = mb.addVertex(xTop, 1.19f, -0.22f, side, 0.5f, 0f, 0.55f, 1f)
        val f = mb.addVertex(xTop * 0.96f, 1.07f, -0.92f, side, 0.5f, 0f, 0.95f, 1f)
        if (side > 0f) {
            mb.addQuad(a, d, e, b)
            mb.addQuad(b, e, f, c)
        } else {
            mb.addQuad(a, b, e, d)
            mb.addQuad(b, c, f, e)
        }
    }

    private fun buildTorusTire(mb: MeshBuilder, radius: Float, width: Float, radialSegs: Int, profileSegs: Int) {
        val innerR = radius * 0.66f
        val hw = width * 0.5f
        val grid = Array(radialSegs) { IntArray(profileSegs) }
        for (i in 0 until radialSegs) {
            val theta = (i.toFloat() / radialSegs) * 2f * PI.toFloat()
            val ct = cos(theta); val st = sin(theta)
            for (j in 0 until profileSegs) {
                val phi = (j.toFloat() / profileSegs) * 2f * PI.toFloat()
                // Rounded rectangular tire cross-section for chunky realistic sidewalls
                val cp = cos(phi)
                val sp = sin(phi)
                val x = sp.signPow(0.65f) * hw
                val r = Math3D.lerp(innerR, radius, (cp.signPow(0.55f) * 0.5f + 0.5f))
                grid[i][j] = mb.addVertex(x, r * ct, r * st, 0f, ct, st, i.toFloat() / radialSegs, j.toFloat() / profileSegs)
            }
        }
        for (i in 0 until radialSegs) {
            val inx = (i + 1) % radialSegs
            for (j in 0 until profileSegs) {
                val jnx = (j + 1) % profileSegs
                mb.addQuad(grid[i][j], grid[inx][j], grid[inx][jnx], grid[i][jnx])
            }
        }
    }

    private fun Float.signPow(p: Float): Float =
        if (this >= 0f) this.pow(p) else -((-this).pow(p))

    private fun buildAlloyRim(mb: MeshBuilder, outerR: Float, width: Float, spokes: Int) {
        val hw = width * 0.44f
        // Central hub cap
        mb.addBox(0f, 0f, 0f, hw, 0.055f, 0.055f)
        // Outer barrel ring segments
        val ringSegs = 14
        for (i in 0 until ringSegs) {
            val a0 = (i.toFloat() / ringSegs) * 2f * PI.toFloat()
            val a1 = ((i + 0.5f) / ringSegs) * 2f * PI.toFloat()
            val y = cos(a1) * (outerR - 0.015f)
            val z = sin(a1) * (outerR - 0.015f)
            mb.addRotatedBox(0f, y, z, hw, 0.018f, outerR * (PI.toFloat() / ringSegs) * 1.15f, 0f, a0, 0f)
        }
        // Twin spokes per branch (5 twin-spoke exotic supercar design!)
        for (i in 0 until spokes) {
            val baseA = (i.toFloat() / spokes) * 2f * PI.toFloat()
            for (offset in floatArrayOf(-0.11f, 0.11f)) {
                val a = baseA + offset
                val midR = outerR * 0.52f
                val cy = cos(a) * midR
                val cz = sin(a) * midR
                // Angle spoke outward slightly on outer face for concave supercar wheel look
                mb.addRotatedBox(hw * 0.55f, cy, cz, 0.018f, outerR * 0.46f, 0.014f, 0f, -a, 0f)
                mb.addRotatedBox(-hw * 0.55f, cy, cz, 0.018f, outerR * 0.46f, 0.014f, 0f, -a, 0f)
            }
        }
    }
}
