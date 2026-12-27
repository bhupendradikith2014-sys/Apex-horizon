package com.example.engine

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.random.Random

/**
 * Zero-allocation ring-buffer billboard particle system for:
 * - Tire Smoke (soft billowing translucent puffs)
 * - Dirt/Mountain Dust (warm sandy plumes off-road)
 * - Collision Sparks (fast bright golden-orange streaks)
 * - Nitro Exhaust Flames (additive electric-cyan & white-hot bursts)
 */
class ParticleSystem(private val maxCap: Int = 420) {
    private val px = FloatArray(maxCap)
    private val py = FloatArray(maxCap)
    private val pz = FloatArray(maxCap)
    private val vx = FloatArray(maxCap)
    private val vy = FloatArray(maxCap)
    private val vz = FloatArray(maxCap)
    private val life = FloatArray(maxCap)
    private val maxLife = FloatArray(maxCap)
    private val sizeStart = FloatArray(maxCap)
    private val sizeEnd = FloatArray(maxCap)
    private val cr = FloatArray(maxCap)
    private val cg = FloatArray(maxCap)
    private val cb = FloatArray(maxCap)
    private val ca = FloatArray(maxCap)
    private val gravity = FloatArray(maxCap)
    private val additive = BooleanArray(maxCap)

    private var writeCursor = 0
    private val rng = Random(42)

    // Interleaved dynamic vertex buffer: 6 verts per quad * 9 floats (x, y, z, r, g, b, a, u, v)
    private val normalVerts = FloatArray(maxCap * 6 * 9)
    private val addVerts = FloatArray(maxCap * 6 * 9)
    private val normalBuf: FloatBuffer = ByteBuffer.allocateDirect(normalVerts.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val addBuf: FloatBuffer = ByteBuffer.allocateDirect(addVerts.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    fun clear() {
        life.fill(0f)
    }

    fun emitSmoke(x: Float, y: Float, z: Float, vx0: Float, vy0: Float, vz0: Float, intensity: Float, cap: Int) {
        if (intensity <= 0.05f) return
        spawn(
            cap = cap,
            x = x + jitter(0.18f), y = y + 0.14f, z = z + jitter(0.18f),
            vx = vx0 * 0.25f + jitter(1.1f), vy = vy0 + 0.9f + rng.nextFloat() * 0.8f, vz = vz0 * 0.25f + jitter(1.1f),
            dur = 0.65f + rng.nextFloat() * 0.55f,
            s0 = 0.35f, s1 = 1.65f + intensity * 0.7f,
            r = 0.88f, g = 0.90f, b = 0.94f, a = (0.34f * intensity).coerceIn(0.08f, 0.45f),
            grav = -0.35f, isAdditive = false
        )
    }

    fun emitDust(x: Float, y: Float, z: Float, vx0: Float, vz0: Float, cap: Int) {
        spawn(
            cap = cap,
            x = x + jitter(0.24f), y = y + 0.16f, z = z + jitter(0.24f),
            vx = vx0 * 0.2f + jitter(1.4f), vy = 1.1f + rng.nextFloat() * 1.1f, vz = vz0 * 0.2f + jitter(1.4f),
            dur = 0.6f + rng.nextFloat() * 0.45f,
            s0 = 0.42f, s1 = 2.0f,
            r = 0.66f, g = 0.56f, b = 0.42f, a = 0.36f,
            grav = -0.15f, isAdditive = false
        )
    }

    fun emitSparks(x: Float, y: Float, z: Float, nx: Float, nz: Float, count: Int, cap: Int) {
        for (i in 0 until count) {
            spawn(
                cap = cap,
                x = x + jitter(0.18f), y = y + 0.35f + rng.nextFloat() * 0.3f, z = z + jitter(0.18f),
                vx = nx * (3.5f + rng.nextFloat() * 6f) + jitter(4.5f),
                vy = 1.8f + rng.nextFloat() * 5.2f,
                vz = nz * (3.5f + rng.nextFloat() * 6f) + jitter(4.5f),
                dur = 0.22f + rng.nextFloat() * 0.28f,
                s0 = 0.26f, s1 = 0.05f,
                r = 1.0f, g = 0.68f + rng.nextFloat() * 0.28f, b = 0.18f, a = 1.0f,
                grav = 14f, isAdditive = true
            )
        }
    }

    fun emitNitroFlame(x: Float, y: Float, z: Float, backX: Float, backZ: Float, speed: Float, cap: Int) {
        val hot = rng.nextFloat()
        spawn(
            cap = cap,
            x = x + jitter(0.06f), y = y + jitter(0.04f), z = z + jitter(0.06f),
            vx = backX * (8f + speed * 0.15f) + jitter(0.5f),
            vy = jitter(0.35f),
            vz = backZ * (8f + speed * 0.15f) + jitter(0.5f),
            dur = 0.12f + rng.nextFloat() * 0.10f,
            s0 = 0.36f, s1 = 0.08f,
            r = Math3D.lerp(0.15f, 0.78f, hot),
            g = Math3D.lerp(0.84f, 0.96f, hot),
            b = 1.0f,
            a = 0.95f,
            grav = -1.2f,
            isAdditive = true
        )
    }

    private fun spawn(
        cap: Int,
        x: Float, y: Float, z: Float,
        vx: Float, vy: Float, vz: Float,
        dur: Float, s0: Float, s1: Float,
        r: Float, g: Float, b: Float, a: Float,
        grav: Float, isAdditive: Boolean
    ) {
        val limit = cap.coerceIn(16, maxCap)
        val i = writeCursor % limit
        writeCursor = (writeCursor + 1) % limit

        px[i] = x; py[i] = y; pz[i] = z
        this.vx[i] = vx; this.vy[i] = vy; this.vz[i] = vz
        life[i] = dur; maxLife[i] = dur
        sizeStart[i] = s0; sizeEnd[i] = s1
        cr[i] = r; cg[i] = g; cb[i] = b; ca[i] = a
        gravity[i] = grav
        additive[i] = isAdditive
    }

    fun update(dt: Float) {
        for (i in 0 until maxCap) {
            val l = life[i]
            if (l <= 0f) continue
            life[i] = l - dt
            if (life[i] <= 0f) continue
            vy[i] -= gravity[i] * dt
            val drag = if (additive[i]) 0.96f else 0.92f
            vx[i] *= drag; vz[i] *= drag
            px[i] += vx[i] * dt
            py[i] += vy[i] * dt
            pz[i] += vz[i] * dt
        }
    }

    fun draw(
        shader: ShaderProgram,
        vp: FloatArray,
        camRightX: Float, camRightY: Float, camRightZ: Float,
        camUpX: Float, camUpY: Float, camUpZ: Float,
        spriteTex: Int
    ) {
        var nVert = 0
        var aVert = 0
        for (i in 0 until maxCap) {
            val l = life[i]
            if (l <= 0f) continue
            val t = 1f - (l / maxLife[i]).coerceIn(0f, 1f)
            val s = Math3D.lerp(sizeStart[i], sizeEnd[i], t) * 0.5f
            val alpha = ca[i] * (1f - t * t)

            val cx = px[i]; val cy = py[i]; val cz = pz[i]
            val rx = camRightX * s; val ry = camRightY * s; val rz = camRightZ * s
            val ux = camUpX * s; val uy = camUpY * s; val uz = camUpZ * s

            val r = cr[i]; val g = cg[i]; val b = cb[i]
            val dst = if (additive[i]) addVerts else normalVerts
            var o = (if (additive[i]) aVert else nVert) * 9

            // Quad triangle 1
            o = writeVert(dst, o, cx - rx - ux, cy - ry - uy, cz - rz - uz, r, g, b, alpha, 0f, 1f)
            o = writeVert(dst, o, cx + rx - ux, cy + ry - uy, cz + rz - uz, r, g, b, alpha, 1f, 1f)
            o = writeVert(dst, o, cx + rx + ux, cy + ry + uy, cz + rz + uz, r, g, b, alpha, 1f, 0f)
            // Quad triangle 2
            o = writeVert(dst, o, cx - rx - ux, cy - ry - uy, cz - rz - uz, r, g, b, alpha, 0f, 1f)
            o = writeVert(dst, o, cx + rx + ux, cy + ry + uy, cz + rz + uz, r, g, b, alpha, 1f, 0f)
            writeVert(dst, o, cx - rx + ux, cy - ry + uy, cz - rz + uz, r, g, b, alpha, 0f, 0f)

            if (additive[i]) aVert += 6 else nVert += 6
        }

        if (nVert == 0 && aVert == 0) return

        shader.use()
        GLES20.glUniformMatrix4fv(shader.loc("uVP"), 1, false, vp, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, spriteTex)
        GLES20.glUniform1i(shader.loc("uTex"), 0)

        val posLoc = shader.attrib("aPos")
        val colLoc = shader.attrib("aColor")
        val uvLoc = shader.attrib("aUv")

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glDepthMask(false)

        if (nVert > 0) {
            normalBuf.clear()
            normalBuf.put(normalVerts, 0, nVert * 9).position(0)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            bindAndDraw(posLoc, colLoc, uvLoc, normalBuf, nVert)
        }
        if (aVert > 0) {
            addBuf.clear()
            addBuf.put(addVerts, 0, aVert * 9).position(0)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
            bindAndDraw(posLoc, colLoc, uvLoc, addBuf, aVert)
        }

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun bindAndDraw(posLoc: Int, colLoc: Int, uvLoc: Int, buf: FloatBuffer, count: Int) {
        val stride = 36
        buf.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, stride, buf)
        buf.position(3)
        GLES20.glEnableVertexAttribArray(colLoc)
        GLES20.glVertexAttribPointer(colLoc, 4, GLES20.GL_FLOAT, false, stride, buf)
        buf.position(7)
        GLES20.glEnableVertexAttribArray(uvLoc)
        GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, stride, buf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count)
    }

    private fun writeVert(
        arr: FloatArray, off: Int,
        x: Float, y: Float, z: Float,
        r: Float, g: Float, b: Float, a: Float,
        u: Float, v: Float
    ): Int {
        arr[off] = x; arr[off + 1] = y; arr[off + 2] = z
        arr[off + 3] = r; arr[off + 4] = g; arr[off + 5] = b; arr[off + 6] = a
        arr[off + 7] = u; arr[off + 8] = v
        return off + 9
    }

    private fun jitter(amp: Float): Float = (rng.nextFloat() * 2f - 1f) * amp
}
