package com.example.engine

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.data.CameraMode
import com.example.data.CarCatalog
import com.example.data.CarSpec
import com.example.data.ControlInput
import com.example.data.GameSettings
import com.example.data.GraphicsQuality
import com.example.data.HudSnapshot
import com.example.data.ScreenMode
import com.example.data.TimeOfDay
import com.example.data.TrafficDot
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

private data class MoodLighting(
    val sunDir: FloatArray,
    val sunColor: FloatArray,
    val skyAmbient: FloatArray,
    val groundAmbient: FloatArray,
    val fogColor: FloatArray,
    val fogSunColor: FloatArray,
    val fogDensity: Float,
    val fogHeightFalloff: Float,
    val zenithColor: FloatArray,
    val horizonColor: FloatArray,
    val nightFactor: Float,
    val headlightPower: Float
)

/**
 * Real-time OpenGL ES 2.0 3D racing renderer tuned for Samsung Galaxy M13 5G (Mali-G57 MC2, 6 GB RAM)
 * with selectable Low / Medium / High quality tiers, 30 FPS pacing option, and full 7-feature pipeline.
 */
class GameRenderer(
    val worldMap: WorldMap,
    val controlInput: ControlInput,
    val audioEngine: AudioEngine,
    private val onHudUpdate: (HudSnapshot) -> Unit,
    private val onCollisionHaptic: (Float) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var settings = GameSettings()
    @Volatile var screenMode = ScreenMode.MENU
    @Volatile var cameraMode = CameraMode.CHASE_NEAR
    @Volatile var garageOrbitYaw = 0.72f
    @Volatile var garageOrbitPitch = 0.20f
    @Volatile var resetRequested = false

    private val physics = CarPhysics(worldMap)
    private val traffic = TrafficSystem(worldMap, count = 14)
    private val particles = ParticleSystem(maxCap = 420)
    private val textures = ProceduralTextures()

    private lateinit var pbrShader: ShaderProgram
    private lateinit var shadowShader: ShaderProgram
    private lateinit var skyShader: ShaderProgram
    private lateinit var particleShader: ShaderProgram
    private lateinit var blobShader: ShaderProgram

    private lateinit var worldMeshes: WorldMeshes
    private val carMeshes = HashMap<String, CarMeshGroup>()
    private lateinit var trafficSedanMesh: CarMeshGroup
    private lateinit var trafficSuvMesh: CarMeshGroup

    // Offscreen FBOs for Soft Shadow Map & Planar Reflection
    private var shadowFbo = 0
    private var shadowTex = 0
    private var activeShadowSize = 0

    private var reflFbo = 0
    private var reflTex = 0
    private var reflDepthRb = 0
    private var activeReflW = 0
    private var activeReflH = 0

    private var viewW = 1280
    private var viewH = 720
    private var lastFrameNs = 0L
    private var hudTimer = 0f
    private var worldTime = 0f

    // FPS tracking
    private var fpsAccumTime = 0f
    private var fpsFrames = 0
    private var currentFps = 30

    // Camera state
    private var camX = 0f; private var camY = 4f; private var camZ = -10f
    private var camYaw = 0f
    private var camFov = 58f
    private var lookX = 0f; private var lookY = 1f; private var lookZ = 0f

    // Reusable matrices (zero GC allocations per frame!)
    private val projMat = FloatArray(16)
    private val viewMat = FloatArray(16)
    private val vpMat = FloatArray(16)
    private val reflViewMat = FloatArray(16)
    private val reflVpMat = FloatArray(16)
    private val lightProjMat = FloatArray(16)
    private val lightViewMat = FloatArray(16)
    private val lightVpMat = FloatArray(16)
    private val modelMat = FloatArray(16)
    private val normalMat = FloatArray(9)
    private val identityMat = FloatArray(16)
    private val identityNorm = FloatArray(9)

    // Reusable additive volumetric headlight cone buffer
    private val coneBuf: FloatBuffer = ByteBuffer.allocateDirect(2 * 6 * 9 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val coneArr = FloatArray(2 * 6 * 9)

    init {
        Matrix.setIdentityM(identityMat, 0)
        Math3D.invertUpper3x3Transpose(identityMat, identityNorm)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.05f, 0.08f, 0.14f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)

        textures.createAll()

        pbrShader = ShaderProgram(Shaders.PBR_VERT, Shaders.PBR_FRAG, "pbr")
        shadowShader = ShaderProgram(Shaders.SHADOW_VERT, Shaders.SHADOW_FRAG, "shadow")
        skyShader = ShaderProgram(Shaders.SKY_VERT, Shaders.SKY_FRAG, "sky")
        particleShader = ShaderProgram(Shaders.PARTICLE_VERT, Shaders.PARTICLE_FRAG, "particle")
        blobShader = ShaderProgram(Shaders.BLOB_VERT, Shaders.BLOB_FRAG, "blob")

        worldMeshes = WorldBuilder.build(worldMap)
        for (spec in CarCatalog.cars) {
            carMeshes[spec.id] = CarMeshBuilder.buildCar(spec)
        }
        trafficSedanMesh = CarMeshBuilder.buildTrafficCar(isSuv = false)
        trafficSuvMesh = CarMeshBuilder.buildTrafficCar(isSuv = true)

        physics.resetOnRoad()
        snapCameraBehindCar()
        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width.coerceAtLeast(1)
        viewH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewW, viewH)
        ensureOffscreenBuffers(settings.quality)
    }

    override fun onDrawFrame(gl: GL10?) {
        val startNs = System.nanoTime()
        var dt = if (lastFrameNs == 0L) 0.033f else (startNs - lastFrameNs) / 1_000_000_000f
        lastFrameNs = startNs
        // Clamp dt so backgrounding or emulator hitches never teleport the car
        dt = dt.coerceIn(0.004f, 0.055f)

        val curSettings = settings
        val quality = curSettings.quality
        val spec = CarCatalog.byId(curSettings.selectedCarId)

        if (resetRequested) {
            resetRequested = false
            physics.resetToNearestRoad()
            particles.clear()
            snapCameraBehindCar()
        }

        ensureOffscreenBuffers(quality)

        // Update simulation
        val playing = screenMode == ScreenMode.PLAYING
        if (screenMode != ScreenMode.PAUSED) {
            worldTime += dt
            if (playing) {
                physics.update(dt, spec, controlInput, particles, quality.maxParticles)
                if (physics.sparkEvent) {
                    audioEngine.triggerCrash(physics.sparkStrength)
                    onCollisionHaptic(physics.sparkStrength)
                }
                audioEngine.update(
                    rpm = physics.rpm,
                    throttle = controlInput.throttle,
                    driftIntensity = if (physics.isDrifting) (physics.lateralSlip / 8f).coerceIn(0.25f, 1f) else 0f,
                    nitroActive = physics.isNitroActive
                )
            } else {
                // Idle gentle showroom purr & orbit
                garageOrbitYaw += dt * (if (screenMode == ScreenMode.MENU) 0.24f else 0.12f)
                audioEngine.update(0.14f, 0f, 0f, false)
            }
            traffic.update(dt, physics, particles, quality.maxParticles, playing)
            particles.update(dt)
        } else {
            audioEngine.update(0.12f, 0f, 0f, false)
        }

        updateCamera(dt, playing)

        val mood = moodFor(curSettings.timeOfDay)

        // Build Sun directional ortho shadow matrix centered around player
        buildShadowMatrix(mood.sunDir)

        // PASS 1: Soft Shadow Depth Map (Medium 512px / High 1024px)
        if (quality.shadowMapSize > 0 && shadowFbo != 0) {
            renderShadowPass(spec, quality.shadowMapSize)
        }

        // PASS 2: Planar Reflection FBO mirrored across current road surface height!
        val roadPlaneY = physics.y
        if (quality.enablePlanarReflection && reflFbo != 0) {
            renderPlanarReflectionPass(roadPlaneY, mood, spec, quality)
        }

        // PASS 3: Main Scene Pass with PBR, HDRI, Shadows, Planar Reflection, Volumetric Fog & Color Grading
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, viewW, viewH)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val aspect = viewW.toFloat() / viewH.toFloat()
        Matrix.perspectiveM(projMat, 0, camFov, aspect, 0.4f, 920f)
        Matrix.setLookAtM(viewMat, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMat, 0, projMat, 0, viewMat, 0)

        // Sky Dome
        renderSky(vpMat, camX, camY, camZ, mood)

        // Setup PBR uniforms once per frame
        pbrShader.use()
        bindCommonPbrUniforms(vpMat, camX, camY, camZ, mood, quality, clipEnabled = false, clipY = 0f, viewW, viewH)

        // Render world geometry
        renderWorld(isReflection = false, mood = mood, quality = quality)

        // Soft contact blobs (used on LOW quality for all cars, and for traffic AO on all tiers)
        renderContactBlobs(quality)

        // Render Traffic Vehicles
        renderTraffic(mood, quality)

        // Render Player Supercar (glossy PBR clearcoat + curved reflective glass + spinning wheels!)
        renderPlayerCar(spec, mood, includeWheels = true)

        // Render Additive Volumetric Headlight Cones (dramatic at Night & Sunset!)
        if (quality.enableHeadlightCones && mood.headlightPower > 0.25f) {
            renderHeadlightCones(vpMat, mood.headlightPower)
        }

        // Render Particle System (tire smoke, mountain dust, collision sparks, nitro flames!)
        val rightX = viewMat[0]; val rightY = viewMat[4]; val rightZ = viewMat[8]
        val upX = viewMat[1]; val upY = viewMat[5]; val upZ = viewMat[9]
        particles.draw(particleShader, vpMat, rightX, rightY, rightZ, upX, upY, upZ, textures.particleSprite)

        // Update FPS & throttled HUD snapshot (~15 Hz so Compose never slows down GL thread!)
        fpsFrames++
        fpsAccumTime += dt
        if (fpsAccumTime >= 0.5f) {
            currentFps = (fpsFrames / fpsAccumTime).toInt().coerceIn(1, 120)
            fpsFrames = 0
            fpsAccumTime = 0f
        }

        hudTimer += dt
        if (hudTimer >= 0.065f) {
            hudTimer = 0f
            val dots = ArrayList<TrafficDot>(traffic.cars.size)
            for (tc in traffic.cars) {
                dots.add(TrafficDot(tc.x, tc.z))
            }
            onHudUpdate(
                HudSnapshot(
                    speedKmh = physics.speedKmh.toInt(),
                    rpmNormalized = physics.rpm,
                    gear = physics.gear,
                    nitro = physics.nitro,
                    isNitroActive = physics.isNitroActive,
                    isDrifting = physics.isDrifting,
                    activeDriftScore = physics.activeDriftScore.toInt(),
                    totalScore = physics.totalScore,
                    nearMissBanner = physics.nearMissFlash,
                    distanceKm = physics.distanceMeters / 1000f,
                    fps = currentFps,
                    activeZone = physics.lastZone,
                    cameraMode = cameraMode,
                    playerX = physics.x,
                    playerZ = physics.z,
                    playerHeadingRad = physics.heading,
                    trafficDots = dots,
                    collisionFlash = physics.collisionFlash
                )
            )
        }

        // Optional stable 30 FPS frame pacer optimized for Galaxy M13 5G battery/thermals
        if (curSettings.targetFps30) {
            val targetNs = 33_333_333L
            val elapsed = System.nanoTime() - startNs
            val sleepMs = (targetNs - elapsed) / 1_000_000L
            if (sleepMs in 1..28) {
                try { Thread.sleep(sleepMs) } catch (_: InterruptedException) {}
            }
        }
    }

    private fun updateCamera(dt: Float, playing: Boolean) {
        if (!playing) {
            // Cinematic showroom orbiting camera showcasing glossy paint, reflections & city skyline
            val dist = if (screenMode == ScreenMode.MENU) 6.6f else 5.5f
            val targetX = physics.x + sin(garageOrbitYaw + physics.heading) * dist
            val targetZ = physics.z + cos(garageOrbitYaw + physics.heading) * dist
            val targetY = physics.y + 1.2f + sin(garageOrbitPitch) * 3.1f
            camX = Math3D.lerp(camX, targetX, (dt * 6f).coerceAtMost(1f))
            camY = Math3D.lerp(camY, targetY, (dt * 6f).coerceAtMost(1f))
            camZ = Math3D.lerp(camZ, targetZ, (dt * 6f).coerceAtMost(1f))
            lookX = physics.x
            lookY = physics.y + 0.72f
            lookZ = physics.z
            camFov = Math3D.lerp(camFov, 44f, (dt * 5f).coerceAtMost(1f))
            return
        }

        val fwdX = sin(physics.heading)
        val fwdZ = cos(physics.heading)
        val rightX = cos(physics.heading)
        val rightZ = -sin(physics.heading)

        // Subtle speed-sensitive FOV expansion & nitro punch!
        val targetFov = when (cameraMode) {
            CameraMode.HOOD -> 64f + (physics.speedKmh / 300f) * 10f
            else -> 56f + (physics.speedKmh / 280f) * 11f + if (physics.isNitroActive) 9f else 0f
        }
        camFov = Math3D.lerp(camFov, targetFov, (dt * 6f).coerceAtMost(1f))

        // Camera shake on collisions & nitro roar
        val shakeAmp = physics.screenShake * 0.22f
        val shakeX = if (shakeAmp > 0.005f) sin(worldTime * 67f) * shakeAmp else 0f
        val shakeY = if (shakeAmp > 0.005f) cos(worldTime * 81f) * shakeAmp * 0.7f else 0f

        when (cameraMode) {
            CameraMode.HOOD -> {
                camX = physics.x + fwdX * 0.75f + shakeX * 0.4f
                camY = physics.y + 1.18f + shakeY * 0.4f
                camZ = physics.z + fwdZ * 0.75f
                lookX = physics.x + fwdX * 26f
                lookY = physics.y + 1.05f - physics.pitch * 12f
                lookZ = physics.z + fwdZ * 26f
            }
            CameraMode.CHASE_NEAR, CameraMode.CHASE_FAR -> {
                val dist = if (cameraMode == CameraMode.CHASE_NEAR) 6.5f else 9.0f
                val height = if (cameraMode == CameraMode.CHASE_NEAR) 2.55f else 3.6f
                val yawDiff = Math3D.angleWrap(physics.heading - camYaw)
                camYaw = Math3D.angleWrap(camYaw + yawDiff * (dt * 7.2f).coerceAtMost(1f))

                val cfx = sin(camYaw)
                val cfz = cos(camYaw)
                val targetX = physics.x - cfx * dist + shakeX
                val targetY = physics.y + height + (physics.pitch * -1.4f) + shakeY
                val targetZ = physics.z - cfz * dist

                camX = Math3D.lerp(camX, targetX, (dt * 10f).coerceAtMost(1f))
                camY = Math3D.lerp(camY, targetY, (dt * 8f).coerceAtMost(1f))
                camZ = Math3D.lerp(camZ, targetZ, (dt * 10f).coerceAtMost(1f))

                // Look slightly ahead down the road & subtly into drifts
                lookX = physics.x + fwdX * 6.5f + rightX * (physics.roll * 2.5f)
                lookY = physics.y + 1.05f
                lookZ = physics.z + fwdZ * 6.5f + rightZ * (physics.roll * 2.5f)
            }
        }
    }

    private fun snapCameraBehindCar() {
        camYaw = physics.heading
        camX = physics.x - sin(physics.heading) * 6.8f
        camY = physics.y + 2.6f
        camZ = physics.z - cos(physics.heading) * 6.8f
        lookX = physics.x + sin(physics.heading) * 6f
        lookY = physics.y + 1.0f
        lookZ = physics.z + cos(physics.heading) * 6f
    }

    private fun buildShadowMatrix(sunDir: FloatArray) {
        val centerX = physics.x + sin(physics.heading) * 14f
        val centerY = physics.y
        val centerZ = physics.z + cos(physics.heading) * 14f
        val dist = 68f
        Matrix.setLookAtM(
            lightViewMat, 0,
            centerX + sunDir[0] * dist, centerY + sunDir[1] * dist, centerZ + sunDir[2] * dist,
            centerX, centerY, centerZ,
            0f, 1f, 0f
        )
        Matrix.orthoM(lightProjMat, 0, -42f, 42f, -42f, 42f, 8f, 155f)
        Matrix.multiplyMM(lightVpMat, 0, lightProjMat, 0, lightViewMat, 0)
    }

    private fun renderShadowPass(spec: CarSpec, size: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, shadowFbo)
        GLES20.glViewport(0, 0, size, size)
        GLES20.glClearColor(1f, 1f, 1f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glCullFace(GLES20.GL_FRONT)

        shadowShader.use()
        val uLight = shadowShader.loc("uLightVP")
        val uModel = shadowShader.loc("uModel")
        val aPos = shadowShader.attrib("aPos")
        GLES20.glUniformMatrix4fv(uLight, 1, false, lightVpMat, 0)

        // World static casters
        GLES20.glUniformMatrix4fv(uModel, 1, false, identityMat, 0)
        worldMeshes.guardrails.draw(aPos, -1, -1)
        worldMeshes.lampPosts.draw(aPos, -1, -1)
        worldMeshes.bridgeStruct.draw(aPos, -1, -1)
        worldMeshes.startArch.draw(aPos, -1, -1)
        worldMeshes.foliage.draw(aPos, -1, -1)

        // Player car body shadow
        Math3D.buildModelMatrix(modelMat, physics.x, physics.y, physics.z, physics.heading, physics.pitch, physics.roll)
        GLES20.glUniformMatrix4fv(uModel, 1, false, modelMat, 0)
        carMeshes[spec.id]?.body?.draw(aPos, -1, -1)

        // Nearby traffic shadows
        for (tc in traffic.cars) {
            val dx = tc.x - physics.x; val dz = tc.z - physics.z
            if (dx * dx + dz * dz < 48f * 48f) {
                Math3D.buildModelMatrix(modelMat, tc.x, tc.y, tc.z, tc.yaw, tc.pitch, 0f)
                GLES20.glUniformMatrix4fv(uModel, 1, false, modelMat, 0)
                val mesh = if (tc.isSuv) trafficSuvMesh else trafficSedanMesh
                mesh.body.draw(aPos, -1, -1)
            }
        }

        GLES20.glCullFace(GLES20.GL_BACK)
    }

    private fun renderPlanarReflectionPass(planeY: Float, mood: MoodLighting, spec: CarSpec, quality: GraphicsQuality) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, reflFbo)
        GLES20.glViewport(0, 0, activeReflW, activeReflH)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // Mirror camera across horizontal plane y = planeY
        val mCamY = 2f * planeY - camY
        val mLookY = 2f * planeY - lookY
        Matrix.setLookAtM(reflViewMat, 0, camX, mCamY, camZ, lookX, mLookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(reflVpMat, 0, projMat, 0, reflViewMat, 0)

        renderSky(reflVpMat, camX, mCamY, camZ, mood)

        pbrShader.use()
        bindCommonPbrUniforms(
            reflVpMat, camX, mCamY, camZ, mood, quality,
            clipEnabled = true, clipY = planeY - 0.15f,
            vpW = activeReflW, vpH = activeReflH
        )
        // Skip recursive planar reflection sampling inside reflection pass
        GLES20.glUniform1f(pbrShader.loc("uReflectionStrength"), 0f)

        renderWorld(isReflection = true, mood = mood, quality = quality)
        renderTraffic(mood, quality)
        renderPlayerCar(spec, mood, includeWheels = false)
    }

    private fun bindCommonPbrUniforms(
        vp: FloatArray,
        cX: Float, cY: Float, cZ: Float,
        mood: MoodLighting,
        quality: GraphicsQuality,
        clipEnabled: Boolean,
        clipY: Float,
        vpW: Int,
        vpH: Int
    ) {
        GLES20.glUniformMatrix4fv(pbrShader.loc("uVP"), 1, false, vp, 0)
        GLES20.glUniformMatrix4fv(pbrShader.loc("uLightVP"), 1, false, lightVpMat, 0)
        GLES20.glUniform3f(pbrShader.loc("uCamPos"), cX, cY, cZ)
        GLES20.glUniform3fv(pbrShader.loc("uSunDir"), 1, mood.sunDir, 0)
        GLES20.glUniform3fv(pbrShader.loc("uSunColor"), 1, mood.sunColor, 0)
        GLES20.glUniform3fv(pbrShader.loc("uSkyAmbient"), 1, mood.skyAmbient, 0)
        GLES20.glUniform3fv(pbrShader.loc("uGroundAmbient"), 1, mood.groundAmbient, 0)
        GLES20.glUniform3fv(pbrShader.loc("uFogColor"), 1, mood.fogColor, 0)
        GLES20.glUniform3fv(pbrShader.loc("uFogSunColor"), 1, mood.fogSunColor, 0)
        GLES20.glUniform1f(pbrShader.loc("uFogDensity"), mood.fogDensity)
        GLES20.glUniform1f(pbrShader.loc("uFogHeightFalloff"), mood.fogHeightFalloff)
        GLES20.glUniform1f(pbrShader.loc("uNightFactor"), mood.nightFactor)
        GLES20.glUniform1f(pbrShader.loc("uTime"), worldTime)

        // Player headlight position + aiming vector ahead down the road
        val fwdX = sin(physics.heading)
        val fwdZ = cos(physics.heading)
        GLES20.glUniform3f(pbrShader.loc("uHeadlightPos"), physics.x + fwdX * 1.9f, physics.y + 0.62f, physics.z + fwdZ * 1.9f)
        GLES20.glUniform3f(pbrShader.loc("uHeadlightDir"), fwdX, -0.10f, fwdZ)
        GLES20.glUniform1f(pbrShader.loc("uHeadlightPower"), mood.headlightPower)

        GLES20.glUniform1f(pbrShader.loc("uClipEnabled"), if (clipEnabled) 1f else 0f)
        GLES20.glUniform1f(pbrShader.loc("uClipPlaneY"), clipY)
        GLES20.glUniform1i(pbrShader.loc("uShadowTaps"), if (clipEnabled) 0 else quality.shadowTaps)
        GLES20.glUniform1f(pbrShader.loc("uReflectionStrength"), if (quality.enablePlanarReflection && !clipEnabled) (if (quality == GraphicsQuality.HIGH) 0.88f else 0.56f) else 0f)
        GLES20.glUniform1i(pbrShader.loc("uUseVolumetricFog"), if (quality.enableVolumetricFog) 1 else 0)
        GLES20.glUniform1i(pbrShader.loc("uUseColorGrading"), if (quality.enableColorGrading && !clipEnabled) 1 else 0)
        GLES20.glUniform2f(pbrShader.loc("uViewportInv"), 1f / vpW.coerceAtLeast(1), 1f / vpH.coerceAtLeast(1))

        // Bind shared HDRI env, shadow map, and planar reflection textures
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.envFor(settings.timeOfDay))
        GLES20.glUniform1i(pbrShader.loc("uEnvTex"), 2)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (shadowTex != 0) shadowTex else textures.whiteTex)
        GLES20.glUniform1i(pbrShader.loc("uShadowTex"), 3)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE4)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (reflTex != 0) reflTex else textures.whiteTex)
        GLES20.glUniform1i(pbrShader.loc("uPlanarTex"), 4)
    }

    private fun setMat(
        model: FloatArray,
        norm: FloatArray,
        r: Float, g: Float, b: Float,
        metallic: Float,
        roughness: Float,
        clearcoat: Float,
        matMode: Int,
        albedoTex: Int = textures.whiteTex,
        detailTex: Int = textures.whiteTex,
        emissive: Float = 0f,
        emR: Float = 0f, emG: Float = 0f, emB: Float = 0f
    ) {
        GLES20.glUniformMatrix4fv(pbrShader.loc("uModel"), 1, false, model, 0)
        GLES20.glUniformMatrix3fv(pbrShader.loc("uNormalMat"), 1, false, norm, 0)
        GLES20.glUniform3f(pbrShader.loc("uBaseColor"), r, g, b)
        GLES20.glUniform1f(pbrShader.loc("uMetallic"), metallic)
        GLES20.glUniform1f(pbrShader.loc("uRoughness"), roughness)
        GLES20.glUniform1f(pbrShader.loc("uClearcoat"), clearcoat)
        GLES20.glUniform1i(pbrShader.loc("uMatMode"), matMode)
        GLES20.glUniform1f(pbrShader.loc("uEmissive"), emissive)
        GLES20.glUniform3f(pbrShader.loc("uEmissiveColor"), emR, emG, emB)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, albedoTex)
        GLES20.glUniform1i(pbrShader.loc("uAlbedoTex"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, detailTex)
        GLES20.glUniform1i(pbrShader.loc("uDetailTex"), 1)
    }

    private fun renderWorld(isReflection: Boolean, mood: MoodLighting, quality: GraphicsQuality) {
        val pos = pbrShader.attrib("aPos")
        val nrm = pbrShader.attrib("aNorm")
        val uv = pbrShader.attrib("aUv")

        if (!isReflection) {
            // Road Ribbon (slightly rough asphalt with glossy wet planar-reflective patches!)
            setMat(identityMat, identityNorm, 1.0f, 1.0f, 1.0f, 0.04f, 0.62f, 0f, matMode = 1, albedoTex = textures.asphaltAlbedo, detailTex = textures.asphaltRoughness)
            worldMeshes.road.draw(pos, nrm, uv)

            // Rumble Curbs
            setMat(identityMat, identityNorm, 0.85f, 0.14f, 0.16f, 0.02f, 0.68f, 0f, matMode = 0)
            worldMeshes.curbsRed.draw(pos, nrm, uv)
            setMat(identityMat, identityNorm, 0.88f, 0.88f, 0.90f, 0.02f, 0.68f, 0f, matMode = 0)
            worldMeshes.curbsWhite.draw(pos, nrm, uv)

            // Reflective Bay Water
            setMat(identityMat, identityNorm, 0.05f, 0.16f, 0.25f, 0.12f, 0.06f, 0f, matMode = 3)
            worldMeshes.water.draw(pos, nrm, uv)
        }

        // Mountain & Valley Terrain
        setMat(identityMat, identityNorm, 0.95f, 1.0f, 0.92f, 0.0f, 0.88f, 0f, matMode = 4, albedoTex = textures.terrainAlbedo)
        worldMeshes.terrain.draw(pos, nrm, uv)

        // Glass Curtain-Wall Skyscrapers (dramatic night window emissives!)
        setMat(identityMat, identityNorm, 0.88f, 0.93f, 1.0f, 0.35f, 0.18f, 0f, matMode = 2, albedoTex = textures.buildingAlbedo, detailTex = textures.buildingEmissive)
        worldMeshes.buildings.draw(pos, nrm, uv)

        // Brushed Steel Guardrails & Bridge Pylons
        setMat(identityMat, identityNorm, 0.54f, 0.58f, 0.64f, 0.68f, 0.38f, 0f, matMode = 0)
        worldMeshes.guardrails.draw(pos, nrm, uv)
        worldMeshes.bridgeStruct.draw(pos, nrm, uv)

        // Start Gantry Arch with accent lighting
        setMat(identityMat, identityNorm, 0.16f, 0.18f, 0.22f, 0.65f, 0.32f, 0f, matMode = 0, emissive = 0.28f, emR = 0.10f, emG = 0.85f, emB = 1.0f)
        worldMeshes.startArch.draw(pos, nrm, uv)

        // Trees
        setMat(identityMat, identityNorm, 0.26f, 0.18f, 0.12f, 0.0f, 0.92f, 0f, matMode = 0)
        worldMeshes.trunks.draw(pos, nrm, uv)
        setMat(identityMat, identityNorm, 0.15f, 0.34f, 0.16f, 0.0f, 0.78f, 0f, matMode = 0)
        worldMeshes.foliage.draw(pos, nrm, uv)

        // Streetlamp poles & glowing warm sodium/LED bulbs
        setMat(identityMat, identityNorm, 0.28f, 0.31f, 0.36f, 0.78f, 0.34f, 0f, matMode = 0)
        worldMeshes.lampPosts.draw(pos, nrm, uv)
        val lampGlow = 0.18f + mood.nightFactor * 2.2f
        setMat(identityMat, identityNorm, 1.0f, 0.92f, 0.74f, 0f, 0.2f, 0f, matMode = 0, emissive = lampGlow, emR = 1.0f, emG = 0.82f, emB = 0.48f)
        worldMeshes.lampBulbs.draw(pos, nrm, uv)

        // Highway Chevron Warning Signs
        setMat(identityMat, identityNorm, 0.95f, 0.68f, 0.08f, 0.05f, 0.42f, 0f, matMode = 0, emissive = 0.25f + mood.nightFactor * 0.65f, emR = 1.0f, emG = 0.68f, emB = 0.10f)
        worldMeshes.signs.draw(pos, nrm, uv)
    }

    private fun renderPlayerCar(spec: CarSpec, mood: MoodLighting, includeWheels: Boolean) {
        val group = carMeshes[spec.id] ?: return
        val pos = pbrShader.attrib("aPos")
        val nrm = pbrShader.attrib("aNorm")
        val uv = pbrShader.attrib("aUv")

        Math3D.buildModelMatrix(modelMat, physics.x, physics.y, physics.z, physics.heading, physics.pitch, physics.roll)
        Math3D.invertUpper3x3Transpose(modelMat, normalMat)

        // Glossy Clearcoat PBR Body Shell
        setMat(
            modelMat, normalMat,
            spec.bodyColor[0], spec.bodyColor[1], spec.bodyColor[2],
            metallic = spec.metallic, roughness = spec.roughness, clearcoat = spec.clearcoat,
            matMode = 0
        )
        group.body.draw(pos, nrm, uv)

        // Mirror-Reflective Curved Glass Canopy
        setMat(
            modelMat, normalMat,
            0.05f, 0.08f, 0.12f,
            metallic = 0.82f, roughness = 0.04f, clearcoat = 1.0f,
            matMode = 0
        )
        group.glass.draw(pos, nrm, uv)

        // Matte Carbon Fiber Trim, Splitter, Diffuser & Rear Wing
        setMat(
            modelMat, normalMat,
            0.75f, 0.78f, 0.82f,
            metallic = 0.25f, roughness = 0.36f, clearcoat = 0.3f,
            matMode = 0, albedoTex = textures.carbonAlbedo
        )
        group.trim.draw(pos, nrm, uv)

        // Emissive LED Headlight Blades
        val hlEm = 1.0f + mood.nightFactor * 2.2f
        setMat(
            modelMat, normalMat,
            1.0f, 1.0f, 1.0f,
            metallic = 0.0f, roughness = 0.1f, clearcoat = 0.8f,
            matMode = 0, emissive = hlEm, emR = 0.82f, emG = 0.96f, emB = 1.0f
        )
        group.headlights.draw(pos, nrm, uv)

        // Emissive Crimson Taillight Bar (brightens sharply under braking!)
        val tlEm = if (physics.isBraking) 3.4f else (1.1f + mood.nightFactor * 1.1f)
        setMat(
            modelMat, normalMat,
            0.95f, 0.05f, 0.08f,
            metallic = 0.0f, roughness = 0.1f, clearcoat = 0.8f,
            matMode = 0, emissive = tlEm, emR = 1.0f, emG = 0.08f, emB = 0.10f
        )
        group.taillights.draw(pos, nrm, uv)

        if (!includeWheels) return

        // 4 Independent Spinning + Steering Wheels with Painted Brake Calipers!
        val ws = spec.widthScale
        val wheelCoords = arrayOf(
            floatArrayOf(-0.88f * ws, 0.355f, 1.36f, 1f),  // FL (steers)
            floatArrayOf(0.88f * ws, 0.355f, 1.36f, 1f),   // FR (steers)
            floatArrayOf(-0.90f * ws, 0.355f, -1.36f, 0f), // RL
            floatArrayOf(0.90f * ws, 0.355f, -1.36f, 0f)   // RR
        )

        val wheelLocal = FloatArray(16)
        val wheelWorld = FloatArray(16)
        val wheelNorm = FloatArray(9)
        for (wc in wheelCoords) {
            val steer = if (wc[3] > 0.5f) physics.steerVisual else 0f

            // Brake caliper stays upright (steers with front knuckle, doesn't spin!)
            Math3D.buildModelMatrix(wheelLocal, wc[0], wc[1], wc[2], steer, 0f, 0f)
            Matrix.multiplyMM(wheelWorld, 0, modelMat, 0, wheelLocal, 0)
            Math3D.invertUpper3x3Transpose(wheelWorld, wheelNorm)
            setMat(wheelWorld, wheelNorm, spec.accentColor[0], spec.accentColor[1], spec.accentColor[2], 0.45f, 0.25f, 0.6f, matMode = 0)
            group.caliper.draw(pos, nrm, uv)

            // Rotating tire + alloy rim
            Math3D.buildModelMatrix(wheelLocal, wc[0], wc[1], wc[2], steer, physics.wheelSpin, 0f)
            Matrix.multiplyMM(wheelWorld, 0, modelMat, 0, wheelLocal, 0)
            Math3D.invertUpper3x3Transpose(wheelWorld, wheelNorm)

            // Matte rubber tire
            setMat(wheelWorld, wheelNorm, 0.08f, 0.085f, 0.095f, 0.0f, 0.84f, 0f, matMode = 0)
            group.wheelTire.draw(pos, nrm, uv)

            // Metallic alloy rim
            setMat(wheelWorld, wheelNorm, spec.rimColor[0], spec.rimColor[1], spec.rimColor[2], 0.90f, 0.20f, 0.4f, matMode = 0)
            group.wheelRim.draw(pos, nrm, uv)
        }
    }

    private fun renderTraffic(mood: MoodLighting, quality: GraphicsQuality) {
        val pos = pbrShader.attrib("aPos")
        val nrm = pbrShader.attrib("aNorm")
        val uv = pbrShader.attrib("aUv")
        val drawDist = if (quality == GraphicsQuality.LOW) 160f else 280f

        for (tc in traffic.cars) {
            val dx = tc.x - physics.x; val dz = tc.z - physics.z
            if (dx * dx + dz * dz > drawDist * drawDist) continue

            val mesh = if (tc.isSuv) trafficSuvMesh else trafficSedanMesh
            Math3D.buildModelMatrix(modelMat, tc.x, tc.y, tc.z, tc.yaw, tc.pitch, 0f)
            Math3D.invertUpper3x3Transpose(modelMat, normalMat)

            setMat(modelMat, normalMat, tc.colorR, tc.colorG, tc.colorB, 0.65f, 0.22f, 0.85f, matMode = 0)
            mesh.body.draw(pos, nrm, uv)
            setMat(modelMat, normalMat, 0.05f, 0.08f, 0.12f, 0.78f, 0.06f, 0.9f, matMode = 0)
            mesh.glass.draw(pos, nrm, uv)
            setMat(modelMat, normalMat, 0.12f, 0.12f, 0.14f, 0.15f, 0.55f, 0f, matMode = 0)
            mesh.trim.draw(pos, nrm, uv)
            setMat(modelMat, normalMat, 1f, 0.98f, 0.9f, 0f, 0.15f, 0f, matMode = 0, emissive = 0.8f + mood.nightFactor * 1.8f, emR = 1f, emG = 0.96f, emB = 0.84f)
            mesh.headlights.draw(pos, nrm, uv)
            setMat(modelMat, normalMat, 0.9f, 0.08f, 0.1f, 0f, 0.15f, 0f, matMode = 0, emissive = 0.7f + mood.nightFactor * 1.4f, emR = 1f, emG = 0.08f, emB = 0.10f)
            mesh.taillights.draw(pos, nrm, uv)
        }
    }

    private fun renderContactBlobs(quality: GraphicsQuality) {
        blobShader.use()
        val aPos = blobShader.attrib("aPos")
        val aUv = blobShader.attrib("aUv")
        GLES20.glUniformMatrix4fv(blobShader.loc("uVP"), 1, false, vpMat, 0)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)

        // Player contact shadow blob (stronger on Low when shadow map FBO is off)
        Math3D.buildModelMatrix(modelMat, physics.x, physics.y + 0.03f, physics.z, physics.heading, physics.pitch * 0.4f, 0f, 1.0f, 1f, 1.05f)
        GLES20.glUniformMatrix4fv(blobShader.loc("uModel"), 1, false, modelMat, 0)
        GLES20.glUniform1f(blobShader.loc("uOpacity"), if (quality == GraphicsQuality.LOW) 0.72f else 0.48f)
        worldMeshes.contactBlob.draw(aPos, -1, aUv)

        // Traffic ambient occlusion blobs
        GLES20.glUniform1f(blobShader.loc("uOpacity"), 0.52f)
        for (tc in traffic.cars) {
            val dx = tc.x - physics.x; val dz = tc.z - physics.z
            if (dx * dx + dz * dz < 140f * 140f) {
                Math3D.buildModelMatrix(modelMat, tc.x, tc.y + 0.03f, tc.z, tc.yaw, tc.pitch * 0.4f, 0f, 1.0f, 1f, 1.05f)
                GLES20.glUniformMatrix4fv(blobShader.loc("uModel"), 1, false, modelMat, 0)
                worldMeshes.contactBlob.draw(aPos, -1, aUv)
            }
        }

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun renderSky(vp: FloatArray, cX: Float, cY: Float, cZ: Float, mood: MoodLighting) {
        GLES20.glDepthMask(false)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        skyShader.use()
        GLES20.glUniformMatrix4fv(skyShader.loc("uVP"), 1, false, vp, 0)
        GLES20.glUniform3f(skyShader.loc("uCamPos"), cX, cY, cZ)
        GLES20.glUniform3fv(skyShader.loc("uSunDir"), 1, mood.sunDir, 0)
        GLES20.glUniform3fv(skyShader.loc("uZenithColor"), 1, mood.zenithColor, 0)
        GLES20.glUniform3fv(skyShader.loc("uHorizonColor"), 1, mood.horizonColor, 0)
        GLES20.glUniform3fv(skyShader.loc("uSunColor"), 1, mood.sunColor, 0)
        GLES20.glUniform1f(skyShader.loc("uNightFactor"), mood.nightFactor)
        GLES20.glUniform1f(skyShader.loc("uTime"), worldTime)
        worldMeshes.skyDome.draw(skyShader.attrib("aPos"), -1, -1)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glDepthMask(true)
    }

    /** Additive soft volumetric headlight beam cones sweeping the road ahead at Night/Sunset! */
    private fun renderHeadlightCones(vp: FloatArray, power: Float) {
        val fwdX = sin(physics.heading)
        val fwdZ = cos(physics.heading)
        val rightX = cos(physics.heading)
        val rightZ = -sin(physics.heading)
        val len = 24f
        val alphaStart = (0.15f * power).coerceIn(0f, 0.24f)

        var off = 0
        for (side in floatArrayOf(-0.62f, 0.62f)) {
            val sx = physics.x + fwdX * 2.15f + rightX * side
            val sy = physics.y + 0.50f
            val sz = physics.z + fwdZ * 2.15f + rightZ * side
            val ex = sx + fwdX * len
            val ey = sy - 0.55f
            val ez = sz + fwdZ * len
            val rNear = 0.25f
            val rFar = 3.2f

            off = v(coneArr, off, sx - rightX * rNear, sy, sz - rightZ * rNear, 0.85f, 0.94f, 1.0f, alphaStart, 0.5f, 0.5f)
            off = v(coneArr, off, sx + rightX * rNear, sy, sz + rightZ * rNear, 0.85f, 0.94f, 1.0f, alphaStart, 0.5f, 0.5f)
            off = v(coneArr, off, ex + rightX * rFar, ey, ez + rightZ * rFar, 0.72f, 0.88f, 1.0f, 0f, 0.5f, 0.5f)

            off = v(coneArr, off, sx - rightX * rNear, sy, sz - rightZ * rNear, 0.85f, 0.94f, 1.0f, alphaStart, 0.5f, 0.5f)
            off = v(coneArr, off, ex + rightX * rFar, ey, ez + rightZ * rFar, 0.72f, 0.88f, 1.0f, 0f, 0.5f, 0.5f)
            off = v(coneArr, off, ex - rightX * rFar, ey, ez - rightZ * rFar, 0.72f, 0.88f, 1.0f, 0f, 0.5f, 0.5f)
        }

        coneBuf.clear()
        coneBuf.put(coneArr, 0, off).position(0)
        particleShader.use()
        GLES20.glUniformMatrix4fv(particleShader.loc("uVP"), 1, false, vp, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.whiteTex)
        GLES20.glUniform1i(particleShader.loc("uTex"), 0)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        GLES20.glDepthMask(false)

        val posLoc = particleShader.attrib("aPos")
        val colLoc = particleShader.attrib("aColor")
        val uvLoc = particleShader.attrib("aUv")
        coneBuf.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 36, coneBuf)
        coneBuf.position(3)
        GLES20.glEnableVertexAttribArray(colLoc)
        GLES20.glVertexAttribPointer(colLoc, 4, GLES20.GL_FLOAT, false, 36, coneBuf)
        coneBuf.position(7)
        GLES20.glEnableVertexAttribArray(uvLoc)
        GLES20.glVertexAttribPointer(uvLoc, 2, GLES20.GL_FLOAT, false, 36, coneBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 12)

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
    }

    private fun v(a: FloatArray, o: Int, x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, al: Float, u: Float, vv: Float): Int {
        a[o] = x; a[o + 1] = y; a[o + 2] = z
        a[o + 3] = r; a[o + 4] = g; a[o + 5] = b; a[o + 6] = al
        a[o + 7] = u; a[o + 8] = vv
        return o + 9
    }

    private fun ensureOffscreenBuffers(quality: GraphicsQuality) {
        // Shadow Map FBO
        val reqShadow = quality.shadowMapSize
        if (reqShadow != activeShadowSize) {
            if (shadowFbo != 0) {
                GLES20.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0)
                GLES20.glDeleteTextures(1, intArrayOf(shadowTex), 0)
                shadowFbo = 0; shadowTex = 0
            }
            activeShadowSize = reqShadow
            if (reqShadow > 0) {
                val fbos = IntArray(1); val texs = IntArray(1); val rbs = IntArray(1)
                GLES20.glGenFramebuffers(1, fbos, 0)
                GLES20.glGenTextures(1, texs, 0)
                GLES20.glGenRenderbuffers(1, rbs, 0)
                shadowFbo = fbos[0]; shadowTex = texs[0]

                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, shadowTex)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, reqShadow, reqShadow, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)

                GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, rbs[0])
                GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, reqShadow, reqShadow)

                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, shadowFbo)
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, shadowTex, 0)
                GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, rbs[0])
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            }
        }

        // Planar Reflection FBO
        val reqW = if (quality.enablePlanarReflection) (viewW * quality.reflectionScale).toInt().coerceAtLeast(160) else 0
        val reqH = if (quality.enablePlanarReflection) (viewH * quality.reflectionScale).toInt().coerceAtLeast(90) else 0
        if (reqW != activeReflW || reqH != activeReflH) {
            if (reflFbo != 0) {
                GLES20.glDeleteFramebuffers(1, intArrayOf(reflFbo), 0)
                GLES20.glDeleteTextures(1, intArrayOf(reflTex), 0)
                GLES20.glDeleteRenderbuffers(1, intArrayOf(reflDepthRb), 0)
                reflFbo = 0; reflTex = 0; reflDepthRb = 0
            }
            activeReflW = reqW; activeReflH = reqH
            if (reqW > 0 && reqH > 0) {
                val fbos = IntArray(1); val texs = IntArray(1); val rbs = IntArray(1)
                GLES20.glGenFramebuffers(1, fbos, 0)
                GLES20.glGenTextures(1, texs, 0)
                GLES20.glGenRenderbuffers(1, rbs, 0)
                reflFbo = fbos[0]; reflTex = texs[0]; reflDepthRb = rbs[0]

                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, reflTex)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, reqW, reqH, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)

                GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, reflDepthRb)
                GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, reqW, reqH)

                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, reflFbo)
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, reflTex, 0)
                GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, reflDepthRb)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            }
        }
    }

    private fun moodFor(tod: TimeOfDay): MoodLighting = when (tod) {
        TimeOfDay.DAY -> MoodLighting(
            sunDir = normalizeVec(0.55f, 0.72f, 0.42f),
            sunColor = floatArrayOf(2.8f, 2.65f, 2.38f),
            skyAmbient = floatArrayOf(0.54f, 0.68f, 0.90f),
            groundAmbient = floatArrayOf(0.26f, 0.27f, 0.29f),
            fogColor = floatArrayOf(0.68f, 0.80f, 0.94f),
            fogSunColor = floatArrayOf(1.0f, 0.94f, 0.80f),
            fogDensity = 0.0020f,
            fogHeightFalloff = 0.032f,
            zenithColor = floatArrayOf(0.14f, 0.40f, 0.88f),
            horizonColor = floatArrayOf(0.72f, 0.84f, 0.96f),
            nightFactor = 0.0f,
            headlightPower = 0.12f
        )
        TimeOfDay.SUNSET -> MoodLighting(
            sunDir = normalizeVec(-0.68f, 0.24f, 0.69f),
            sunColor = floatArrayOf(3.2f, 1.72f, 0.88f),
            skyAmbient = floatArrayOf(0.58f, 0.42f, 0.48f),
            groundAmbient = floatArrayOf(0.24f, 0.16f, 0.15f),
            fogColor = floatArrayOf(0.84f, 0.46f, 0.34f),
            fogSunColor = floatArrayOf(1.0f, 0.68f, 0.32f),
            fogDensity = 0.0026f,
            fogHeightFalloff = 0.028f,
            zenithColor = floatArrayOf(0.12f, 0.18f, 0.44f),
            horizonColor = floatArrayOf(0.96f, 0.46f, 0.28f),
            nightFactor = 0.48f,
            headlightPower = 1.65f
        )
        TimeOfDay.NIGHT -> MoodLighting(
            sunDir = normalizeVec(-0.42f, 0.55f, 0.72f),
            sunColor = floatArrayOf(0.52f, 0.64f, 0.92f),
            skyAmbient = floatArrayOf(0.14f, 0.19f, 0.32f),
            groundAmbient = floatArrayOf(0.08f, 0.08f, 0.12f),
            fogColor = floatArrayOf(0.07f, 0.10f, 0.19f),
            fogSunColor = floatArrayOf(0.28f, 0.36f, 0.58f),
            fogDensity = 0.0031f,
            fogHeightFalloff = 0.026f,
            zenithColor = floatArrayOf(0.01f, 0.025f, 0.075f),
            horizonColor = floatArrayOf(0.12f, 0.15f, 0.28f),
            nightFactor = 1.0f,
            headlightPower = 3.2f
        )
    }

    private fun normalizeVec(x: Float, y: Float, z: Float): FloatArray {
        val l = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-5f)
        return floatArrayOf(x / l, y / l, z / l)
    }
}
