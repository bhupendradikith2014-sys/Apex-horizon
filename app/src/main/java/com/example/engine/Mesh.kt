package com.example.engine

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.sqrt

/**
 * Interleaved static vertex buffer:
 * [px, py, pz, nx, ny, nz, u, v] (8 floats = 32 bytes per vertex)
 */
class GpuMesh(
    val vboId: Int,
    val iboId: Int,
    val indexCount: Int
) {
    fun draw(posLoc: Int, normLoc: Int, uvLoc: Int) {
        if (indexCount <= 0 || vboId == 0 || iboId == 0) return
        val stride = 32
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, stride, 0)
        if (normLoc >= 0) {
            GLES20.glEnableVertexAttribArray(normLoc)
            GLES20.glVertexAttribPointer(normLoc, 3, GLES20.GL_FLOAT, false, stride, 12)
        }
        if (uvLoc >= 0) {
            GLES20.glEnableVertexAttribArray(uvLoc)
            GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, stride, 24)
        }
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, iboId)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
    }

    fun delete() {
        val bufs = intArrayOf(vboId, iboId)
        GLES20.glDeleteBuffers(2, bufs, 0)
    }
}

class MeshBuilder(initialCap: Int = 512) {
    private val pos = FloatArrayList(initialCap * 3)
    private val norm = FloatArrayList(initialCap * 3)
    private val uv = FloatArrayList(initialCap * 2)
    private val idx = ShortArrayList(initialCap * 3)

    val vertexCount: Int get() = pos.size / 3

    fun addVertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float): Int {
        val id = pos.size / 3
        pos.add(x); pos.add(y); pos.add(z)
        norm.add(nx); norm.add(ny); norm.add(nz)
        uv.add(u); uv.add(v)
        return id
    }

    fun addTri(a: Int, b: Int, c: Int) {
        idx.add(a.toShort())
        idx.add(b.toShort())
        idx.add(c.toShort())
    }

    fun addQuad(a: Int, b: Int, c: Int, d: Int) {
        addTri(a, b, c)
        addTri(a, c, d)
    }

    fun addBox(
        cx: Float, cy: Float, cz: Float,
        hx: Float, hy: Float, hz: Float,
        uvScaleX: Float = 1f, uvScaleY: Float = 1f,
        uvScaleZ: Float = 1f
    ) {
        // +Z front
        face(
            cx - hx, cy - hy, cz + hz, cx + hx, cy - hy, cz + hz,
            cx + hx, cy + hy, cz + hz, cx - hx, cy + hy, cz + hz,
            0f, 0f, 1f, uvScaleX, uvScaleY
        )
        // -Z back
        face(
            cx + hx, cy - hy, cz - hz, cx - hx, cy - hy, cz - hz,
            cx - hx, cy + hy, cz - hz, cx + hx, cy + hy, cz - hz,
            0f, 0f, -1f, uvScaleX, uvScaleY
        )
        // +X right
        face(
            cx + hx, cy - hy, cz + hz, cx + hx, cy - hy, cz - hz,
            cx + hx, cy + hy, cz - hz, cx + hx, cy + hy, cz + hz,
            1f, 0f, 0f, uvScaleZ, uvScaleY
        )
        // -X left
        face(
            cx - hx, cy - hy, cz - hz, cx - hx, cy - hy, cz + hz,
            cx - hx, cy + hy, cz + hz, cx - hx, cy + hy, cz - hz,
            -1f, 0f, 0f, uvScaleZ, uvScaleY
        )
        // +Y top
        face(
            cx - hx, cy + hy, cz + hz, cx + hx, cy + hy, cz + hz,
            cx + hx, cy + hy, cz - hz, cx - hx, cy + hy, cz - hz,
            0f, 1f, 0f, uvScaleX, uvScaleZ
        )
        // -Y bottom
        face(
            cx - hx, cy - hy, cz - hz, cx + hx, cy - hy, cz - hz,
            cx + hx, cy - hy, cz + hz, cx - hx, cy - hy, cz + hz,
            0f, -1f, 0f, uvScaleX, uvScaleZ
        )
    }

    fun addRotatedBox(
        cx: Float, cy: Float, cz: Float,
        hx: Float, hy: Float, hz: Float,
        yawRad: Float, pitchRad: Float = 0f, rollRad: Float = 0f,
        uvScaleX: Float = 1f, uvScaleY: Float = 1f
    ) {
        val m = FloatArray(16)
        Math3D.buildModelMatrix(m, cx, cy, cz, yawRad, pitchRad, rollRad)
        val corners = arrayOf(
            floatArrayOf(-hx, -hy, hz), floatArrayOf(hx, -hy, hz), floatArrayOf(hx, hy, hz), floatArrayOf(-hx, hy, hz),
            floatArrayOf(hx, -hy, -hz), floatArrayOf(-hx, -hy, -hz), floatArrayOf(-hx, hy, -hz), floatArrayOf(hx, hy, -hz)
        )
        fun tx(p: FloatArray): FloatArray = floatArrayOf(
            m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12],
            m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13],
            m[2] * p[0] + m[6] * p[1] + m[10] * p[2] + m[14]
        )
        fun tn(nx: Float, ny: Float, nz: Float): FloatArray {
            val rx = m[0] * nx + m[4] * ny + m[8] * nz
            val ry = m[1] * nx + m[5] * ny + m[9] * nz
            val rz = m[2] * nx + m[6] * ny + m[10] * nz
            val l = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-6f)
            return floatArrayOf(rx / l, ry / l, rz / l)
        }
        val t = corners.map { tx(it) }
        fun f(a: Int, b: Int, c: Int, d: Int, nx: Float, ny: Float, nz: Float) {
            val n = tn(nx, ny, nz)
            face(t[a][0], t[a][1], t[a][2], t[b][0], t[b][1], t[b][2], t[c][0], t[c][1], t[c][2], t[d][0], t[d][1], t[d][2], n[0], n[1], n[2], uvScaleX, uvScaleY)
        }
        f(0, 1, 2, 3, 0f, 0f, 1f)
        f(4, 5, 6, 7, 0f, 0f, -1f)
        f(1, 4, 7, 2, 1f, 0f, 0f)
        f(5, 0, 3, 6, -1f, 0f, 0f)
        f(3, 2, 7, 6, 0f, 1f, 0f)
        f(5, 4, 1, 0, 0f, -1f, 0f)
    }

    private fun face(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        nx: Float, ny: Float, nz: Float,
        uMax: Float, vMax: Float
    ) {
        val a = addVertex(x0, y0, z0, nx, ny, nz, 0f, vMax)
        val b = addVertex(x1, y1, z1, nx, ny, nz, uMax, vMax)
        val c = addVertex(x2, y2, z2, nx, ny, nz, uMax, 0f)
        val d = addVertex(x3, y3, z3, nx, ny, nz, 0f, 0f)
        addQuad(a, b, c, d)
    }

    /** Area-weighted smooth normal recomputation across all indexed triangles */
    fun recomputeSmoothNormals() {
        val nCount = pos.size
        for (i in 0 until nCount) norm.data[i] = 0f

        var i = 0
        while (i < idx.size) {
            val i0 = (idx.data[i].toInt() and 0xFFFF) * 3
            val i1 = (idx.data[i + 1].toInt() and 0xFFFF) * 3
            val i2 = (idx.data[i + 2].toInt() and 0xFFFF) * 3

            val ax = pos.data[i1] - pos.data[i0]
            val ay = pos.data[i1 + 1] - pos.data[i0 + 1]
            val az = pos.data[i1 + 2] - pos.data[i0 + 2]

            val bx = pos.data[i2] - pos.data[i0]
            val by = pos.data[i2 + 1] - pos.data[i0 + 1]
            val bz = pos.data[i2 + 2] - pos.data[i0 + 2]

            val nx = ay * bz - az * by
            val ny = az * bx - ax * bz
            val nz = ax * by - ay * bx

            norm.data[i0] += nx; norm.data[i0 + 1] += ny; norm.data[i0 + 2] += nz
            norm.data[i1] += nx; norm.data[i1 + 1] += ny; norm.data[i1 + 2] += nz
            norm.data[i2] += nx; norm.data[i2 + 1] += ny; norm.data[i2 + 2] += nz
            i += 3
        }

        var v = 0
        while (v < nCount) {
            val nx = norm.data[v]
            val ny = norm.data[v + 1]
            val nz = norm.data[v + 2]
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                val inv = 1f / len
                norm.data[v] = nx * inv
                norm.data[v + 1] = ny * inv
                norm.data[v + 2] = nz * inv
            } else {
                norm.data[v] = 0f; norm.data[v + 1] = 1f; norm.data[v + 2] = 0f
            }
            v += 3
        }
    }

    fun build(): GpuMesh {
        val vCount = vertexCount
        val iCount = idx.size
        if (vCount == 0 || iCount == 0) return GpuMesh(0, 0, 0)

        val interleaved = FloatArray(vCount * 8)
        for (i in 0 until vCount) {
            val p = i * 3
            val t = i * 2
            val o = i * 8
            interleaved[o] = pos.data[p]
            interleaved[o + 1] = pos.data[p + 1]
            interleaved[o + 2] = pos.data[p + 2]
            interleaved[o + 3] = norm.data[p]
            interleaved[o + 4] = norm.data[p + 1]
            interleaved[o + 5] = norm.data[p + 2]
            interleaved[o + 6] = uv.data[t]
            interleaved[o + 7] = uv.data[t + 1]
        }

        val vboBuf: FloatBuffer = ByteBuffer.allocateDirect(interleaved.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        vboBuf.put(interleaved).position(0)

        val iboBuf: ShortBuffer = ByteBuffer.allocateDirect(iCount * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer()
        iboBuf.put(idx.data, 0, iCount).position(0)

        val bufs = IntArray(2)
        GLES20.glGenBuffers(2, bufs, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, bufs[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, interleaved.size * 4, vboBuf, GLES20.GL_STATIC_DRAW)

        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, bufs[1])
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, iCount * 2, iboBuf, GLES20.GL_STATIC_DRAW)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)

        return GpuMesh(bufs[0], bufs[1], iCount)
    }

    fun canAccept(extraVerts: Int): Boolean = vertexCount + extraVerts < 64000
}

class FloatArrayList(cap: Int) {
    var data = FloatArray(cap.coerceAtLeast(16))
    var size = 0
    fun add(v: Float) {
        if (size == data.size) {
            data = data.copyOf(data.size * 2)
        }
        data[size++] = v
    }
}

class ShortArrayList(cap: Int) {
    var data = ShortArray(cap.coerceAtLeast(16))
    var size = 0
    fun add(v: Short) {
        if (size == data.size) {
            data = data.copyOf(data.size * 2)
        }
        data[size++] = v
    }
}
