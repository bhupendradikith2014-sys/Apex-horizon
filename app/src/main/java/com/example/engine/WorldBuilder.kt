package com.example.engine

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class WorldMeshes(
    val road: GpuMesh,
    val curbsRed: GpuMesh,
    val curbsWhite: GpuMesh,
    val guardrails: GpuMesh,
    val terrain: GpuMesh,
    val water: GpuMesh,
    val buildings: GpuMesh,
    val trunks: GpuMesh,
    val foliage: GpuMesh,
    val lampPosts: GpuMesh,
    val lampBulbs: GpuMesh,
    val signs: GpuMesh,
    val bridgeStruct: GpuMesh,
    val startArch: GpuMesh,
    val skyDome: GpuMesh,
    val contactBlob: GpuMesh
) {
    fun delete() {
        road.delete()
        curbsRed.delete()
        curbsWhite.delete()
        guardrails.delete()
        terrain.delete()
        water.delete()
        buildings.delete()
        trunks.delete()
        foliage.delete()
        lampPosts.delete()
        lampBulbs.delete()
        signs.delete()
        bridgeStruct.delete()
        startArch.delete()
        skyDome.delete()
        contactBlob.delete()
    }
}

object WorldBuilder {

    fun build(map: WorldMap): WorldMeshes {
        return WorldMeshes(
            road = buildRoad(map),
            curbsRed = buildCurbs(map, red = true),
            curbsWhite = buildCurbs(map, red = false),
            guardrails = buildGuardrails(map),
            terrain = buildTerrain(map),
            water = buildWater(),
            buildings = buildBuildings(map),
            trunks = buildTrunks(map),
            foliage = buildFoliage(map),
            lampPosts = buildLampPosts(map),
            lampBulbs = buildLampBulbs(map),
            signs = buildSigns(map),
            bridgeStruct = buildBridgeStruct(map),
            startArch = buildStartArch(map),
            skyDome = buildSkyDome(),
            contactBlob = buildContactBlob()
        )
    }

    private fun buildRoad(map: WorldMap): GpuMesh {
        val mb = MeshBuilder(2400)
        val n = map.roadSamples.size
        val leftVerts = IntArray(n + 1)
        val rightVerts = IntArray(n + 1)
        var vAcc = 0f

        for (i in 0..n) {
            val rs = map.roadSamples[i % n]
            if (i > 0) {
                val p = map.roadSamples[(i - 1) % n]
                val dx = rs.x - p.x; val dy = rs.y - p.y; val dz = rs.z - p.z
                vAcc += sqrt(dx * dx + dy * dy + dz * dz) / 22f
            }
            val lx = rs.x - rs.rx * rs.halfWidth
            val ly = rs.y - rs.ry * rs.halfWidth
            val lz = rs.z - rs.rz * rs.halfWidth
            val rx = rs.x + rs.rx * rs.halfWidth
            val ry = rs.y + rs.ry * rs.halfWidth
            val rz = rs.z + rs.rz * rs.halfWidth

            // Compute road up normal
            var nx = rs.ry * rs.tz - rs.rz * rs.ty
            var ny = rs.rz * rs.tx - rs.rx * rs.tz
            var nz = rs.rx * rs.ty - rs.ry * rs.tx
            if (ny < 0f) { nx = -nx; ny = -ny; nz = -nz }
            val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            nx /= nl; ny /= nl; nz /= nl

            leftVerts[i] = mb.addVertex(lx, ly, lz, nx, ny, nz, 0f, vAcc)
            rightVerts[i] = mb.addVertex(rx, ry, rz, nx, ny, nz, 1f, vAcc)
        }
        for (i in 0 until n) {
            mb.addQuad(leftVerts[i], rightVerts[i], rightVerts[i + 1], leftVerts[i + 1])
        }
        return mb.build()
    }

    private fun buildCurbs(map: WorldMap, red: Boolean): GpuMesh {
        val mb = MeshBuilder(1200)
        val n = map.roadSamples.size
        for (i in 0 until n) {
            val isRedSeg = (i % 2 == 0)
            if (isRedSeg != red) continue
            val a = map.roadSamples[i]
            val b = map.roadSamples[(i + 1) % n]
            for (side in floatArrayOf(-1f, 1f)) {
                val wInA = a.halfWidth
                val wOutA = a.halfWidth + 1.1f
                val wInB = b.halfWidth
                val wOutB = b.halfWidth + 1.1f
                val lift = if (a.hasCurb || b.hasCurb) 0.14f else 0.05f

                val ax0 = a.x + a.rx * side * wInA
                val ay0 = a.y + a.ry * side * wInA + 0.01f
                val az0 = a.z + a.rz * side * wInA
                val ax1 = a.x + a.rx * side * wOutA
                val ay1 = a.y + a.ry * side * wOutA + lift
                val az1 = a.z + a.rz * side * wOutA

                val bx0 = b.x + b.rx * side * wInB
                val by0 = b.y + b.ry * side * wInB + 0.01f
                val bz0 = b.z + b.rz * side * wInB
                val bx1 = b.x + b.rx * side * wOutB
                val by1 = b.y + b.ry * side * wOutB + lift
                val bz1 = b.z + b.rz * side * wOutB

                val v0 = mb.addVertex(ax0, ay0, az0, 0f, 1f, 0f, 0f, 0f)
                val v1 = mb.addVertex(ax1, ay1, az1, 0f, 1f, 0f, 1f, 0f)
                val v2 = mb.addVertex(bx1, by1, bz1, 0f, 1f, 0f, 1f, 1f)
                val v3 = mb.addVertex(bx0, by0, bz0, 0f, 1f, 0f, 0f, 1f)
                if (side > 0f) mb.addQuad(v0, v1, v2, v3) else mb.addQuad(v0, v3, v2, v1)
            }
        }
        return mb.build()
    }

    private fun buildGuardrails(map: WorldMap): GpuMesh {
        val mb = MeshBuilder(3600)
        val n = map.roadSamples.size
        for (i in 0 until n) {
            val a = map.roadSamples[i]
            val b = map.roadSamples[(i + 1) % n]
            val mx = (a.x + b.x) * 0.5f
            val my = (a.y + b.y) * 0.5f
            val mz = (a.z + b.z) * 0.5f
            val dx = b.x - a.x; val dz = b.z - a.z
            val segLen = sqrt(dx * dx + dz * dz) * 0.52f
            val yaw = atan2(dx, dz)
            val pitch = -atan2(b.y - a.y, sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f))
            val dist = a.halfWidth + 1.8f

            for (side in floatArrayOf(-1f, 1f)) {
                val railX = mx + a.rx * side * dist
                val railY = my + a.ry * side * dist + 0.62f
                val railZ = mz + a.rz * side * dist
                if (mb.canAccept(48)) {
                    mb.addRotatedBox(railX, railY, railZ, 0.14f, 0.19f, segLen, yaw, pitch, 0f)
                    if (i % 2 == 0) {
                        val px = a.x + a.rx * side * (dist + 0.08f)
                        val py = a.y + a.ry * side * dist + 0.35f
                        val pz = a.z + a.rz * side * (dist + 0.08f)
                        mb.addBox(px, py, pz, 0.09f, 0.42f, 0.09f)
                    }
                }
            }
        }
        return mb.build()
    }

    private fun buildTerrain(map: WorldMap): GpuMesh {
        val mb = MeshBuilder(6400)
        val gridN = 64
        val minX = -380f; val maxX = 620f
        val minZ = -520f; val maxZ = 480f
        val stepX = (maxX - minX) / gridN
        val stepZ = (maxZ - minZ) / gridN

        val verts = Array(gridN + 1) { IntArray(gridN + 1) }
        for (gz in 0..gridN) {
            val z = minZ + gz * stepZ
            for (gx in 0..gridN) {
                val x = minX + gx * stepX
                val y = map.sampleTerrainHeight(x, z)
                verts[gz][gx] = mb.addVertex(x, y, z, 0f, 1f, 0f, gx * 0.45f, gz * 0.45f)
            }
        }
        for (gz in 0 until gridN) {
            for (gx in 0 until gridN) {
                mb.addQuad(verts[gz][gx], verts[gz + 1][gx], verts[gz + 1][gx + 1], verts[gz][gx + 1])
            }
        }
        mb.recomputeSmoothNormals()
        return mb.build()
    }

    private fun buildWater(): GpuMesh {
        val mb = MeshBuilder(16)
        val y = -3.8f
        val a = mb.addVertex(60f, y, 40f, 0f, 1f, 0f, 0f, 0f)
        val b = mb.addVertex(60f, y, 520f, 0f, 1f, 0f, 0f, 12f)
        val c = mb.addVertex(620f, y, 520f, 0f, 1f, 0f, 12f, 12f)
        val d = mb.addVertex(620f, y, 40f, 0f, 1f, 0f, 12f, 0f)
        mb.addQuad(a, b, c, d)
        return mb.build()
    }

    private fun buildBuildings(map: WorldMap): GpuMesh {
        val mb = MeshBuilder(4200)
        for (bd in map.buildings) {
            if (!mb.canAccept(60)) break
            val uvX = (bd.w / 14f).coerceAtLeast(1f)
            val uvY = (bd.h / 24f).coerceAtLeast(1f)
            // Main tower
            mb.addRotatedBox(bd.x, bd.y + bd.h * 0.5f, bd.z, bd.w * 0.5f, bd.h * 0.5f, bd.d * 0.5f, bd.yaw, 0f, 0f, uvX, uvY)
            // Architectural penthouse / crown step
            if (bd.h > 46f) {
                mb.addRotatedBox(bd.x, bd.y + bd.h + 4.5f, bd.z, bd.w * 0.34f, 4.5f, bd.d * 0.34f, bd.yaw, 0f, 0f, 1f, 0.5f)
            }
        }
        return mb.build()
    }

    private fun buildTrunks(map: WorldMap): GpuMesh {
        val mb = MeshBuilder(1800)
        for (t in map.trees) {
            if (!mb.canAccept(24)) break
            val h = (if (t.isPine) 4.2f else 3.2f) * t.scale
            val r = 0.28f * t.scale
            mb.addBox(t.x, t.y + h * 0.5f, t.z, r, h * 0.5f, r)
        }
        return mb.build()
    }

    private fun buildFoliage(map: WorldMap): GpuMesh {
        val mb = MeshBuilder(6400)
        for (t in map.trees) {
            if (!mb.canAccept(60)) break
            if (t.isPine) {
                // Multi-tiered alpine conifer cones
                addCone(mb, t.x, t.y + 3.0f * t.scale, t.z, 2.7f * t.scale, 4.8f * t.scale, 6)
                addCone(mb, t.x, t.y + 6.0f * t.scale, t.z, 2.1f * t.scale, 4.2f * t.scale, 6)
                addCone(mb, t.x, t.y + 8.6f * t.scale, t.z, 1.4f * t.scale, 3.2f * t.scale, 6)
            } else {
                // City boulevard lush layered canopy
                addCone(mb, t.x, t.y + 2.8f * t.scale, t.z, 2.4f * t.scale, 2.4f * t.scale, 7)
                addCone(mb, t.x, t.y + 4.3f * t.scale, t.z, 1.8f * t.scale, 2.0f * t.scale, 7)
            }
        }
        mb.recomputeSmoothNormals()
        return mb.build()
    }

    private fun addCone(mb: MeshBuilder, cx: Float, baseY: Float, cz: Float, r: Float, h: Float, segs: Int) {
        val apex = mb.addVertex(cx, baseY + h, cz, 0f, 1f, 0f, 0.5f, 1f)
        val ring = IntArray(segs)
        for (i in 0 until segs) {
            val a = (i.toFloat() / segs) * 2f * PI.toFloat()
            ring[i] = mb.addVertex(cx + cos(a) * r, baseY, cz + sin(a) * r, cos(a), 0.35f, sin(a), i.toFloat() / segs, 0f)
        }
        for (i in 0 until segs) {
            val ni = (i + 1) % segs
            mb.addTri(ring[i], ring[ni], apex)
        }
    }

    private fun buildLampPosts(map: WorldMap): GpuMesh {
        val mb = MeshBuilder(1800)
        for (l in map.lamps) {
            if (!mb.canAccept(50)) break
            mb.addBox(l.x, l.y + 4.5f, l.z, 0.14f, 4.5f, 0.14f)
            mb.addRotatedBox(l.x, l.y + 9.0f, l.z, 1.25f, 0.12f, 0.16f, l.yaw)
        }
        return mb.build()
    }

    private fun buildLampBulbs(map: WorldMap): GpuMesh {
        val mb = MeshBuilder(900)
        for (l in map.lamps) {
            if (!mb.canAccept(24)) break
            mb.addRotatedBox(l.x, l.y + 8.82f, l.z, 0.72f, 0.08f, 0.22f, l.yaw)
        }
        return mb.build()
    }

    private fun buildSigns(map: WorldMap): GpuMesh {
        val mb = MeshBuilder(900)
        for (s in map.curveSigns) {
            if (!mb.canAccept(48)) break
            mb.addBox(s.x, s.y + 1.2f, s.z, 0.08f, 1.2f, 0.08f)
            mb.addRotatedBox(s.x, s.y + 2.2f, s.z, 0.75f, 0.55f, 0.08f, s.yaw)
        }
        return mb.build()
    }

    private fun buildBridgeStruct(map: WorldMap): GpuMesh {
        val mb = MeshBuilder(1200)
        for (p in map.bridgePylons) {
            val x = p[0]; val y = p[1]; val z = p[2]; val yaw = p[3]; val hw = p[4]
            val rx = cos(yaw); val rz = -sin(yaw)
            // Twin towering cable-stayed bridge A-pylons
            for (side in floatArrayOf(-1f, 1f)) {
                val px = x + rx * side * hw
                val pz = z + rz * side * hw
                mb.addRotatedBox(px, y + 18f, pz, 0.9f, 24f, 1.3f, yaw)
                // Support piers dipping into reflective bay water
                mb.addRotatedBox(px, y - 4.5f, pz, 1.2f, 5.5f, 1.6f, yaw)
                // Slanted stay cables
                for (k in 1..3) {
                    val off = k * 9.0f
                    mb.addRotatedBox(
                        px + sin(yaw) * off * 0.5f,
                        y + 14f - k * 2.2f,
                        pz + cos(yaw) * off * 0.5f,
                        0.08f, 0.08f, off * 0.65f,
                        yaw, 0.55f, 0f
                    )
                    mb.addRotatedBox(
                        px - sin(yaw) * off * 0.5f,
                        y + 14f - k * 2.2f,
                        pz - cos(yaw) * off * 0.5f,
                        0.08f, 0.08f, off * 0.65f,
                        yaw, -0.55f, 0f
                    )
                }
            }
            // Crossbeam connecting twin pylons overhead
            mb.addRotatedBox(x, y + 36f, z, hw + 1.0f, 1.1f, 1.1f, yaw)
        }
        return mb.build()
    }

    private fun buildStartArch(map: WorldMap): GpuMesh {
        val rs = map.startSample()
        val yaw = atan2(rs.tx, rs.tz)
        val mb = MeshBuilder(240)
        val hw = rs.halfWidth + 1.8f
        mb.addRotatedBox(rs.x - rs.rx * hw, rs.y + 4.5f, rs.z - rs.rz * hw, 0.65f, 4.5f, 0.65f, yaw)
        mb.addRotatedBox(rs.x + rs.rx * hw, rs.y + 4.5f, rs.z + rs.rz * hw, 0.65f, 4.5f, 0.65f, yaw)
        mb.addRotatedBox(rs.x, rs.y + 8.6f, rs.z, hw + 1.0f, 0.85f, 1.1f, yaw)
        return mb.build()
    }

    private fun buildSkyDome(): GpuMesh {
        val mb = MeshBuilder(1200)
        val stacks = 16
        val slices = 28
        val radius = 780f
        val grid = Array(stacks + 1) { IntArray(slices + 1) }
        for (i in 0..stacks) {
            val phi = (i.toFloat() / stacks) * PI.toFloat() * 0.68f - 0.12f
            val y = sin(phi) * radius
            val r = cos(phi) * radius
            for (j in 0..slices) {
                val theta = (j.toFloat() / slices) * 2f * PI.toFloat()
                val x = cos(theta) * r
                val z = sin(theta) * r
                grid[i][j] = mb.addVertex(x, y, z, 0f, -1f, 0f, j.toFloat() / slices, i.toFloat() / stacks)
            }
        }
        // Inward facing triangles
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                mb.addQuad(grid[i][j], grid[i][j + 1], grid[i + 1][j + 1], grid[i + 1][j])
            }
        }
        return mb.build()
    }

    private fun buildContactBlob(): GpuMesh {
        val mb = MeshBuilder(8)
        val a = mb.addVertex(-1.32f, 0f, -2.55f, 0f, 1f, 0f, 0f, 0f)
        val b = mb.addVertex(1.32f, 0f, -2.55f, 0f, 1f, 0f, 1f, 0f)
        val c = mb.addVertex(1.32f, 0f, 2.55f, 0f, 1f, 0f, 1f, 1f)
        val d = mb.addVertex(-1.32f, 0f, 2.55f, 0f, 1f, 0f, 0f, 1f)
        mb.addQuad(a, d, c, b)
        return mb.build()
    }
}
