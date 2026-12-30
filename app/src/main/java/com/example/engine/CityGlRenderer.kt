package com.example.engine

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class CarBlip(val x: Float, val z: Float, val isXAxis: Boolean)

data class HudSnapshot(
    val fps: Int = 60,
    val collectedCount: Int = 0,
    val totalCollectibles: Int = WorldData.COLLECTIBLE_ORBS.size,
    val staminaRatio: Float = 1f,
    val isCrouching: Boolean = false,
    val isSprinting: Boolean = false,
    val playerX: Float = WorldData.SPAWN_X,
    val playerZ: Float = WorldData.SPAWN_Z,
    val playerYawDeg: Float = WorldData.SPAWN_YAW_DEG,
    val atmosphereIndex: Int = 0,
    val autoCycle: Boolean = false,
    val currentDistrict: String = "CENTRAL PARK",
    val bannerDistrict: String = "",
    val bannerTriggerId: Int = 0,
    val collectedMask: Int = 0,
    val carBlips: List<CarBlip> = emptyList(),
    val nearestOrbDist: Float = 99f,
    val allCollected: Boolean = false,
    val hasMoved: Boolean = false
)

class GameInputState {
    @Volatile var moveX: Float = 0f
    @Volatile var moveY: Float = 0f
    @Volatile var sprintHeld: Boolean = false
    @Volatile var isPaused: Boolean = false
    @Volatile var touchSensitivity: Float = WorldData.DEFAULT_TOUCH_SENSITIVITY
    @Volatile var autoCycle: Boolean = false

    val kbForward = AtomicBoolean(false)
    val kbBack = AtomicBoolean(false)
    val kbLeft = AtomicBoolean(false)
    val kbRight = AtomicBoolean(false)
    val kbSprint = AtomicBoolean(false)

    private val lock = Any()
    private var lookDeltaX = 0f
    private var lookDeltaY = 0f
    private var jumpQueued = false
    private var crouchToggleQueued = false
    private var respawnQueued = false
    private var resetOrbsQueued = false
    private var pendingAtmosphere: Int? = null
    private var cycleAtmosphereQueued = false

    fun addLookDelta(dx: Float, dy: Float) {
        synchronized(lock) {
            lookDeltaX += dx
            lookDeltaY += dy
        }
    }

    fun queueJump() { synchronized(lock) { jumpQueued = true } }
    fun queueCrouchToggle() { synchronized(lock) { crouchToggleQueued = true } }
    fun queueRespawn() { synchronized(lock) { respawnQueued = true } }
    fun queueResetOrbs() { synchronized(lock) { resetOrbsQueued = true } }
    fun queueCycleAtmosphere() { synchronized(lock) { cycleAtmosphereQueued = true } }
    fun queueSetAtmosphere(index: Int) { synchronized(lock) { pendingAtmosphere = index.coerceIn(0, 2) } }

    data class Consumed(
        val lookX: Float, val lookY: Float,
        val jump: Boolean, val crouchToggle: Boolean,
        val respawn: Boolean, val resetOrbs: Boolean,
        val cycleAtm: Boolean, val setAtm: Int?
    )

    fun consume(): Consumed = synchronized(lock) {
        val c = Consumed(
            lookX = lookDeltaX,
            lookY = lookDeltaY,
            jump = jumpQueued,
            crouchToggle = crouchToggleQueued,
            respawn = respawnQueued,
            resetOrbs = resetOrbsQueued,
            cycleAtm = cycleAtmosphereQueued,
            setAtm = pendingAtmosphere
        )
        lookDeltaX = 0f
        lookDeltaY = 0f
        jumpQueued = false
        crouchToggleQueued = false
        respawnQueued = false
        resetOrbsQueued = false
        cycleAtmosphereQueued = false
        pendingAtmosphere = null
        c
    }
}

private class GpuPrim(
    val meshName: String,
    val vbo: Int,
    val ibo: Int,
    val indexCount: Int,
    val mat: GlbMaterial,
    val glTextureId: Int,
    val isWater: Boolean
)

private class GpuSimpleMesh(
    val vbo: Int,
    val ibo: Int,
    val indexCount: Int
)

private class CarAgent(
    val isXAxis: Boolean,
    var pos: Float,
    val laneCoord: Float,
    val speed: Float,
    val color: FloatArray
)

/**
 * Real-time OpenGL ES renderer for Explorer City.
 * Uses GLSL ES 1.00 shaders & 16-bit indices for 100% compatibility across Android devices & emulators.
 */
class CityGlRenderer(
    private val cityScene: GlbCityScene,
    private val collision: WorldCollision,
    private val audioManager: SimpleAudioManager,
    private val input: GameInputState,
    private val onHudUpdate: (HudSnapshot) -> Unit
) : GLSurfaceView.Renderer {

    // Shader programs
    private var sceneProgram = 0
    private var skyProgram = 0
    private var starProgram = 0

    // Scene shader handles
    private var uMvp = 0
    private var uModel = 0
    private var uCamPos = 0
    private var uSunDir = 0
    private var uSunColor = 0
    private var uSunIntensity = 0
    private var uAmbientSky = 0
    private var uAmbientGround = 0
    private var uFogColor = 0
    private var uFogDensity = 0
    private var uBaseColor = 0
    private var uEmissive = 0
    private var uMetallic = 0
    private var uRoughness = 0
    private var uUseTex = 0
    private var uTex = 0
    private var uIsWater = 0
    private var uTime = 0
    private var aPos = 0
    private var aNorm = 0
    private var aUv = 0

    // Sky shader handles
    private var skyMvp = 0
    private var skyZenith = 0
    private var skyHorizon = 0
    private var skySunDir = 0
    private var skySunColor = 0
    private var skyPos = 0

    // Star shader handles
    private var starMvp = 0
    private var starAlpha = 0
    private var starPos = 0

    // GPU buffers
    private val gpuPrimitives = mutableListOf<GpuPrim>()
    private val uploadedTextures = mutableListOf<Int>()
    private var skyVbo = 0
    private var skyVertCount = 0
    private var starVbo = 0
    private val starCount = 280

    private lateinit var carBodyMesh: GpuSimpleMesh
    private lateinit var carCabinMesh: GpuSimpleMesh
    private lateinit var carWheelMesh: GpuSimpleMesh
    private lateinit var carHeadlightMesh: GpuSimpleMesh
    private lateinit var carTaillightMesh: GpuSimpleMesh
    private lateinit var orbSphereMesh: GpuSimpleMesh
    private lateinit var orbHaloMesh: GpuSimpleMesh

    // Matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val skyViewMatrix = FloatArray(16)
    private val skyVpMatrix = FloatArray(16)

    // Player physics state
    private var playerX = WorldData.SPAWN_X
    private var playerY = WorldData.SPAWN_Y
    private var playerZ = WorldData.SPAWN_Z
    private var velX = 0f
    private var velY = 0f
    private var velZ = 0f
    private var yawDeg = WorldData.SPAWN_YAW_DEG
    private var pitchDeg = 4f // Look slightly upward at the gleaming Downtown skyline!
    private var isGrounded = true
    private var coyoteTimer = WorldData.COYOTE_TIME
    private var isCrouching = false
    private var isSprinting = false
    private var currentHeight = WorldData.STANDING_HEIGHT
    private var currentCamY = WorldData.CAMERA_STANDING_Y
    private var stamina = WorldData.MAX_STAMINA
    private var bobTimer = 0f
    private var lastStepBob = 0f
    private var hasMoved = false

    // World state
    private var presetIndex = 0
    private var autoTimeOfDay = 0.28f
    private var simTime = 0f
    private val cars = mutableListOf<CarAgent>()
    private val collectedOrbs = BooleanArray(WorldData.COLLECTIBLE_ORBS.size)
    private var collectedCount = 0
    private var currentDistrictId = "park"
    private var currentDistrictName = "CENTRAL PARK"
    private var bannerDistrict = "CENTRAL PARK"
    private var bannerTriggerId = 1

    // Timing & FPS
    private var lastFrameNs = 0L
    private var fpsAccum = 0f
    private var fpsFrames = 0
    private var currentFps = 60
    private var hudEmitAccum = 0f
    private var allCollectedNotified = false

    init {
        initTraffic()
    }

    private fun initTraffic() {
        cars.clear()
        val rng = Random(42)
        var colorIdx = 0
        for (rz in WorldData.ROAD_Z) {
            for (i in 0 until WorldData.CARS_PER_ROAD) {
                val dir = if (i % 2 == 0) 1f else -1f
                val laneZ = rz + if (dir > 0f) WorldData.CAR_LANE_OFFSET else -WorldData.CAR_LANE_OFFSET
                val startX = rng.nextFloat() * 260f - 130f
                val speed = dir * (WorldData.CAR_MIN_SPEED + rng.nextFloat() * (WorldData.CAR_MAX_SPEED - WorldData.CAR_MIN_SPEED))
                cars.add(CarAgent(true, startX, laneZ, speed, WorldData.CAR_COLORS[colorIdx++ % WorldData.CAR_COLORS.size]))
            }
        }
        for (rx in WorldData.ROAD_X) {
            for (i in 0 until WorldData.CARS_PER_ROAD) {
                val dir = if (i % 2 == 0) 1f else -1f
                val laneX = rx + if (dir > 0f) -WorldData.CAR_LANE_OFFSET else WorldData.CAR_LANE_OFFSET
                val startZ = rng.nextFloat() * 260f - 130f
                val speed = dir * (WorldData.CAR_MIN_SPEED + rng.nextFloat() * (WorldData.CAR_MAX_SPEED - WorldData.CAR_MIN_SPEED))
                cars.add(CarAgent(false, startZ, laneX, speed, WorldData.CAR_COLORS[colorIdx++ % WorldData.CAR_COLORS.size]))
            }
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE) // Safe for single-sided/mixed-winding imported GLB meshes

        sceneProgram = createProgram(SCENE_VERT, SCENE_FRAG)
        skyProgram = createProgram(SKY_VERT, SKY_FRAG)
        starProgram = createProgram(STAR_VERT, STAR_FRAG)

        // Scene uniforms & attributes
        aPos = GLES20.glGetAttribLocation(sceneProgram, "aPos")
        aNorm = GLES20.glGetAttribLocation(sceneProgram, "aNorm")
        aUv = GLES20.glGetAttribLocation(sceneProgram, "aUv")
        uMvp = GLES20.glGetUniformLocation(sceneProgram, "uMvp")
        uModel = GLES20.glGetUniformLocation(sceneProgram, "uModel")
        uCamPos = GLES20.glGetUniformLocation(sceneProgram, "uCamPos")
        uSunDir = GLES20.glGetUniformLocation(sceneProgram, "uSunDir")
        uSunColor = GLES20.glGetUniformLocation(sceneProgram, "uSunColor")
        uSunIntensity = GLES20.glGetUniformLocation(sceneProgram, "uSunIntensity")
        uAmbientSky = GLES20.glGetUniformLocation(sceneProgram, "uAmbientSky")
        uAmbientGround = GLES20.glGetUniformLocation(sceneProgram, "uAmbientGround")
        uFogColor = GLES20.glGetUniformLocation(sceneProgram, "uFogColor")
        uFogDensity = GLES20.glGetUniformLocation(sceneProgram, "uFogDensity")
        uBaseColor = GLES20.glGetUniformLocation(sceneProgram, "uBaseColor")
        uEmissive = GLES20.glGetUniformLocation(sceneProgram, "uEmissive")
        uMetallic = GLES20.glGetUniformLocation(sceneProgram, "uMetallic")
        uRoughness = GLES20.glGetUniformLocation(sceneProgram, "uRoughness")
        uUseTex = GLES20.glGetUniformLocation(sceneProgram, "uUseTex")
        uTex = GLES20.glGetUniformLocation(sceneProgram, "uTex")
        uIsWater = GLES20.glGetUniformLocation(sceneProgram, "uIsWater")
        uTime = GLES20.glGetUniformLocation(sceneProgram, "uTime")

        // Sky uniforms
        skyPos = GLES20.glGetAttribLocation(skyProgram, "aPos")
        skyMvp = GLES20.glGetUniformLocation(skyProgram, "uMvp")
        skyZenith = GLES20.glGetUniformLocation(skyProgram, "uZenith")
        skyHorizon = GLES20.glGetUniformLocation(skyProgram, "uHorizon")
        skySunDir = GLES20.glGetUniformLocation(skyProgram, "uSunDir")
        skySunColor = GLES20.glGetUniformLocation(skyProgram, "uSunColor")

        // Star uniforms
        starPos = GLES20.glGetAttribLocation(starProgram, "aPos")
        starMvp = GLES20.glGetUniformLocation(starProgram, "uMvp")
        starAlpha = GLES20.glGetUniformLocation(starProgram, "uAlpha")

        // Reset lists in case EGL context was lost and recreated
        gpuPrimitives.clear()
        uploadedTextures.clear()

        // Upload GLB textures
        for (bmp in cityScene.textures) {
            uploadedTextures.add(uploadTexture(bmp))
        }

        // Upload GLB primitives (interleaved pos[3] + norm[3] + uv[2] = 8 floats/vert)
        for (prim in cityScene.primitives) {
            val mat = cityScene.materials.getOrElse(prim.materialIndex) {
                GlbMaterial("Default", floatArrayOf(0.8f, 0.8f, 0.8f, 1f), 0f, 0.8f, floatArrayOf(0f, 0f, 0f), false, -1)
            }
            val vertCount = prim.positions.size / 3
            val interleaved = FloatArray(vertCount * 8)
            for (v in 0 until vertCount) {
                val pi = v * 3
                val ui = v * 2
                val oi = v * 8
                interleaved[oi] = prim.positions[pi]
                interleaved[oi + 1] = prim.positions[pi + 1]
                interleaved[oi + 2] = prim.positions[pi + 2]
                interleaved[oi + 3] = prim.normals[pi]
                interleaved[oi + 4] = prim.normals[pi + 1]
                interleaved[oi + 5] = prim.normals[pi + 2]
                interleaved[oi + 6] = prim.uvs[ui]
                interleaved[oi + 7] = prim.uvs[ui + 1]
            }
            val vbo = createFloatVbo(interleaved)
            val shortIdx = ShortArray(prim.indices.size) { prim.indices[it].toShort() }
            val ibo = createShortIbo(shortIdx)
            val texId = if (mat.textureIndex in uploadedTextures.indices) uploadedTextures[mat.textureIndex] else 0
            gpuPrimitives.add(GpuPrim(prim.meshName, vbo, ibo, prim.indices.size, mat, texId, prim.isWater))
        }

        // Upload sky dome
        val skyVerts = ProceduralGeometry.createSkyDome()
        skyVertCount = skyVerts.size / 3
        skyVbo = createFloatVbo(skyVerts)

        // Upload starfield
        val starRng = Random(1337)
        val starVerts = FloatArray(starCount * 3)
        for (i in 0 until starCount) {
            val theta = starRng.nextFloat() * 2f * PI.toFloat()
            val phi = (0.06f + starRng.nextFloat() * 0.43f) * PI.toFloat() // upper hemisphere
            val r = 380f
            starVerts[i * 3] = r * sin(phi) * cos(theta)
            starVerts[i * 3 + 1] = r * cos(phi)
            starVerts[i * 3 + 2] = r * sin(phi) * sin(theta)
        }
        starVbo = createFloatVbo(starVerts)

        // Upload procedural car & collectible meshes
        carBodyMesh = uploadSimpleMesh(ProceduralGeometry.createBox(0f, 0.78f, 0f, 2.05f, 0.92f, 4.35f))
        carCabinMesh = uploadSimpleMesh(ProceduralGeometry.createBox(0f, 1.50f, -0.18f, 1.72f, 0.68f, 2.25f))
        carWheelMesh = uploadSimpleMesh(ProceduralGeometry.createBox(0f, 0.34f, 0f, 0.38f, 0.68f, 0.68f))
        carHeadlightMesh = uploadSimpleMesh(ProceduralGeometry.createBox(0f, 0.82f, 2.19f, 1.56f, 0.22f, 0.08f))
        carTaillightMesh = uploadSimpleMesh(ProceduralGeometry.createBox(0f, 0.82f, -2.19f, 1.56f, 0.20f, 0.08f))
        orbSphereMesh = uploadSimpleMesh(ProceduralGeometry.createSphere(0.56f, 14, 20))
        orbHaloMesh = uploadSimpleMesh(ProceduralGeometry.createTorus(0.86f, 0.06f, 28, 8))

        lastFrameNs = System.nanoTime()
        emitHudSnapshot()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1)
        Matrix.perspectiveM(projMatrix, 0, 64f, aspect, 0.15f, 620f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val rawDt = if (lastFrameNs == 0L) 1f / 60f else (now - lastFrameNs) / 1_000_000_000f
        lastFrameNs = now
        val dt = rawDt.coerceIn(0.001f, 0.05f)

        // FPS counter (0.5s window matching MobileHUDBuilder.cs)
        fpsFrames++
        fpsAccum += rawDt
        if (fpsAccum >= 0.5f) {
            currentFps = (fpsFrames / fpsAccum).toInt().coerceIn(1, 240)
            fpsFrames = 0
            fpsAccum = 0f
        }

        val consumed = input.consume()
        handleQueuedCommands(consumed)

        if (!input.isPaused) {
            simTime += dt
            updateAutoCycle(dt)
            updatePlayerLook(consumed.lookX, consumed.lookY)
            updatePlayerMovement(dt, consumed.jump, consumed.crouchToggle)
            updateTraffic(dt)
            updateCollectibles()
            updateDistrictTriggers()
        }

        renderScene()

        hudEmitAccum += rawDt
        if (hudEmitAccum >= 0.045f) { // ~22 Hz smooth UI updates
            hudEmitAccum = 0f
            emitHudSnapshot()
        }
    }

    private fun handleQueuedCommands(c: GameInputState.Consumed) {
        if (c.cycleAtm) {
            presetIndex = (presetIndex + 1) % WorldData.PRESETS.size
            autoTimeOfDay = when (presetIndex) {
                0 -> 0.28f
                1 -> 0.55f
                else -> 0.85f
            }
            emitHudSnapshot()
        }
        c.setAtm?.let {
            presetIndex = it
            autoTimeOfDay = when (it) {
                0 -> 0.28f
                1 -> 0.55f
                else -> 0.85f
            }
            emitHudSnapshot()
        }
        if (c.respawn) {
            respawnPlayer()
            emitHudSnapshot()
        }
        if (c.resetOrbs) {
            collectedOrbs.fill(false)
            collectedCount = 0
            allCollectedNotified = false
            emitHudSnapshot()
        }
    }

    private fun respawnPlayer() {
        playerX = WorldData.SPAWN_X
        playerY = WorldData.SPAWN_Y
        playerZ = WorldData.SPAWN_Z
        velX = 0f; velY = 0f; velZ = 0f
        yawDeg = WorldData.SPAWN_YAW_DEG
        pitchDeg = 4f
        stamina = WorldData.MAX_STAMINA
        isCrouching = false
        isSprinting = false
        currentDistrictId = "park"
        currentDistrictName = "CENTRAL PARK"
        bannerDistrict = "CENTRAL PARK"
        bannerTriggerId++
    }

    private fun updateAutoCycle(dt: Float) {
        if (!input.autoCycle) return
        autoTimeOfDay = (autoTimeOfDay + dt / WorldData.FULL_DAY_SECONDS) % 1f
        presetIndex = when {
            autoTimeOfDay < 0.45f -> 0
            autoTimeOfDay < 0.65f -> 1
            else -> 2
        }
    }

    private fun updatePlayerLook(dx: Float, dy: Float) {
        val sens = input.touchSensitivity
        if (abs(dx) > 0.001f) {
            yawDeg = (yawDeg + dx * sens) % 360f
        }
        if (abs(dy) > 0.001f) {
            pitchDeg = (pitchDeg - dy * sens).coerceIn(-WorldData.MAX_PITCH_DEG, WorldData.MAX_PITCH_DEG)
        }
    }

    private fun updatePlayerMovement(dt: Float, jumpQueued: Boolean, crouchToggle: Boolean) {
        if (crouchToggle) {
            isCrouching = !isCrouching
        }

        var inX = input.moveX
        var inY = input.moveY
        if (input.kbLeft.get()) inX -= 1f
        if (input.kbRight.get()) inX += 1f
        if (input.kbForward.get()) inY += 1f
        if (input.kbBack.get()) inY -= 1f

        val inMagSq = inX * inX + inY * inY
        if (inMagSq > 1f) {
            val inv = 1f / sqrt(inMagSq)
            inX *= inv
            inY *= inv
        }
        val isMoving = inMagSq > 0.02f
        if (isMoving) hasMoved = true

        val wantsSprint = (input.sprintHeld || input.kbSprint.get()) && isMoving && !isCrouching && inY > 0.1f
        if (wantsSprint && stamina > 2f) {
            isSprinting = true
            stamina = (stamina - WorldData.STAMINA_DRAIN_PER_SEC * dt).coerceAtLeast(0f)
        } else {
            isSprinting = false
            stamina = (stamina + WorldData.STAMINA_REGEN_PER_SEC * dt).coerceAtMost(WorldData.MAX_STAMINA)
        }

        val targetSpeed = when {
            isCrouching -> WorldData.CROUCH_SPEED
            isSprinting -> WorldData.SPRINT_SPEED
            else -> WorldData.WALK_SPEED
        }

        val yawRad = Math.toRadians(yawDeg.toDouble())
        val fwdX = sin(yawRad).toFloat()
        val fwdZ = -cos(yawRad).toFloat()
        val rightX = cos(yawRad).toFloat()
        val rightZ = sin(yawRad).toFloat()

        val desiredX = (rightX * inX + fwdX * inY) * targetSpeed
        val desiredZ = (rightZ * inX + fwdZ * inY) * targetSpeed

        val lerpFactor = (WorldData.ACCELERATION * dt).coerceIn(0f, 1f)
        velX += (desiredX - velX) * lerpFactor
        velZ += (desiredZ - velZ) * lerpFactor

        // Grounding & coyote time
        if (isGrounded) {
            coyoteTimer = WorldData.COYOTE_TIME
            if (velY < 0f) velY = -2.2f
        } else {
            coyoteTimer -= dt
        }

        if (jumpQueued && coyoteTimer > 0f) {
            velY = sqrt(WorldData.JUMP_HEIGHT * -2f * WorldData.GRAVITY)
            coyoteTimer = 0f
            isGrounded = false
            isCrouching = false
            audioManager.playJump()
        }

        velY += WorldData.GRAVITY * dt

        val desiredH = if (isCrouching) WorldData.CROUCHING_HEIGHT else WorldData.STANDING_HEIGHT
        currentHeight += (desiredH - currentHeight) * (10f * dt).coerceIn(0f, 1f)

        // Move horizontally and slide cleanly against walls
        val nextX = playerX + velX * dt
        val nextZ = playerZ + velZ * dt
        val resolved = collision.resolveWalls(nextX, playerY, nextZ, WorldData.PLAYER_RADIUS, currentHeight)
        playerX = resolved.first
        playerZ = resolved.second

        // Move vertically and resolve floor
        val nextY = playerY + velY * dt
        val groundY = collision.queryGroundHeight(playerX, playerZ, playerY, WorldData.STEP_OFFSET)
        if (groundY.isFinite() && nextY <= groundY && velY <= 0.1f) {
            playerY = groundY
            velY = 0f
            isGrounded = true
        } else if (groundY.isFinite() && isGrounded && (playerY - groundY) in 0f..0.42f && velY <= 0f) {
            // Smoothly stick down shallow bridge slopes / curbs
            playerY = groundY
            velY = -1.5f
        } else {
            playerY = nextY
            isGrounded = false
        }

        // Safety respawn if falling into river or off world edge
        if (playerY < WorldData.FALL_RESPAWN_Y) {
            respawnPlayer()
        }

        // Smooth camera height & head bob + procedural footsteps
        val baseCamY = if (isCrouching) WorldData.CAMERA_CROUCHING_Y else WorldData.CAMERA_STANDING_Y
        var bobOffset = 0f
        if (isGrounded && isMoving) {
            val speedMult = if (isSprinting) 1.38f else if (isCrouching) 0.65f else 1f
            bobTimer += dt * WorldData.BOB_FREQUENCY * speedMult
            val s = sin(bobTimer)
            bobOffset = s * WorldData.BOB_AMPLITUDE * speedMult
            if (lastStepBob >= -0.7f && s < -0.7f) {
                audioManager.playFootstep(isSprinting)
            }
            lastStepBob = s
        } else {
            bobTimer = 0f
            lastStepBob = 0f
        }
        currentCamY += ((baseCamY + bobOffset) - currentCamY) * (12f * dt).coerceIn(0f, 1f)
    }

    private fun updateTraffic(dt: Float) {
        val playerPushRadius = 2.15f
        for (car in cars) {
            car.pos += car.speed * dt
            if (car.pos > WorldData.CAR_WRAP_BOUND) car.pos = -WorldData.CAR_WRAP_BOUND
            if (car.pos < -WorldData.CAR_WRAP_BOUND) car.pos = WorldData.CAR_WRAP_BOUND

            val cx = if (car.isXAxis) car.pos else car.laneCoord
            val cz = if (car.isXAxis) car.laneCoord else car.pos

            // Gentle knockback bump if player steps into moving traffic
            val dx = playerX - cx
            val dz = playerZ - cz
            if (abs(dx) < playerPushRadius && abs(dz) < playerPushRadius && playerY < 2.2f) {
                val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
                val nx = dx / dist
                val nz = dz / dist
                playerX += nx * 1.6f
                playerZ += nz * 1.6f
                velX += nx * 6.5f
                velZ += nz * 6.5f
                velY = 3.2f
                isGrounded = false
                audioManager.playJump()
            }
        }
    }

    private fun updateCollectibles() {
        val orbs = WorldData.COLLECTIBLE_ORBS
        for (i in orbs.indices) {
            if (collectedOrbs[i]) continue
            val p = orbs[i]
            val dx = playerX - p.x
            val dz = playerZ - p.z
            val dy = (playerY + currentHeight * 0.5f) - p.y
            if (dx * dx + dz * dz <= 2.35f * 2.35f && abs(dy) <= 2.6f) {
                collectedOrbs[i] = true
                collectedCount++
                audioManager.playPickup()
                if (collectedCount >= orbs.size && !allCollectedNotified) {
                    allCollectedNotified = true
                    audioManager.playVictory()
                }
                emitHudSnapshot()
            }
        }
    }

    private fun updateDistrictTriggers() {
        for (zone in WorldData.DISTRICTS) {
            if (zone.contains(playerX, playerY + 1.0f, playerZ)) {
                if (currentDistrictId != zone.id) {
                    currentDistrictId = zone.id
                    currentDistrictName = zone.displayName
                    bannerDistrict = zone.displayName
                    bannerTriggerId++
                    emitHudSnapshot()
                }
                break
            }
        }
    }

    private fun renderScene() {
        val preset = WorldData.PRESETS[presetIndex]
        GLES20.glClearColor(preset.fogColor[0], preset.fogColor[1], preset.fogColor[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val camX = playerX
        val camY = playerY + currentCamY
        val camZ = playerZ

        val yawRad = Math.toRadians(yawDeg.toDouble())
        val pitchRad = Math.toRadians(pitchDeg.toDouble())
        val lookX = (cos(pitchRad) * sin(yawRad)).toFloat()
        val lookY = sin(pitchRad).toFloat()
        val lookZ = (-cos(pitchRad) * cos(yawRad)).toFloat()

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, camX + lookX, camY + lookY, camZ + lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // 1. Sky dome (no depth write)
        Matrix.setLookAtM(skyViewMatrix, 0, 0f, 0f, 0f, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(skyVpMatrix, 0, projMatrix, 0, skyViewMatrix, 0)

        GLES20.glDepthMask(false)
        GLES20.glUseProgram(skyProgram)
        GLES20.glUniformMatrix4fv(skyMvp, 1, false, skyVpMatrix, 0)
        GLES20.glUniform3fv(skyZenith, 1, preset.skyZenith, 0)
        GLES20.glUniform3fv(skyHorizon, 1, preset.skyHorizon, 0)
        GLES20.glUniform3fv(skySunDir, 1, preset.sunDir, 0)
        GLES20.glUniform3fv(skySunColor, 1, preset.sunDiscColor, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, skyVbo)
        GLES20.glEnableVertexAttribArray(skyPos)
        GLES20.glVertexAttribPointer(skyPos, 3, GLES20.GL_FLOAT, false, 0, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, skyVertCount)
        GLES20.glDisableVertexAttribArray(skyPos)

        // 2. Twinkling night / twilight stars
        if (preset.starAlpha > 0.02f) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glUseProgram(starProgram)
            GLES20.glUniformMatrix4fv(starMvp, 1, false, skyVpMatrix, 0)
            GLES20.glUniform1f(starAlpha, preset.starAlpha * (0.85f + 0.15f * sin(simTime * 1.4f)))
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, starVbo)
            GLES20.glEnableVertexAttribArray(starPos)
            GLES20.glVertexAttribPointer(starPos, 3, GLES20.GL_FLOAT, false, 0, 0)
            GLES20.glDrawArrays(GLES20.GL_POINTS, 0, starCount)
            GLES20.glDisableVertexAttribArray(starPos)
            GLES20.glDisable(GLES20.GL_BLEND)
        }
        GLES20.glDepthMask(true)

        // 3. Setup main scene shader uniforms
        GLES20.glUseProgram(sceneProgram)
        GLES20.glUniform3f(uCamPos, camX, camY, camZ)
        GLES20.glUniform3fv(uSunDir, 1, preset.sunDir, 0)
        GLES20.glUniform3fv(uSunColor, 1, preset.sunColor, 0)
        GLES20.glUniform1f(uSunIntensity, preset.sunIntensity)
        GLES20.glUniform3fv(uAmbientSky, 1, preset.ambientSky, 0)
        GLES20.glUniform3fv(uAmbientGround, 1, preset.ambientGround, 0)
        GLES20.glUniform3fv(uFogColor, 1, preset.fogColor, 0)
        GLES20.glUniform1f(uFogDensity, preset.fogDensity)
        GLES20.glUniform1f(uTime, simTime)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(uTex, 0)

        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glEnableVertexAttribArray(aNorm)
        GLES20.glEnableVertexAttribArray(aUv)

        // Draw opaque city GLB geometry
        Matrix.setIdentityM(modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, vpMatrix, 0)
        GLES20.glUniform1i(uIsWater, 0)

        for (p in gpuPrimitives) {
            if (p.isWater) continue
            drawGlbPrim(p, preset.emissiveBoost)
        }

        // Draw AI Traffic Cars
        drawTrafficCars(preset.emissiveBoost)

        // Draw Glowing City Orbs & compass halos
        drawCollectibleOrbs()

        // Draw translucent animated Water surfaces last
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        Matrix.setIdentityM(modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, vpMatrix, 0)
        GLES20.glUniform1i(uIsWater, 1)
        for (p in gpuPrimitives) {
            if (!p.isWater) continue
            drawGlbPrim(p, preset.emissiveBoost)
        }
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNorm)
        GLES20.glDisableVertexAttribArray(aUv)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun drawGlbPrim(p: GpuPrim, emissiveBoost: Float) {
        val m = p.mat
        GLES20.glUniform4fv(uBaseColor, 1, m.baseColor, 0)
        GLES20.glUniform3f(uEmissive, m.emissive[0] * emissiveBoost, m.emissive[1] * emissiveBoost, m.emissive[2] * emissiveBoost)
        GLES20.glUniform1f(uMetallic, m.metallic)
        GLES20.glUniform1f(uRoughness, m.roughness)
        if (p.glTextureId != 0) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, p.glTextureId)
            GLES20.glUniform1i(uUseTex, 1)
        } else {
            GLES20.glUniform1i(uUseTex, 0)
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, p.vbo)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 32, 0)
        GLES20.glVertexAttribPointer(aNorm, 3, GLES20.GL_FLOAT, false, 32, 12)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 32, 24)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, p.ibo)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, p.indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
    }

    private fun drawTrafficCars(emissiveBoost: Float) {
        GLES20.glDisableVertexAttribArray(aUv)
        GLES20.glUniform1i(uUseTex, 0)
        GLES20.glUniform1i(uIsWater, 0)
        val headlightGlow = 0.7f + emissiveBoost * 0.9f
        val taillightGlow = 0.6f + emissiveBoost * 0.8f

        val wheelOffsets = arrayOf(
            floatArrayOf(-1.02f, 0f, 1.25f),
            floatArrayOf(1.02f, 0f, 1.25f),
            floatArrayOf(-1.02f, 0f, -1.25f),
            floatArrayOf(1.02f, 0f, -1.25f)
        )

        for (car in cars) {
            val x = if (car.isXAxis) car.pos else car.laneCoord
            val z = if (car.isXAxis) car.laneCoord else car.pos
            val rotY = if (car.isXAxis) {
                if (car.speed > 0f) 90f else -90f
            } else {
                if (car.speed > 0f) 0f else 180f
            }
            // Bridge arch slight lift across X ∈ [42, 82]
            val groundLift = if (x in 38f..86f) 1.48f * sin(((x - 38f) / 48f) * PI).toFloat().coerceAtLeast(0f) else 0f

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, x, 0.12f + groundLift, z)
            Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)

            // Body
            drawSimpleMesh(carBodyMesh, car.color[0], car.color[1], car.color[2], 1f, 0f, 0f, 0f, 0.45f, 0.35f)
            // Cabin glass
            drawSimpleMesh(carCabinMesh, 0.12f, 0.17f, 0.25f, 1f, 0f, 0f, 0f, 0.72f, 0.22f)
            // Headlights
            drawSimpleMesh(carHeadlightMesh, 1f, 0.96f, 0.80f, 1f, 1f * headlightGlow, 0.93f * headlightGlow, 0.65f * headlightGlow, 0f, 0.2f)
            // Taillights
            drawSimpleMesh(carTaillightMesh, 1f, 0.18f, 0.16f, 1f, 1f * taillightGlow, 0.15f * taillightGlow, 0.12f * taillightGlow, 0f, 0.2f)

            // Wheels
            val wheelMat = FloatArray(16)
            val wheelMvp = FloatArray(16)
            for (wo in wheelOffsets) {
                Matrix.translateM(wheelMat, 0, modelMatrix, 0, wo[0], wo[1], wo[2])
                Matrix.multiplyMM(wheelMvp, 0, vpMatrix, 0, wheelMat, 0)
                GLES20.glUniformMatrix4fv(uModel, 1, false, wheelMat, 0)
                GLES20.glUniformMatrix4fv(uMvp, 1, false, wheelMvp, 0)
                drawSimpleMesh(carWheelMesh, 0.10f, 0.11f, 0.13f, 1f, 0f, 0f, 0f, 0.1f, 0.85f)
            }
        }
        GLES20.glEnableVertexAttribArray(aUv)
    }

    private fun drawCollectibleOrbs() {
        GLES20.glDisableVertexAttribArray(aUv)
        GLES20.glUniform1i(uUseTex, 0)
        GLES20.glUniform1i(uIsWater, 0)
        val pulse = 0.85f + 0.25f * sin(simTime * 4.2f)

        for (i in WorldData.COLLECTIBLE_ORBS.indices) {
            if (collectedOrbs[i]) continue
            val p = WorldData.COLLECTIBLE_ORBS[i]
            val bobY = p.y + sin(simTime * 2.4f + i * 0.9f) * 0.28f

            // Glowing golden core sphere
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, bobY, p.z)
            Matrix.rotateM(modelMatrix, 0, simTime * 90f, 0f, 1f, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
            drawSimpleMesh(orbSphereMesh, 1.0f, 0.86f, 0.20f, 1f, 1.0f * pulse, 0.72f * pulse, 0.14f * pulse, 0.4f, 0.2f)

            // Tilted spinning compass halo ring
            Matrix.rotateM(modelMatrix, 0, 28f, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, simTime * 130f, 0f, 1f, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
            drawSimpleMesh(orbHaloMesh, 0.22f, 0.78f, 1.0f, 1f, 0.25f * pulse, 0.82f * pulse, 1.0f * pulse, 0.6f, 0.25f)
        }
        GLES20.glEnableVertexAttribArray(aUv)
    }

    private fun drawSimpleMesh(
        mesh: GpuSimpleMesh,
        r: Float, g: Float, b: Float, a: Float,
        er: Float, eg: Float, eb: Float,
        metallic: Float, roughness: Float
    ) {
        GLES20.glUniform4f(uBaseColor, r, g, b, a)
        GLES20.glUniform3f(uEmissive, er, eg, eb)
        GLES20.glUniform1f(uMetallic, metallic)
        GLES20.glUniform1f(uRoughness, roughness)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, mesh.vbo)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, 0)
        GLES20.glVertexAttribPointer(aNorm, 3, GLES20.GL_FLOAT, false, 24, 12)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, mesh.ibo)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, mesh.indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
    }

    private fun emitHudSnapshot() {
        var mask = 0
        var nearestDist = 999f
        for (i in WorldData.COLLECTIBLE_ORBS.indices) {
            if (collectedOrbs[i]) {
                mask = mask or (1 shl i)
            } else {
                val p = WorldData.COLLECTIBLE_ORBS[i]
                val dx = p.x - playerX
                val dz = p.z - playerZ
                val d = sqrt(dx * dx + dz * dz)
                if (d < nearestDist) nearestDist = d
            }
        }
        val blips = cars.map { car ->
            CarBlip(
                x = if (car.isXAxis) car.pos else car.laneCoord,
                z = if (car.isXAxis) car.laneCoord else car.pos,
                isXAxis = car.isXAxis
            )
        }
        onHudUpdate(
            HudSnapshot(
                fps = currentFps,
                collectedCount = collectedCount,
                totalCollectibles = WorldData.COLLECTIBLE_ORBS.size,
                staminaRatio = (stamina / WorldData.MAX_STAMINA).coerceIn(0f, 1f),
                isCrouching = isCrouching,
                isSprinting = isSprinting,
                playerX = playerX,
                playerZ = playerZ,
                playerYawDeg = yawDeg,
                atmosphereIndex = presetIndex,
                autoCycle = input.autoCycle,
                currentDistrict = currentDistrictName,
                bannerDistrict = bannerDistrict,
                bannerTriggerId = bannerTriggerId,
                collectedMask = mask,
                carBlips = blips,
                nearestOrbDist = nearestDist,
                allCollected = collectedCount >= WorldData.COLLECTIBLE_ORBS.size,
                hasMoved = hasMoved
            )
        )
    }

    private fun uploadSimpleMesh(mesh: SimpleMesh): GpuSimpleMesh {
        val count = mesh.positions.size / 3
        val data = FloatArray(count * 6)
        for (i in 0 until count) {
            data[i * 6] = mesh.positions[i * 3]
            data[i * 6 + 1] = mesh.positions[i * 3 + 1]
            data[i * 6 + 2] = mesh.positions[i * 3 + 2]
            data[i * 6 + 3] = mesh.normals[i * 3]
            data[i * 6 + 4] = mesh.normals[i * 3 + 1]
            data[i * 6 + 5] = mesh.normals[i * 3 + 2]
        }
        val vbo = createFloatVbo(data)
        val ibo = createShortIbo(ShortArray(mesh.indices.size) { mesh.indices[it].toShort() })
        return GpuSimpleMesh(vbo, ibo, mesh.indices.size)
    }

    private fun createFloatVbo(data: FloatArray): Int {
        val ids = IntArray(1)
        GLES20.glGenBuffers(1, ids, 0)
        val fb: FloatBuffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(data).position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0])
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.size * 4, fb, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        return ids[0]
    }

    private fun createShortIbo(data: ShortArray): Int {
        val ids = IntArray(1)
        GLES20.glGenBuffers(1, ids, 0)
        val sb: ShortBuffer = ByteBuffer.allocateDirect(data.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        sb.put(data).position(0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ids[0])
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, data.size * 2, sb, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        return ids[0]
    }

    private fun uploadTexture(bmp: Bitmap): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        return ids[0]
    }

    private fun createProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        require(linkStatus[0] != 0) { "Shader link failed: ${GLES20.glGetProgramInfoLog(prog)}" }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        require(ok[0] != 0) { "Shader compile failed: ${GLES20.glGetShaderInfoLog(s)}" }
        return s
    }

    companion object {
        private const val SCENE_VERT = """
            attribute vec3 aPos;
            attribute vec3 aNorm;
            attribute vec2 aUv;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec2 vUv;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vWorldPos = wp.xyz;
                vNormal = mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNorm;
                vUv = aUv;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val SCENE_FRAG = """
            precision mediump float;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec2 vUv;
            uniform vec3 uCamPos;
            uniform vec3 uSunDir;
            uniform vec3 uSunColor;
            uniform float uSunIntensity;
            uniform vec3 uAmbientSky;
            uniform vec3 uAmbientGround;
            uniform vec3 uFogColor;
            uniform float uFogDensity;
            uniform vec4 uBaseColor;
            uniform vec3 uEmissive;
            uniform float uMetallic;
            uniform float uRoughness;
            uniform int uUseTex;
            uniform sampler2D uTex;
            uniform int uIsWater;
            uniform float uTime;
            void main() {
                vec3 albedo = uBaseColor.rgb;
                float alpha = uBaseColor.a;
                if (uUseTex == 1) {
                    vec4 tex = texture2D(uTex, vUv);
                    albedo *= tex.rgb;
                    alpha *= tex.a;
                }
                vec3 N = normalize(vNormal);
                vec3 V = normalize(uCamPos - vWorldPos);
                if (uIsWater == 1) {
                    float w1 = sin(vWorldPos.x * 0.45 + uTime * 1.9) * 0.06;
                    float w2 = cos(vWorldPos.z * 0.55 - uTime * 1.6) * 0.06;
                    N = normalize(N + vec3(w1, 0.0, w2));
                    float fresnel = pow(1.0 - max(dot(N, V), 0.0), 3.0);
                    albedo = mix(albedo, uFogColor * 1.08, fresnel * 0.45);
                }
                // Two-sided normal lighting so no backface goes black
                if (dot(N, V) < 0.0) N = -N;
                vec3 L = normalize(uSunDir);
                float ndl = max(dot(N, L), 0.0);
                // Hemisphere ambient
                float hemi = clamp(N.y * 0.5 + 0.5, 0.0, 1.0);
                vec3 ambient = mix(uAmbientGround, uAmbientSky, hemi);
                // Blinn-Phong specular weighted by metallic & roughness
                vec3 H = normalize(L + V);
                float shininess = mix(96.0, 12.0, clamp(uRoughness, 0.0, 1.0));
                float specPower = pow(max(dot(N, H), 0.0), shininess);
                float specStrength = mix(0.14, 0.85, clamp(uMetallic, 0.0, 1.0)) * (1.0 - uRoughness * 0.65);
                vec3 specular = uSunColor * specPower * specStrength * uSunIntensity;
                // Subtle glass window reflection boost
                if (uMetallic > 0.55 && uIsWater == 0) {
                    float f = pow(1.0 - max(dot(N, V), 0.0), 2.5);
                    specular += uAmbientSky * f * 0.35;
                }
                vec3 col = albedo * (ambient + uSunColor * ndl * uSunIntensity) + specular + uEmissive;
                // Exponential-squared distance fog matching DayNightCycle.cs
                float dist = length(uCamPos - vWorldPos);
                float fogArg = dist * uFogDensity;
                float fogFactor = clamp(exp(-(fogArg * fogArg)), 0.0, 1.0);
                col = mix(uFogColor, col, fogFactor);
                gl_FragColor = vec4(col, alpha);
            }
        """

        private const val SKY_VERT = """
            attribute vec3 aPos;
            uniform mat4 uMvp;
            varying vec3 vDir;
            void main() {
                vDir = normalize(aPos);
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val SKY_FRAG = """
            precision mediump float;
            varying vec3 vDir;
            uniform vec3 uZenith;
            uniform vec3 uHorizon;
            uniform vec3 uSunDir;
            uniform vec3 uSunColor;
            void main() {
                float h = clamp(vDir.y, 0.0, 1.0);
                vec3 col = mix(uHorizon, uZenith, pow(h, 0.55));
                float sunDot = max(dot(normalize(vDir), normalize(uSunDir)), 0.0);
                float sunGlow = pow(sunDot, 16.0) * 0.28 + pow(sunDot, 220.0) * 1.15;
                col += uSunColor * sunGlow;
                gl_FragColor = vec4(col, 1.0);
            }
        """

        private const val STAR_VERT = """
            attribute vec3 aPos;
            uniform mat4 uMvp;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
                gl_PointSize = 2.4;
            }
        """

        private const val STAR_FRAG = """
            precision mediump float;
            uniform float uAlpha;
            void main() {
                gl_FragColor = vec4(0.92, 0.95, 1.0, uAlpha);
            }
        """
    }
}
