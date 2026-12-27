package com.example.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(var x: Float = 0f, var y: Float = 0f, var z: Float = 0f) {
    fun set(nx: Float, ny: Float, nz: Float): Vec3 {
        x = nx; y = ny; z = nz; return this
    }
    fun length(): Float = sqrt(x * x + y * y + z * z)
    fun normalize(): Vec3 {
        val len = length()
        if (len > 1e-6f) {
            val inv = 1f / len
            x *= inv; y *= inv; z *= inv
        }
        return this
    }
}

object Math3D {
    const val DEG2RAD = 0.017453292f
    const val RAD2DEG = 57.29578f

    fun clamp(v: Float, lo: Float, hi: Float): Float =
        if (v < lo) lo else if (v > hi) hi else v

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = clamp((x - edge0) / (edge1 - edge0), 0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun angleWrap(a: Float): Float {
        var r = a
        val twoPi = (Math.PI * 2.0).toFloat()
        val pi = Math.PI.toFloat()
        while (r > pi) r -= twoPi
        while (r < -pi) r += twoPi
        return r
    }

    fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * (
            (2f * p1) +
                (-p0 + p2) * t +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * t3
            )
    }

    /**
     * In-place build of a column-major 3D transform matrix from Euler XYZ + position + scale.
     */
    fun buildModelMatrix(
        out: FloatArray,
        px: Float, py: Float, pz: Float,
        yawRad: Float, pitchRad: Float, rollRad: Float,
        sx: Float = 1f, sy: Float = 1f, sz: Float = 1f
    ) {
        val cy = cos(yawRad); val syaw = sin(yawRad)
        val cx = cos(pitchRad); val sp = sin(pitchRad)
        val cz = cos(rollRad); val sr = sin(rollRad)

        // R = Ry * Rx * Rz
        val r00 = cy * cz + syaw * sp * sr
        val r01 = -cy * sr + syaw * sp * cz
        val r02 = syaw * cx

        val r10 = cx * sr
        val r11 = cx * cz
        val r12 = -sp

        val r20 = -syaw * cz + cy * sp * sr
        val r21 = syaw * sr + cy * sp * cz
        val r22 = cy * cx

        out[0] = r00 * sx; out[4] = r01 * sy; out[8] = r02 * sz; out[12] = px
        out[1] = r10 * sx; out[5] = r11 * sy; out[9] = r12 * sz; out[13] = py
        out[2] = r20 * sx; out[6] = r21 * sy; out[10] = r22 * sz; out[14] = pz
        out[3] = 0f;       out[7] = 0f;       out[11] = 0f;       out[15] = 1f
    }

    fun invertUpper3x3Transpose(m: FloatArray, out3: FloatArray) {
        val a00 = m[0]; val a01 = m[4]; val a02 = m[8]
        val a10 = m[1]; val a11 = m[5]; val a12 = m[9]
        val a20 = m[2]; val a21 = m[6]; val a22 = m[10]

        val c00 = a11 * a22 - a12 * a21
        val c01 = -(a10 * a22 - a12 * a20)
        val c02 = a10 * a21 - a11 * a20

        val det = a00 * c00 + a01 * c01 + a02 * c02
        if (abs(det) < 1e-8f) {
            out3[0] = 1f; out3[1] = 0f; out3[2] = 0f
            out3[3] = 0f; out3[4] = 1f; out3[5] = 0f
            out3[6] = 0f; out3[7] = 0f; out3[8] = 1f
            return
        }
        val inv = 1f / det
        // Column-major transpose of inverse = cofactor / det (column-major)
        out3[0] = c00 * inv
        out3[1] = c01 * inv
        out3[2] = c02 * inv

        out3[3] = -(a01 * a22 - a02 * a21) * inv
        out3[4] = (a00 * a22 - a02 * a20) * inv
        out3[5] = -(a00 * a21 - a01 * a20) * inv

        out3[6] = (a01 * a12 - a02 * a11) * inv
        out3[7] = -(a00 * a12 - a02 * a10) * inv
        out3[8] = (a00 * a11 - a01 * a10) * inv
    }

    /** Fast deterministic hash in [0, 1) */
    fun hash(n: Int): Float {
        var x = (n xor 61) xor (n ushr 16)
        x += (x shl 3)
        x = x xor (x ushr 4)
        x *= 0x27d4eb2d
        x = x xor (x ushr 15)
        return (x and 0x7fffffff) / 2147483647f
    }

    fun valueNoise2D(x: Float, y: Float): Float {
        val xi = kotlin.math.floor(x).toInt()
        val yi = kotlin.math.floor(y).toInt()
        val fx = x - xi
        val fy = y - yi
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)
        val a = hash(xi * 374761393 + yi * 668265263)
        val b = hash((xi + 1) * 374761393 + yi * 668265263)
        val c = hash(xi * 374761393 + (yi + 1) * 668265263)
        val d = hash((xi + 1) * 374761393 + (yi + 1) * 668265263)
        return lerp(lerp(a, b, ux), lerp(c, d, ux), uy)
    }

    fun fbm2D(x: Float, y: Float, octaves: Int = 3): Float {
        var sum = 0f
        var amp = 0.5f
        var freq = 1f
        var norm = 0f
        for (i in 0 until octaves) {
            sum += valueNoise2D(x * freq, y * freq) * amp
            norm += amp
            amp *= 0.5f
            freq *= 2.03f
        }
        return sum / norm
    }
}
