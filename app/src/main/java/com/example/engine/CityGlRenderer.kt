package com.example.engine

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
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

data class CarBlip(val x: Float, val z: Float, val isXAxis: Boolean, val isAuto: Boolean = false)

data class HudSnapshot(
    val fps: Int = 60,
    val collectedCount: Int = 0,
    val totalCollectibles: Int = WorldData.COLLECTIBLE_ORBS.size,
    val staminaRatio: Float = 1f,
    val isCrouching: Boolean = false,
    val isSprinting: Boolean = false,
    val isThirdPerson: Boolean = true,
    val playerX: Float = WorldData.SPAWN_X,
    val playerZ: Float = WorldData.SPAWN_Z,
    val playerYawDeg: Float = WorldData.SPAWN_YAW_DEG,
    val atmosphereIndex: Int = 1, // Starts at dramatic SUNSET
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
    @Volatile var isThirdPerson: Boolean = true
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

    fun addLookDelta(dx: Float, dy: Float) { synchronized(lock) { lookDeltaX += dx; lookDeltaY += dy } }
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
        val c = Consumed(lookDeltaX, lookDeltaY, jumpQueued, crouchToggleQueued, respawnQueued, resetOrbsQueued, cycleAtmosphereQueued, pendingAtmosphere)
        lookDeltaX = 0f; lookDeltaY = 0f
        jumpQueued = false; crouchToggleQueued = false
        respawnQueued = false; resetOrbsQueued = false
        cycleAtmosphereQueued = false; pendingAtmosphere = null
        c
    }
}

private class GpuPrim(
    val meshName: String,
    val vbo: Int,
    val ibo: Int,
    val indexCount: Int,
    val indexType: Int,
    val mat: GlbMaterial,
    val glTextureId: Int,
    val isWater: Boolean
)

private class GpuSimpleMesh(val vbo: Int, val ibo: Int, val indexCount: Int, val indexType: Int)

private class VehicleAgent(
    val isXAxis: Boolean,
    val isAuto: Boolean,
    var pos: Float,
    val laneCoord: Float,
    val speed: Float,
    val color: FloatArray,
    val stripeColor: FloatArray,
    var wheelAngleDeg: Float = 0f,
    var exhaustTimer: Float = 0f
)

/**
 * Velocity Simulator OpenGL ES 3.0 Renderer.
 * Implements Cook-Torrance PBR, 1024x1024 PCF Shadow Mapping, Planar Water Reflections,
 * Screen-Space Reflections (SSR), Hardware Instancing (Boids + bollards), Volumetric Sunset Shafts,
 * Particle System, Sculpted Sports Cars, Auto-Rickshaws, Articulated NPCs & 1P/3P Player Character.
 */
class CityGlRenderer(
    private val cityScene: GlbCityScene,
    private val collision: WorldCollision,
    private val audioManager: SimpleAudioManager,
    private val input: GameInputState,
    private val onHudUpdate: (HudSnapshot) -> Unit
) : GLSurfaceView.Renderer {

    // Programs
    private var depthProg = 0
    private var pbrProg = 0
    private var instProg = 0
    private var volProg = 0
    private var partProg = 0
    private var skyProg = 0
    private var starProg = 0

    // FBOs for Shadow Map, Planar Reflection, and Screen-Space Reflection (SSR)
    private var shadowFbo = 0
    private var shadowTex = 0
    private val shadowSize = 1024

    private var planarFbo = 0
    private var planarTex = 0
    private var planarDepthRb = 0
    private val reflW = 512
    private val reflH = 288

    private var ssrFbo = 0
    private var ssrTex = 0
    private var ssrDepthRb = 0
    private var hasShadowFbo = false
    private var hasPlanarFbo = false
    private var hasSsrFbo = false

    private var screenW = 1280
    private var screenH = 720

    // Shader uniform locations (PBR)
    private var uLightMvp = 0
    private var uMvp = 0; private var uModel = 0; private var uLightVp = 0; private var uReflVp = 0
    private var uCamPos = 0; private var uSunDir = 0; private var uSunColor = 0; private var uSunIntensity = 0
    private var uAmbientSky = 0; private var uAmbientGround = 0; private var uFogColor = 0; private var uFogDensity = 0
    private var uBaseColor = 0; private var uEmissive = 0; private var uMetallic = 0; private var uRoughness = 0
    private var uUseTex = 0; private var uTex = 0
    private var uHasShadow = 0; private var uShadowMap = 0
    private var uHasPlanarRefl = 0; private var uPlanarReflMap = 0
    private var uHasSsr = 0; private var uSsrColorMap = 0
    private var uWaterMode = 0; private var uIsFoliage = 0; private var uIsSand = 0
    private var uIsSunset = 0; private var uTime = 0
    private var uClipY = 0; private var uUseClip = 0; private var uAlphaCutoff = 0

    // Instancing uniforms
    private var instVp = 0; private var instFlapAmp = 0; private var instTime = 0
    private var instCamPos = 0; private var instSunDir = 0; private var instSunColor = 0
    private var instAmbientSky = 0; private var instFogColor = 0; private var instFogDensity = 0; private var instEmissiveAdd = 0

    // Volumetric uniforms
    private var volMvp = 0; private var volModel = 0; private var volCamPos = 0; private var volRayColor = 0; private var volRayAlpha = 0

    // Particle uniforms
    private var partVp = 0; private var partCamPos = 0

    // Sky & Star uniforms
    private var skyMvp = 0; private var skyZenith = 0; private var skyHorizon = 0
    private var skySunDir = 0; private var skySunColor = 0; private var skyTime = 0; private var skyIsSunset = 0
    private var starMvp = 0; private var starAlpha = 0

    // GPU Geometry
    private val gpuPrimitives = mutableListOf<GpuPrim>()
    private val uploadedTextures = mutableListOf<Int>()
    private var skyVbo = 0; private var skyVertCount = 0
    private var starVbo = 0; private val starCount = 320

    // Detailed Sports Car & Auto-Rickshaw GPU meshes
    private lateinit var carBodyMesh: GpuSimpleMesh
    private lateinit var carStripeMesh: GpuSimpleMesh
    private lateinit var carTrimMesh: GpuSimpleMesh
    private lateinit var carGlassMesh: GpuSimpleMesh
    private lateinit var carHeadMesh: GpuSimpleMesh
    private lateinit var carTailMesh: GpuSimpleMesh
    private lateinit var carTireMesh: GpuSimpleMesh
    private lateinit var carRimMesh: GpuSimpleMesh

    private lateinit var autoBodyMesh: GpuSimpleMesh
    private lateinit var autoCanopyMesh: GpuSimpleMesh
    private lateinit var autoFrameMesh: GpuSimpleMesh
    private lateinit var autoGlassMesh: GpuSimpleMesh
    private lateinit var autoIntMesh: GpuSimpleMesh
    private lateinit var autoHeadMesh: GpuSimpleMesh
    private lateinit var autoTailMesh: GpuSimpleMesh
    private lateinit var autoTireMesh: GpuSimpleMesh
    private lateinit var autoRimMesh: GpuSimpleMesh

    // Articulated Character GPU meshes
    private lateinit var humanHeadMesh: GpuSimpleMesh
    private lateinit var humanCapMesh: GpuSimpleMesh
    private lateinit var humanTorsoMesh: GpuSimpleMesh
    private lateinit var humanPackMesh: GpuSimpleMesh
    private lateinit var humanArmMesh: GpuSimpleMesh
    private lateinit var humanLegMesh: GpuSimpleMesh
    private lateinit var humanShoeMesh: GpuSimpleMesh

    // Collectibles & Volumetric cones
    private lateinit var orbSphereMesh: GpuSimpleMesh
    private lateinit var orbHaloMesh: GpuSimpleMesh
    private lateinit var lampConeMesh: GpuSimpleMesh
    private lateinit var sunShaftMesh: GpuSimpleMesh

    // Expanded Island, Golden Beaches, Piers, Surrounding Ocean & Coastal Props
    private lateinit var islandData: IslandWorldData
    private lateinit var islandOuterLandMesh: GpuSimpleMesh
    private lateinit var islandRiverbankMesh: GpuSimpleMesh
    private lateinit var islandBeachSandMesh: GpuSimpleMesh
    private lateinit var islandCoastalRoadMesh: GpuSimpleMesh
    private lateinit var islandCoastalStripeMesh: GpuSimpleMesh
    private lateinit var islandPierDeckMesh: GpuSimpleMesh
    private lateinit var islandPierRailMesh: GpuSimpleMesh
    private lateinit var islandOceanMesh: GpuSimpleMesh
    private lateinit var islandPalmTrunkMesh: GpuSimpleMesh
    private lateinit var islandPalmFrondMesh: GpuSimpleMesh
    private lateinit var islandParkTrunkMesh: GpuSimpleMesh
    private lateinit var islandParkLeafMesh: GpuSimpleMesh
    private lateinit var islandUmbRedMesh: GpuSimpleMesh
    private lateinit var islandUmbBlueMesh: GpuSimpleMesh
    private lateinit var islandUmbPoleMesh: GpuSimpleMesh
    private lateinit var islandLifeguardMesh: GpuSimpleMesh
    private lateinit var islandRockMesh: GpuSimpleMesh

    // Hardware Instancing VAOs / Buffers
    private var boidVao = 0; private var boidIndexCount = 0; private var boidIndexType = GLES30.GL_UNSIGNED_SHORT; private var boidInstPosVbo = 0; private var boidInstYawVbo = 0; private var boidInstColVbo = 0
    private var bollardVao = 0; private var bollardIndexCount = 0; private var bollardIndexType = GLES30.GL_UNSIGNED_SHORT; private var bollardCount = 0

    // Dynamic Particle VBOs
    private var partPosVbo = 0; private var partColVbo = 0; private var partSizeVbo = 0

    // World Systems
    private val boids = BoidsSystem(count = 48)
    private val npcs = NpcSystem()
    private val particles = ParticleSystem(maxParticles = 260)
    private val vehicles = mutableListOf<VehicleAgent>()

    // Reusable scratch matrices & buffers
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val tmpMatrix = FloatArray(16)
    private val tmpMvp = FloatArray(16)
    private val lightProj = FloatArray(16)
    private val lightView = FloatArray(16)
    private val lightVp = FloatArray(16)
    private val reflView = FloatArray(16)
    private val reflVp = FloatArray(16)
    private val skyView = FloatArray(16)
    private val skyVp = FloatArray(16)
    private val charRootMatrix = FloatArray(16)
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

    private val boidPosBuf = FloatArray(boids.count * 4)
    private val boidYawBuf = FloatArray(boids.count * 2)
    private val boidColBuf = FloatArray(boids.count * 3)
    private var boidPosFb: FloatBuffer = allocFloatBuf(boidPosBuf.size)
    private var boidYawFb: FloatBuffer = allocFloatBuf(boidYawBuf.size)
    private var partPosFb: FloatBuffer = allocFloatBuf(particles.maxParticles * 3)
    private var partColFb: FloatBuffer = allocFloatBuf(particles.maxParticles * 4)
    private var partSizeFb: FloatBuffer = allocFloatBuf(particles.maxParticles)

    // Lamp volumetric light cone anchor spots (around Central Park, Bridge & Downtown avenue)
    private val lampSpots = arrayOf(
        floatArrayOf(-45f, 6.0f, 38f), floatArrayOf(-15f, 6.0f, 38f),
        floatArrayOf(-45f, 6.0f, 22f), floatArrayOf(-15f, 6.0f, 22f),
        floatArrayOf(-30f, 6.0f, 8f), floatArrayOf(-6f, 6.0f, -6f),
        floatArrayOf(6f, 6.0f, -6f), floatArrayOf(46f, 6.0f, -5.5f),
        floatArrayOf(62f, 6.2f, 5.5f), floatArrayOf(78f, 6.0f, -5.5f),
        floatArrayOf(94f, 6.0f, -18f), floatArrayOf(108f, 6.0f, -18f)
    )

    // Player physics state
    private var playerX = WorldData.SPAWN_X
    private var playerY = WorldData.SPAWN_Y
    private var playerZ = WorldData.SPAWN_Z
    private var velX = 0f; private var velY = 0f; private var velZ = 0f
    private var yawDeg = WorldData.SPAWN_YAW_DEG
    private var pitchDeg = 3f
    private var isGrounded = true
    private var coyoteTimer = WorldData.COYOTE_TIME
    private var isCrouching = false
    private var isSprinting = false
    private var currentHeight = WorldData.STANDING_HEIGHT
    private var currentCamY = WorldData.CAMERA_STANDING_Y
    private var stamina = WorldData.MAX_STAMINA
    private var bobTimer = 0f
    private var lastStepBob = 0f
    private var playerWalkPhase = 0f
    private var hasMoved = false

    // World state (Starts in dramatic SUNSET preset!)
    private var presetIndex = 1
    private var autoTimeOfDay = 0.55f
    private var simTime = 0f
    private val collectedOrbs = BooleanArray(WorldData.COLLECTIBLE_ORBS.size)
    private var collectedCount = 0
    private var currentDistrictId = "park"
    private var currentDistrictName = "CENTRAL PARK"
    private var bannerDistrict = "CENTRAL PARK"
    private var bannerTriggerId = 1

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
        vehicles.clear()
        val rng = Random(42)
        val stripes = arrayOf(
            floatArrayOf(0.98f, 0.98f, 0.98f),
            floatArrayOf(0.96f, 0.34f, 0.14f),
            floatArrayOf(0.12f, 0.14f, 0.18f),
            floatArrayOf(0.98f, 0.80f, 0.12f)
        )
        var idx = 0
        fun spawnOn(isX: Boolean, laneCoord: Float) {
            for (i in 0 until WorldData.CARS_PER_ROAD) {
                val dir = if (i % 2 == 0) 1f else -1f
                val actualLane = laneCoord + if (isX) (if (dir > 0f) WorldData.CAR_LANE_OFFSET else -WorldData.CAR_LANE_OFFSET)
                else (if (dir > 0f) -WorldData.CAR_LANE_OFFSET else WorldData.CAR_LANE_OFFSET)
                val startPos = rng.nextFloat() * 250f - 125f
                val isAuto = (idx % 3 == 1) // ~1/3 iconic 3-wheel Auto-Rickshaws, ~2/3 sculpted Sports Cars!
                val spdBase = if (isAuto) 7.5f + rng.nextFloat() * 4.0f else WorldData.CAR_MIN_SPEED + rng.nextFloat() * (WorldData.CAR_MAX_SPEED - WorldData.CAR_MIN_SPEED)
                val color = if (isAuto) floatArrayOf(0.08f, 0.56f, 0.30f) else WorldData.CAR_COLORS[idx % WorldData.CAR_COLORS.size]
                vehicles.add(VehicleAgent(isX, isAuto, startPos, actualLane, dir * spdBase, color, stripes[idx % stripes.size]))
                idx++
            }
        }
        for (rz in WorldData.ROAD_Z) spawnOn(true, rz)
        for (rx in WorldData.ROAD_X) spawnOn(false, rx)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        depthProg = createProgram(ShaderLibrary.DEPTH_VERT, ShaderLibrary.DEPTH_FRAG)
        pbrProg = createProgram(ShaderLibrary.PBR_VERT, ShaderLibrary.PBR_FRAG)
        instProg = createProgram(ShaderLibrary.INSTANCED_VERT, ShaderLibrary.INSTANCED_FRAG)
        volProg = createProgram(ShaderLibrary.VOLUMETRIC_VERT, ShaderLibrary.VOLUMETRIC_FRAG)
        partProg = createProgram(ShaderLibrary.PARTICLE_VERT, ShaderLibrary.PARTICLE_FRAG)
        skyProg = createProgram(ShaderLibrary.SKY_VERT, ShaderLibrary.SKY_FRAG)
        starProg = createProgram(ShaderLibrary.STAR_VERT, ShaderLibrary.STAR_FRAG)

        bindUniforms()
        initFramebuffers()

        gpuPrimitives.clear()
        uploadedTextures.clear()
        cityScene.useTextures { bitmaps ->
            for (bmp in bitmaps) {
                if (!bmp.isRecycled) uploadedTextures.add(uploadTexture(bmp))
                else uploadedTextures.add(0)
            }
        }

        for (prim in cityScene.primitives) {
            val mat = cityScene.materials.getOrElse(prim.materialIndex) {
                GlbMaterial("Default", floatArrayOf(0.8f, 0.8f, 0.8f, 1f), 0f, 0.8f, floatArrayOf(0f, 0f, 0f), false, -1)
            }
            val vc = prim.positions.size / 3
            val interleaved = FloatArray(vc * 8)
            for (v in 0 until vc) {
                val p = v * 3; val u = v * 2; val o = v * 8
                interleaved[o] = prim.positions[p]; interleaved[o + 1] = prim.positions[p + 1]; interleaved[o + 2] = prim.positions[p + 2]
                if (p + 2 < prim.normals.size) {
                    interleaved[o + 3] = prim.normals[p]; interleaved[o + 4] = prim.normals[p + 1]; interleaved[o + 5] = prim.normals[p + 2]
                } else {
                    interleaved[o + 3] = 0f; interleaved[o + 4] = 1f; interleaved[o + 5] = 0f
                }
                if (u + 1 < prim.uvs.size) {
                    interleaved[o + 6] = prim.uvs[u]; interleaved[o + 7] = prim.uvs[u + 1]
                } else {
                    interleaved[o + 6] = 0f; interleaved[o + 7] = 0f
                }
            }
            val vbo = createFloatVbo(interleaved)
            val (ibo, indexType) = createIndexBuffer(prim.indices)
            val texId = if (mat.textureIndex in uploadedTextures.indices) uploadedTextures[mat.textureIndex] else 0
            gpuPrimitives.add(GpuPrim(prim.meshName, vbo, ibo, prim.indices.size, indexType, mat, texId, prim.isWater))
        }

        // Sky & stars expanded for massive island & endless ocean horizon
        val skyVerts = ProceduralGeometry.createSkyDome(radius = 1550f)
        skyVertCount = skyVerts.size / 3
        skyVbo = createFloatVbo(skyVerts)

        val starRng = Random(1337)
        val starVerts = FloatArray(starCount * 3)
        for (i in 0 until starCount) {
            val th = starRng.nextFloat() * 2f * PI.toFloat()
            val ph = (0.05f + starRng.nextFloat() * 0.44f) * PI.toFloat()
            val r = 1450f
            starVerts[i * 3] = r * sin(ph) * cos(th)
            starVerts[i * 3 + 1] = r * cos(ph)
            starVerts[i * 3 + 2] = r * sin(ph) * sin(th)
        }
        starVbo = createFloatVbo(starVerts)

        // Upload detailed 3D vehicles, autos, articulated characters & collectibles
        carBodyMesh = uploadSimpleMesh(DetailedModels.sportsCarBody())
        carStripeMesh = uploadSimpleMesh(DetailedModels.sportsCarStripe())
        carTrimMesh = uploadSimpleMesh(DetailedModels.sportsCarTrim())
        carGlassMesh = uploadSimpleMesh(DetailedModels.sportsCarGlass())
        carHeadMesh = uploadSimpleMesh(DetailedModels.sportsCarHeadlights())
        carTailMesh = uploadSimpleMesh(DetailedModels.sportsCarTaillights())
        carTireMesh = uploadSimpleMesh(DetailedModels.wheelTire(0.36f, 0.28f))
        carRimMesh = uploadSimpleMesh(DetailedModels.wheelRim(0.22f, 0.30f))

        autoBodyMesh = uploadSimpleMesh(DetailedModels.autoBodyGreen())
        autoCanopyMesh = uploadSimpleMesh(DetailedModels.autoCanopyYellow())
        autoFrameMesh = uploadSimpleMesh(DetailedModels.autoFrameMetal())
        autoGlassMesh = uploadSimpleMesh(DetailedModels.autoGlass())
        autoIntMesh = uploadSimpleMesh(DetailedModels.autoInteriorAndDriver())
        autoHeadMesh = uploadSimpleMesh(DetailedModels.autoHeadlight())
        autoTailMesh = uploadSimpleMesh(DetailedModels.autoTaillights())
        autoTireMesh = uploadSimpleMesh(DetailedModels.wheelTire(0.26f, 0.18f))
        autoRimMesh = uploadSimpleMesh(DetailedModels.wheelRim(0.14f, 0.20f))

        humanHeadMesh = uploadSimpleMesh(DetailedModels.humanHead())
        humanCapMesh = uploadSimpleMesh(DetailedModels.humanCap())
        humanTorsoMesh = uploadSimpleMesh(DetailedModels.humanTorso())
        humanPackMesh = uploadSimpleMesh(DetailedModels.humanBackpack())
        humanArmMesh = uploadSimpleMesh(DetailedModels.humanArm())
        humanLegMesh = uploadSimpleMesh(DetailedModels.humanLeg())
        humanShoeMesh = uploadSimpleMesh(DetailedModels.humanShoe())

        orbSphereMesh = uploadSimpleMesh(ProceduralGeometry.createSphere(0.56f, 14, 20))
        orbHaloMesh = uploadSimpleMesh(ProceduralGeometry.createTorus(0.88f, 0.06f, 28, 8))
        lampConeMesh = uploadSimpleMesh(DetailedModels.volumetricCone(0.25f, 3.8f, 5.9f, 16))
        sunShaftMesh = uploadSimpleMesh(DetailedModels.volumetricCone(2.6f, 18.0f, 92.0f, 14))

        // Build & upload expanded coastal island, sloping golden beaches, ocean piers, endless ocean & props
        islandData = IslandBuilder.build()
        collision.setExtraTrunkColliders(islandData.trunkColliders)
        islandOuterLandMesh = uploadSimpleMesh(islandData.outerLandMesh)
        islandRiverbankMesh = uploadSimpleMesh(islandData.riverbankMesh)
        islandBeachSandMesh = uploadSimpleMesh(islandData.beachSandMesh)
        islandCoastalRoadMesh = uploadSimpleMesh(islandData.coastalRoadMesh)
        islandCoastalStripeMesh = uploadSimpleMesh(islandData.coastalStripeMesh)
        islandPierDeckMesh = uploadSimpleMesh(islandData.pierDeckMesh)
        islandPierRailMesh = uploadSimpleMesh(islandData.pierRailMesh)
        islandOceanMesh = uploadSimpleMesh(islandData.oceanMesh)
        islandPalmTrunkMesh = uploadSimpleMesh(islandData.palmTrunkMesh)
        islandPalmFrondMesh = uploadSimpleMesh(islandData.palmFrondMesh)
        islandParkTrunkMesh = uploadSimpleMesh(islandData.parkTreeTrunkMesh)
        islandParkLeafMesh = uploadSimpleMesh(islandData.parkTreeLeafMesh)
        islandUmbRedMesh = uploadSimpleMesh(islandData.umbrellaRedMesh)
        islandUmbBlueMesh = uploadSimpleMesh(islandData.umbrellaBlueMesh)
        islandUmbPoleMesh = uploadSimpleMesh(islandData.umbrellaPoleMesh)
        islandLifeguardMesh = uploadSimpleMesh(islandData.lifeguardMesh)
        islandRockMesh = uploadSimpleMesh(islandData.rockMesh)

        setupInstancedBoids()
        setupInstancedBollards()
        setupParticleBuffers()

        lastFrameNs = System.nanoTime()
        emitHudSnapshot()
    }

    private fun bindUniforms() {
        uLightMvp = GLES30.glGetUniformLocation(depthProg, "uLightMvp")

        uMvp = GLES30.glGetUniformLocation(pbrProg, "uMvp")
        uModel = GLES30.glGetUniformLocation(pbrProg, "uModel")
        uLightVp = GLES30.glGetUniformLocation(pbrProg, "uLightVp")
        uReflVp = GLES30.glGetUniformLocation(pbrProg, "uReflVp")
        uCamPos = GLES30.glGetUniformLocation(pbrProg, "uCamPos")
        uSunDir = GLES30.glGetUniformLocation(pbrProg, "uSunDir")
        uSunColor = GLES30.glGetUniformLocation(pbrProg, "uSunColor")
        uSunIntensity = GLES30.glGetUniformLocation(pbrProg, "uSunIntensity")
        uAmbientSky = GLES30.glGetUniformLocation(pbrProg, "uAmbientSky")
        uAmbientGround = GLES30.glGetUniformLocation(pbrProg, "uAmbientGround")
        uFogColor = GLES30.glGetUniformLocation(pbrProg, "uFogColor")
        uFogDensity = GLES30.glGetUniformLocation(pbrProg, "uFogDensity")
        uBaseColor = GLES30.glGetUniformLocation(pbrProg, "uBaseColor")
        uEmissive = GLES30.glGetUniformLocation(pbrProg, "uEmissive")
        uMetallic = GLES30.glGetUniformLocation(pbrProg, "uMetallic")
        uRoughness = GLES30.glGetUniformLocation(pbrProg, "uRoughness")
        uUseTex = GLES30.glGetUniformLocation(pbrProg, "uUseTex")
        uTex = GLES30.glGetUniformLocation(pbrProg, "uTex")
        uHasShadow = GLES30.glGetUniformLocation(pbrProg, "uHasShadow")
        uShadowMap = GLES30.glGetUniformLocation(pbrProg, "uShadowMap")
        uHasPlanarRefl = GLES30.glGetUniformLocation(pbrProg, "uHasPlanarRefl")
        uPlanarReflMap = GLES30.glGetUniformLocation(pbrProg, "uPlanarReflMap")
        uHasSsr = GLES30.glGetUniformLocation(pbrProg, "uHasSsr")
        uSsrColorMap = GLES30.glGetUniformLocation(pbrProg, "uSsrColorMap")
        uWaterMode = GLES30.glGetUniformLocation(pbrProg, "uWaterMode")
        uIsFoliage = GLES30.glGetUniformLocation(pbrProg, "uIsFoliage")
        uIsSand = GLES30.glGetUniformLocation(pbrProg, "uIsSand")
        uIsSunset = GLES30.glGetUniformLocation(pbrProg, "uIsSunset")
        uTime = GLES30.glGetUniformLocation(pbrProg, "uTime")
        uClipY = GLES30.glGetUniformLocation(pbrProg, "uClipY")
        uUseClip = GLES30.glGetUniformLocation(pbrProg, "uUseClip")
        uAlphaCutoff = GLES30.glGetUniformLocation(pbrProg, "uAlphaCutoff")

        instVp = GLES30.glGetUniformLocation(instProg, "uVp")
        instFlapAmp = GLES30.glGetUniformLocation(instProg, "uFlapAmp")
        instTime = GLES30.glGetUniformLocation(instProg, "uTime")
        instCamPos = GLES30.glGetUniformLocation(instProg, "uCamPos")
        instSunDir = GLES30.glGetUniformLocation(instProg, "uSunDir")
        instSunColor = GLES30.glGetUniformLocation(instProg, "uSunColor")
        instAmbientSky = GLES30.glGetUniformLocation(instProg, "uAmbientSky")
        instFogColor = GLES30.glGetUniformLocation(instProg, "uFogColor")
        instFogDensity = GLES30.glGetUniformLocation(instProg, "uFogDensity")
        instEmissiveAdd = GLES30.glGetUniformLocation(instProg, "uEmissiveAdd")

        volMvp = GLES30.glGetUniformLocation(volProg, "uMvp")
        volModel = GLES30.glGetUniformLocation(volProg, "uModel")
        volCamPos = GLES30.glGetUniformLocation(volProg, "uCamPos")
        volRayColor = GLES30.glGetUniformLocation(volProg, "uRayColor")
        volRayAlpha = GLES30.glGetUniformLocation(volProg, "uRayAlpha")

        partVp = GLES30.glGetUniformLocation(partProg, "uVp")
        partCamPos = GLES30.glGetUniformLocation(partProg, "uCamPos")

        skyMvp = GLES30.glGetUniformLocation(skyProg, "uMvp")
        skyZenith = GLES30.glGetUniformLocation(skyProg, "uZenith")
        skyHorizon = GLES30.glGetUniformLocation(skyProg, "uHorizon")
        skySunDir = GLES30.glGetUniformLocation(skyProg, "uSunDir")
        skySunColor = GLES30.glGetUniformLocation(skyProg, "uSunColor")
        skyTime = GLES30.glGetUniformLocation(skyProg, "uTime")
        skyIsSunset = GLES30.glGetUniformLocation(skyProg, "uIsSunset")

        starMvp = GLES30.glGetUniformLocation(starProg, "uMvp")
        starAlpha = GLES30.glGetUniformLocation(starProg, "uAlpha")
    }

    private fun initFramebuffers() {
        // 1. Shadow Map FBO (1024x1024 depth texture)
        val fboArr = IntArray(3)
        GLES30.glGenFramebuffers(3, fboArr, 0)
        shadowFbo = fboArr[0]; planarFbo = fboArr[1]; ssrFbo = fboArr[2]

        val texArr = IntArray(3)
        GLES30.glGenTextures(3, texArr, 0)
        shadowTex = texArr[0]; planarTex = texArr[1]; ssrTex = texArr[2]

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT16, shadowSize, shadowSize, 0, GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_SHORT, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, shadowTex, 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)
        hasShadowFbo = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE

        // 2. Planar Water Reflection FBO (512x288 RGBA + depth RB)
        val rbs = IntArray(2)
        GLES30.glGenRenderbuffers(2, rbs, 0)
        planarDepthRb = rbs[0]; ssrDepthRb = rbs[1]

        fun setupColorFbo(fbo: Int, tex: Int, rb: Int): Boolean {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, reflW, reflH, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, rb)
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, reflW, reflH)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, rb)
            return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        }
        hasPlanarFbo = setupColorFbo(planarFbo, planarTex, planarDepthRb)
        hasSsrFbo = setupColorFbo(ssrFbo, ssrTex, ssrDepthRb)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun setupInstancedBoids() {
        val mesh = DetailedModels.boidBird()
        val gpu = uploadSimpleMesh(mesh)
        boidIndexCount = gpu.indexCount
        boidIndexType = gpu.indexType

        val vao = IntArray(1); GLES30.glGenVertexArrays(1, vao, 0); boidVao = vao[0]
        GLES30.glBindVertexArray(boidVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, gpu.vbo)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, gpu.ibo)

        val rng = Random(303)
        for (i in 0 until boids.count) {
            val shade = 0.80f + rng.nextFloat() * 0.20f
            val warm = rng.nextBoolean()
            boidColBuf[i * 3] = if (warm) 0.96f * shade else 0.25f * shade
            boidColBuf[i * 3 + 1] = if (warm) 0.93f * shade else 0.30f * shade
            boidColBuf[i * 3 + 2] = if (warm) 0.90f * shade else 0.38f * shade
        }

        boidInstPosVbo = createDynamicFloatVbo(boidPosBuf.size * 4)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, boidInstPosVbo)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glVertexAttribDivisor(2, 1)

        boidInstYawVbo = createDynamicFloatVbo(boidYawBuf.size * 4)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, boidInstYawVbo)
        GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glVertexAttribDivisor(3, 1)

        boidInstColVbo = createFloatVbo(boidColBuf)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, boidInstColVbo)
        GLES30.glEnableVertexAttribArray(4); GLES30.glVertexAttribPointer(4, 3, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glVertexAttribDivisor(4, 1)

        GLES30.glBindVertexArray(0)
    }

    private fun setupInstancedBollards() {
        val spots = mutableListOf<FloatArray>()
        // Central Park ring bollards
        for (a in 0 until 12) {
            val ang = (a / 12.0) * 2.0 * PI
            spots.add(floatArrayOf((-30f + cos(ang) * 14f).toFloat(), 0f, (30f + sin(ang) * 14f).toFloat()))
        }
        // River embankment glowing bollards (West & East banks)
        for (z in -90..90 step 18) {
            if (abs(z) % 60 < 10) continue // keep bridge entrances clear
            spots.add(floatArrayOf(40.8f, 0.5f, z.toFloat()))
            spots.add(floatArrayOf(83.2f, 0.5f, z.toFloat()))
        }
        // Civic Hall plaza promenade bollards
        for (x in 88..112 step 6) {
            spots.add(floatArrayOf(x.toFloat(), 0f, -16f))
        }
        bollardCount = spots.size
        val posArr = FloatArray(bollardCount * 4)
        val yawArr = FloatArray(bollardCount * 2)
        val colArr = FloatArray(bollardCount * 3)
        for (i in spots.indices) {
            posArr[i * 4] = spots[i][0]; posArr[i * 4 + 1] = spots[i][1]; posArr[i * 4 + 2] = spots[i][2]; posArr[i * 4 + 3] = 1.0f
            colArr[i * 3] = 0.22f; colArr[i * 3 + 1] = 0.26f; colArr[i * 3 + 2] = 0.32f
        }

        val gpu = uploadSimpleMesh(DetailedModels.streetBollard())
        bollardIndexCount = gpu.indexCount
        bollardIndexType = gpu.indexType
        val vao = IntArray(1); GLES30.glGenVertexArrays(1, vao, 0); bollardVao = vao[0]
        GLES30.glBindVertexArray(bollardVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, gpu.vbo)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, gpu.ibo)

        val pVbo = createFloatVbo(posArr)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, pVbo)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glVertexAttribDivisor(2, 1)

        val yVbo = createFloatVbo(yawArr)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, yVbo)
        GLES30.glEnableVertexAttribArray(3); GLES30.glVertexAttribPointer(3, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glVertexAttribDivisor(3, 1)

        val cVbo = createFloatVbo(colArr)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, cVbo)
        GLES30.glEnableVertexAttribArray(4); GLES30.glVertexAttribPointer(4, 3, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glVertexAttribDivisor(4, 1)
        GLES30.glBindVertexArray(0)
    }

    private fun setupParticleBuffers() {
        partPosVbo = createDynamicFloatVbo(particles.maxParticles * 3 * 4)
        partColVbo = createDynamicFloatVbo(particles.maxParticles * 4 * 4)
        partSizeVbo = createDynamicFloatVbo(particles.maxParticles * 4)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        screenW = width.coerceAtLeast(1)
        screenH = height.coerceAtLeast(1)
        val aspect = screenW.toFloat() / screenH
        Matrix.perspectiveM(projMatrix, 0, 64f, aspect, 0.15f, 1650f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val rawDt = if (lastFrameNs == 0L) 1f / 60f else (now - lastFrameNs) / 1_000_000_000f
        lastFrameNs = now
        val dt = rawDt.coerceIn(0.001f, 0.05f)

        fpsFrames++; fpsAccum += rawDt
        if (fpsAccum >= 0.5f) {
            currentFps = (fpsFrames / fpsAccum).toInt().coerceIn(1, 240)
            fpsFrames = 0; fpsAccum = 0f
        }

        val consumed = input.consume()
        handleQueuedCommands(consumed)

        if (!input.isPaused) {
            simTime += dt
            updateAutoCycle(dt)
            updatePlayerLook(consumed.lookX, consumed.lookY)
            updatePlayerMovement(dt, consumed.jump, consumed.crouchToggle)
            updateTraffic(dt)
            boids.update(dt)
            npcs.update(dt, playerX, playerZ)
            particles.update(dt, playerX, playerY, playerZ, presetIndex)
            updateCollectibles()
            updateDistrictTriggers()
        }

        renderPipeline()

        hudEmitAccum += rawDt
        if (hudEmitAccum >= 0.045f) {
            hudEmitAccum = 0f
            emitHudSnapshot()
        }
    }

    private fun handleQueuedCommands(c: GameInputState.Consumed) {
        if (c.cycleAtm) {
            presetIndex = (presetIndex + 1) % WorldData.PRESETS.size
            autoTimeOfDay = when (presetIndex) { 0 -> 0.28f; 1 -> 0.55f; else -> 0.85f }
            emitHudSnapshot()
        }
        c.setAtm?.let {
            presetIndex = it
            autoTimeOfDay = when (it) { 0 -> 0.28f; 1 -> 0.55f; else -> 0.85f }
            emitHudSnapshot()
        }
        if (c.respawn) {
            playerX = WorldData.SPAWN_X; playerY = WorldData.SPAWN_Y; playerZ = WorldData.SPAWN_Z
            velX = 0f; velY = 0f; velZ = 0f
            yawDeg = WorldData.SPAWN_YAW_DEG; pitchDeg = 3f
            stamina = WorldData.MAX_STAMINA; isCrouching = false; isSprinting = false
            currentDistrictId = "park"; currentDistrictName = "CENTRAL PARK"
            bannerDistrict = "CENTRAL PARK"; bannerTriggerId++
            emitHudSnapshot()
        }
        if (c.resetOrbs) {
            collectedOrbs.fill(false); collectedCount = 0; allCollectedNotified = false
            emitHudSnapshot()
        }
    }

    private fun updateAutoCycle(dt: Float) {
        if (!input.autoCycle) return
        autoTimeOfDay = (autoTimeOfDay + dt / WorldData.FULL_DAY_SECONDS) % 1f
        presetIndex = when { autoTimeOfDay < 0.45f -> 0; autoTimeOfDay < 0.65f -> 1; else -> 2 }
    }

    private fun updatePlayerLook(dx: Float, dy: Float) {
        val sens = input.touchSensitivity
        if (abs(dx) > 0.001f) yawDeg = (yawDeg + dx * sens) % 360f
        if (abs(dy) > 0.001f) pitchDeg = (pitchDeg - dy * sens).coerceIn(-WorldData.MAX_PITCH_DEG, WorldData.MAX_PITCH_DEG)
    }

    private fun updatePlayerMovement(dt: Float, jumpQueued: Boolean, crouchToggle: Boolean) {
        if (crouchToggle) isCrouching = !isCrouching
        var inX = input.moveX; var inY = input.moveY
        if (input.kbLeft.get()) inX -= 1f; if (input.kbRight.get()) inX += 1f
        if (input.kbForward.get()) inY += 1f; if (input.kbBack.get()) inY -= 1f
        val mSq = inX * inX + inY * inY
        if (mSq > 1f) { val inv = 1f / sqrt(mSq); inX *= inv; inY *= inv }
        val isMoving = mSq > 0.02f
        if (isMoving) hasMoved = true

        val wantsSprint = (input.sprintHeld || input.kbSprint.get()) && isMoving && !isCrouching && inY > 0.1f
        if (wantsSprint && stamina > 2f) {
            isSprinting = true
            stamina = (stamina - WorldData.STAMINA_DRAIN_PER_SEC * dt).coerceAtLeast(0f)
        } else {
            isSprinting = false
            stamina = (stamina + WorldData.STAMINA_REGEN_PER_SEC * dt).coerceAtMost(WorldData.MAX_STAMINA)
        }

        val targetSpeed = when { isCrouching -> WorldData.CROUCH_SPEED; isSprinting -> WorldData.SPRINT_SPEED; else -> WorldData.WALK_SPEED }
        val yr = Math.toRadians(yawDeg.toDouble())
        val fwdX = sin(yr).toFloat(); val fwdZ = -cos(yr).toFloat()
        val rightX = cos(yr).toFloat(); val rightZ = sin(yr).toFloat()
        val desX = (rightX * inX + fwdX * inY) * targetSpeed
        val desZ = (rightZ * inX + fwdZ * inY) * targetSpeed
        val k = (WorldData.ACCELERATION * dt).coerceIn(0f, 1f)
        velX += (desX - velX) * k; velZ += (desZ - velZ) * k

        if (isGrounded) { coyoteTimer = WorldData.COYOTE_TIME; if (velY < 0f) velY = -2.2f } else coyoteTimer -= dt
        if (jumpQueued && coyoteTimer > 0f) {
            velY = sqrt(WorldData.JUMP_HEIGHT * -2f * WorldData.GRAVITY)
            coyoteTimer = 0f; isGrounded = false; isCrouching = false
            audioManager.playJump()
            particles.emitFootstepDust(playerX, playerY, playerZ)
        }
        velY += WorldData.GRAVITY * dt
        currentHeight += ((if (isCrouching) WorldData.CROUCHING_HEIGHT else WorldData.STANDING_HEIGHT) - currentHeight) * (10f * dt).coerceIn(0f, 1f)

        val resolved = collision.resolveWalls(playerX + velX * dt, playerY, playerZ + velZ * dt, WorldData.PLAYER_RADIUS, currentHeight)
        playerX = resolved.first; playerZ = resolved.second

        val nextY = playerY + velY * dt
        val gy = collision.queryGroundHeight(playerX, playerZ, playerY, WorldData.STEP_OFFSET)
        val wasAir = !isGrounded
        if (gy.isFinite() && nextY <= gy && velY <= 0.15f) {
            playerY = gy; velY = 0f; isGrounded = true
            if (wasAir) particles.emitFootstepDust(playerX, playerY, playerZ)
        } else if (gy.isFinite() && isGrounded && (playerY - gy) in 0f..0.55f && velY <= 0f) {
            playerY = gy; velY = -1.5f
        } else {
            playerY = nextY; isGrounded = false
        }
        if (playerY < WorldData.FALL_RESPAWN_Y) {
            playerX = WorldData.SPAWN_X; playerY = WorldData.SPAWN_Y; playerZ = WorldData.SPAWN_Z; velY = 0f
        }

        val baseCamY = if (isCrouching) WorldData.CAMERA_CROUCHING_Y else WorldData.CAMERA_STANDING_Y
        var bob = 0f
        if (isGrounded && isMoving) {
            val sm = if (isSprinting) 1.38f else if (isCrouching) 0.65f else 1f
            bobTimer += dt * WorldData.BOB_FREQUENCY * sm
            playerWalkPhase += dt * (if (isSprinting) 11f else 6.8f)
            val s = sin(bobTimer)
            bob = s * WorldData.BOB_AMPLITUDE * sm
            if (lastStepBob >= -0.7f && s < -0.7f) {
                audioManager.playFootstep(isSprinting)
                if (isSprinting) particles.emitFootstepDust(playerX, playerY, playerZ)
            }
            lastStepBob = s
        } else {
            bobTimer = 0f; lastStepBob = 0f; playerWalkPhase *= 0.85f
        }
        currentCamY += ((baseCamY + bob) - currentCamY) * (12f * dt).coerceIn(0f, 1f)
    }

    private fun updateTraffic(dt: Float) {
        for (v in vehicles) {
            v.pos += v.speed * dt
            if (v.pos > WorldData.CAR_WRAP_BOUND) v.pos = -WorldData.CAR_WRAP_BOUND
            if (v.pos < -WorldData.CAR_WRAP_BOUND) v.pos = WorldData.CAR_WRAP_BOUND
            v.wheelAngleDeg = (v.wheelAngleDeg + abs(v.speed) * dt * (if (v.isAuto) 210f else 160f)) % 360f

            val x = if (v.isXAxis) v.pos else v.laneCoord
            val z = if (v.isXAxis) v.laneCoord else v.pos

            // Exhaust smoke puffs for nearby vehicles
            v.exhaustTimer += dt
            if (v.exhaustTimer >= 0.24f) {
                v.exhaustTimer = 0f
                val dxP = x - playerX; val dzP = z - playerZ
                if (dxP * dxP + dzP * dzP < 48f * 48f) {
                    val dirX = if (v.isXAxis) (if (v.speed > 0f) 1f else -1f) else 0f
                    val dirZ = if (!v.isXAxis) (if (v.speed > 0f) 1f else -1f) else 0f
                    particles.emitExhaust(x, 0.12f, z, dirX, dirZ, v.isAuto)
                }
            }

            // Vehicle-oriented bump pushback + wall resolution so player never gets shoved inside buildings
            val dx = playerX - x; val dz = playerZ - z
            val halfLen = if (v.isAuto) 1.65f else 2.45f
            val halfWid = if (v.isAuto) 1.05f else 1.25f
            val ex = if (v.isXAxis) halfLen else halfWid
            val ez = if (v.isXAxis) halfWid else halfLen
            if (abs(dx) < ex + WorldData.PLAYER_RADIUS && abs(dz) < ez + WorldData.PLAYER_RADIUS && playerY < 2.2f) {
                val pushX: Float
                val pushZ: Float
                if (v.isXAxis) {
                    pushX = 0f
                    pushZ = if (dz >= 0f) 1f else -1f
                } else {
                    pushX = if (dx >= 0f) 1f else -1f
                    pushZ = 0f
                }
                val safe = collision.resolveWalls(playerX + pushX * 1.4f, playerY, playerZ + pushZ * 1.4f, WorldData.PLAYER_RADIUS, currentHeight)
                playerX = safe.first; playerZ = safe.second
                velX += pushX * 5.2f; velZ += pushZ * 5.2f
                velY = 1.8f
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
            val dx = playerX - p.x; val dz = playerZ - p.z
            val dy = (playerY + currentHeight * 0.5f) - p.y
            if (dx * dx + dz * dz <= 2.4f * 2.4f && abs(dy) <= 2.6f) {
                collectedOrbs[i] = true; collectedCount++
                audioManager.playPickup()
                particles.emitOrbBurst(p.x, p.y, p.z)
                if (collectedCount >= orbs.size && !allCollectedNotified) {
                    allCollectedNotified = true; audioManager.playVictory()
                }
                emitHudSnapshot()
            }
        }
    }

    private fun updateDistrictTriggers() {
        for (z in WorldData.DISTRICTS) {
            if (z.contains(playerX, playerY + 1.0f, playerZ)) {
                if (currentDistrictId != z.id) {
                    currentDistrictId = z.id; currentDistrictName = z.displayName
                    bannerDistrict = z.displayName; bannerTriggerId++
                    emitHudSnapshot()
                }
                break
            }
        }
    }

    // ═══════════════════ MULTI-PASS RENDER PIPELINE ═══════════════════
    private fun renderPipeline() {
        val preset = WorldData.PRESETS[presetIndex]
        val isSunset = if (presetIndex == 1) 1 else 0

        // Compute camera position (1P or Third-Person over-shoulder showcase!)
        val yr = Math.toRadians(yawDeg.toDouble())
        val pr = Math.toRadians(pitchDeg.toDouble())
        val lookX = (cos(pr) * sin(yr)).toFloat()
        val lookY = sin(pr).toFloat()
        val lookZ = (-cos(pr) * cos(yr)).toFloat()

        val camDist = if (input.isThirdPerson) 4.4f else 0f
        var camX = playerX - lookX * camDist
        var camY = (playerY + currentCamY + (if (input.isThirdPerson) 0.55f else 0f) - lookY * (camDist * 0.55f)).coerceAtLeast(playerY + 0.55f)
        var camZ = playerZ - lookZ * camDist
        if (input.isThirdPerson) {
            val safe = collision.resolveWalls(camX, playerY, camZ, 0.35f, 0.5f)
            camX = safe.first; camZ = safe.second
        }

        // 1. Directional Sun Shadow Map Pass (1024x1024 depth FBO)
        val sunPosX = playerX + preset.sunDir[0] * 78f
        val sunPosY = playerY + preset.sunDir[1] * 78f
        val sunPosZ = playerZ + preset.sunDir[2] * 78f
        Matrix.orthoM(lightProj, 0, -56f, 56f, -56f, 56f, 10f, 190f)
        Matrix.setLookAtM(lightView, 0, sunPosX, sunPosY, sunPosZ, playerX, playerY, playerZ, 0f, 1f, 0f)
        Matrix.multiplyMM(lightVp, 0, lightProj, 0, lightView, 0)
        if (hasShadowFbo) renderShadowPass()

        // 2. Planar Reflection FBO Pass (mirrored camera across unified river & ocean surface Y = -1.20f)
        val waterY = WorldData.WATER_LEVEL
        val mCamY = 2f * waterY - camY
        val mLookY = -lookY
        Matrix.setLookAtM(reflView, 0, camX, mCamY, camZ, camX + lookX, mCamY + mLookY, camZ + lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(reflVp, 0, projMatrix, 0, reflView, 0)
        if (hasPlanarFbo) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, planarFbo)
            GLES30.glViewport(0, 0, reflW, reflH)
            renderColorPass(preset, isSunset, camX, mCamY, camZ, lookX, mLookY, lookZ, reflVp, useShadow = 0, usePlanar = 0, useSsr = 0, useClip = 1, clipY = WorldData.WATER_LEVEL - 0.12f, drawWater = false, drawFx = false)
        }

        // 3. Screen-Space Reflection (SSR) Pre-Pass (captures live opaque world for glass/clearcoat reflections!)
        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, camX + lookX, camY + lookY, camZ + lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        if (hasSsrFbo) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ssrFbo)
            GLES30.glViewport(0, 0, reflW, reflH)
            renderColorPass(preset, isSunset, camX, camY, camZ, lookX, lookY, lookZ, vpMatrix, useShadow = if (hasShadowFbo) 1 else 0, usePlanar = 0, useSsr = 0, useClip = 0, clipY = -99f, drawWater = false, drawFx = false)
        }

        // 4. Final High-Quality Main Screen Pass
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, screenW, screenH)
        renderColorPass(preset, isSunset, camX, camY, camZ, lookX, lookY, lookZ, vpMatrix, useShadow = if (hasShadowFbo) 1 else 0, usePlanar = if (hasPlanarFbo) 1 else 0, useSsr = if (hasSsrFbo) 1 else 0, useClip = 0, clipY = -99f, drawWater = true, drawFx = true)
    }

    private fun renderShadowPass() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glViewport(0, 0, shadowSize, shadowSize)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glUseProgram(depthProg)
        GLES30.glEnableVertexAttribArray(0)

        GLES30.glUniformMatrix4fv(uLightMvp, 1, false, lightVp, 0)
        for (p in gpuPrimitives) {
            if (p.isWater || p.meshName == "TerrainAndGround" || p.meshName == "StreetProps") continue
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, p.vbo)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, p.ibo)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, p.indexCount, p.indexType, 0)
        }
        // Cast shadows for player in 3P and nearby vehicles
        if (input.isThirdPerson) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, playerX, playerY + 0.9f, playerZ)
            Matrix.multiplyMM(tmpMvp, 0, lightVp, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(uLightMvp, 1, false, tmpMvp, 0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, humanTorsoMesh.vbo)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, humanTorsoMesh.ibo)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, humanTorsoMesh.indexCount, humanTorsoMesh.indexType, 0)
        }
        // Cast shadows for ocean piers, lifeguard towers, umbrellas & coastal trees
        GLES30.glUniformMatrix4fv(uLightMvp, 1, false, lightVp, 0)
        for (sm in arrayOf(islandPierDeckMesh, islandLifeguardMesh, islandPalmTrunkMesh, islandPalmFrondMesh, islandParkTrunkMesh, islandParkLeafMesh, islandUmbRedMesh, islandUmbBlueMesh)) {
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, sm.vbo)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sm.ibo)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, sm.indexCount, sm.indexType, 0)
        }
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun renderColorPass(
        preset: AtmospherePreset, isSunset: Int,
        camX: Float, camY: Float, camZ: Float,
        lookX: Float, lookY: Float, lookZ: Float,
        activeVp: FloatArray,
        useShadow: Int, usePlanar: Int, useSsr: Int,
        useClip: Int, clipY: Float,
        drawWater: Boolean, drawFx: Boolean
    ) {
        GLES30.glClearColor(preset.fogColor[0], preset.fogColor[1], preset.fogColor[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // A. Sky Dome with volumetric sun halo & drifting clouds
        Matrix.setLookAtM(skyView, 0, 0f, 0f, 0f, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(skyVp, 0, projMatrix, 0, skyView, 0)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(skyProg)
        GLES30.glUniformMatrix4fv(skyMvp, 1, false, skyVp, 0)
        GLES30.glUniform3fv(skyZenith, 1, preset.skyZenith, 0)
        GLES30.glUniform3fv(skyHorizon, 1, preset.skyHorizon, 0)
        GLES30.glUniform3fv(skySunDir, 1, preset.sunDir, 0)
        GLES30.glUniform3fv(skySunColor, 1, preset.sunDiscColor, 0)
        GLES30.glUniform1f(skyTime, simTime)
        GLES30.glUniform1i(skyIsSunset, isSunset)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, skyVertCount)
        GLES30.glDisableVertexAttribArray(0)

        // B. Night / Twilight Stars
        if (preset.starAlpha > 0.02f) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glUseProgram(starProg)
            GLES30.glUniformMatrix4fv(starMvp, 1, false, skyVp, 0)
            GLES30.glUniform1f(starAlpha, preset.starAlpha * (0.85f + 0.15f * sin(simTime * 1.4f)))
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, starVbo)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, 0)
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, starCount)
            GLES30.glDisableVertexAttribArray(0)
            GLES30.glDisable(GLES30.GL_BLEND)
        }
        GLES30.glDepthMask(true)

        // C. Cook-Torrance PBR Scene Pass
        GLES30.glUseProgram(pbrProg)
        GLES30.glUniform3f(uCamPos, camX, camY, camZ)
        GLES30.glUniform3fv(uSunDir, 1, preset.sunDir, 0)
        GLES30.glUniform3fv(uSunColor, 1, preset.sunColor, 0)
        GLES30.glUniform1f(uSunIntensity, preset.sunIntensity)
        GLES30.glUniform3fv(uAmbientSky, 1, preset.ambientSky, 0)
        GLES30.glUniform3fv(uAmbientGround, 1, preset.ambientGround, 0)
        GLES30.glUniform3fv(uFogColor, 1, preset.fogColor, 0)
        GLES30.glUniform1f(uFogDensity, preset.fogDensity)
        GLES30.glUniform1f(uTime, simTime)
        GLES30.glUniform1i(uIsSunset, isSunset)
        GLES30.glUniform1i(uUseClip, useClip)
        GLES30.glUniform1f(uClipY, clipY)
        GLES30.glUniformMatrix4fv(uLightVp, 1, false, lightVp, 0)
        GLES30.glUniformMatrix4fv(uReflVp, 1, false, reflVp, 0)

        GLES30.glUniform1i(uHasShadow, useShadow)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTex); GLES30.glUniform1i(uShadowMap, 1)
        GLES30.glUniform1i(uHasPlanarRefl, usePlanar)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, planarTex); GLES30.glUniform1i(uPlanarReflMap, 2)
        GLES30.glUniform1i(uHasSsr, useSsr)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ssrTex); GLES30.glUniform1i(uSsrColorMap, 3)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glUniform1i(uTex, 0)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glUniformMatrix4fv(uModel, 1, false, identity, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, activeVp, 0)
        GLES30.glUniform1i(uWaterMode, 0)
        GLES30.glUniform1i(uIsFoliage, 0)
        GLES30.glUniform1i(uIsSand, 0)
        GLES30.glUniform1f(uAlphaCutoff, 0f)

        for (p in gpuPrimitives) {
            if (p.isWater) continue
            val isLeaf = p.meshName == "TreesAndFoliage" && p.mat.name.contains("Leaf", ignoreCase = true)
            GLES30.glUniform1i(uIsFoliage, if (isLeaf) 1 else 0)
            drawGlbPrim(p, preset.emissiveBoost)
        }
        GLES30.glUniform1i(uIsFoliage, 0)
        GLES30.glUniform1f(uAlphaCutoff, 0f)

        // Expanded Coastal Island, Golden Sandy Beaches, Coastal Ring Road, Ocean Piers & Props
        drawIslandWorld(activeVp)

        // Detailed Sports Cars & Auto-Rickshaws
        drawDetailedTraffic(activeVp, preset.emissiveBoost)

        // Articulated NPC Pedestrians
        drawNpcCharacters(activeVp)

        // Visible Articulated Player Character in 3P mode (fixed 180f - yawDeg rotation!)
        if (input.isThirdPerson && drawFx) {
            drawHumanCharacter(
                activeVp, playerX, playerY, playerZ,
                180f - yawDeg, playerWalkPhase, isCrouching,
                shirt = floatArrayOf(0.96f, 0.96f, 0.98f), // Velocity white/orange racing jacket
                pants = floatArrayOf(0.11f, 0.14f, 0.20f),
                skin = floatArrayOf(0.86f, 0.67f, 0.52f),
                cap = floatArrayOf(0.95f, 0.32f, 0.12f),
                withBackpack = true
            )
        }

        // Glowing City & Pier Orbs
        drawCollectibleOrbs(activeVp, preset.emissiveBoost)

        // Water Pass: River/Fountain (uWaterMode=1) + Endless Surrounding Ocean (uWaterMode=2)
        if (drawWater) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            GLES30.glUniformMatrix4fv(uModel, 1, false, identity, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, activeVp, 0)
            GLES30.glUniform1i(uIsFoliage, 0)
            GLES30.glUniform1i(uIsSand, 0)

            // 1. River & Central Park Fountain water
            GLES30.glUniform1i(uWaterMode, 1)
            for (p in gpuPrimitives) { if (p.isWater) drawGlbPrim(p, preset.emissiveBoost) }
            GLES30.glUniform1f(uAlphaCutoff, 0f)

            // 2. Endless Surrounding Ocean with waves, turquoise depth tint, white surf foam & sunset sun-path
            GLES30.glDisableVertexAttribArray(2)
            GLES30.glUniform1i(uUseTex, 0)
            GLES30.glUniform1i(uWaterMode, 2)
            drawSimpleMesh(islandOceanMesh, 0.08f, 0.52f, 0.68f, 0.94f, 0f, 0f, 0f, 0.25f, 0.08f)
            GLES30.glEnableVertexAttribArray(2)

            GLES30.glUniform1i(uWaterMode, 0)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)

        // D. Hardware Instancing (48 Flapping Boids Birds + 36 Roadside Bollards!)
        if (drawFx) {
            drawInstancedBoids(activeVp, preset, camX, camY, camZ)
            drawInstancedBollards(activeVp, preset, camX, camY, camZ)
            drawVolumetricLighting(activeVp, preset, camX, camY, camZ)
            drawParticles(activeVp, camX, camY, camZ)
        }
    }

    private fun drawGlbPrim(p: GpuPrim, emissiveBoost: Float) {
        val m = p.mat
        GLES30.glUniform4fv(uBaseColor, 1, m.baseColor, 0)
        GLES30.glUniform3f(uEmissive, m.emissive[0] * emissiveBoost, m.emissive[1] * emissiveBoost, m.emissive[2] * emissiveBoost)
        GLES30.glUniform1f(uMetallic, m.metallic)
        GLES30.glUniform1f(uRoughness, m.roughness)
        GLES30.glUniform1f(uAlphaCutoff, if (m.alphaMode == GlbAlphaMode.MASK) m.alphaCutoff else 0f)
        if (p.glTextureId != 0) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, p.glTextureId)
            GLES30.glUniform1i(uUseTex, 1)
        } else {
            GLES30.glUniform1i(uUseTex, 0)
        }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, p.vbo)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 32, 12)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 32, 24)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, p.ibo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, p.indexCount, p.indexType, 0)
    }

    private fun drawIslandWorld(activeVp: FloatArray) {
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glUniform1i(uUseTex, 0)
        GLES30.glUniform1i(uWaterMode, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, identity, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, activeVp, 0)

        // Greenbelt park expansion & river concrete embankment walls
        drawSimpleMesh(islandOuterLandMesh, 0.24f, 0.44f, 0.24f, 1f, 0f, 0f, 0f, 0.0f, 0.88f)
        drawSimpleMesh(islandRiverbankMesh, 0.52f, 0.54f, 0.56f, 1f, 0f, 0f, 0f, 0.05f, 0.82f)

        // Golden sandy sloping beaches with wet-sand shoreline darkening & glossy sheen
        GLES30.glUniform1i(uIsSand, 1)
        drawSimpleMesh(islandBeachSandMesh, 0.84f, 0.72f, 0.49f, 1f, 0f, 0f, 0f, 0.0f, 0.88f)
        GLES30.glUniform1i(uIsSand, 0)

        // Coastal ring road, river bridges & lane markings
        drawSimpleMesh(islandCoastalRoadMesh, 0.20f, 0.22f, 0.25f, 1f, 0f, 0f, 0f, 0.04f, 0.80f)
        drawSimpleMesh(islandCoastalStripeMesh, 0.90f, 0.84f, 0.56f, 1f, 0f, 0f, 0f, 0.05f, 0.65f)

        // 4 Wooden Ocean Piers (decks, rails & pilings)
        drawSimpleMesh(islandPierDeckMesh, 0.52f, 0.36f, 0.22f, 1f, 0f, 0f, 0f, 0.02f, 0.84f)
        drawSimpleMesh(islandPierRailMesh, 0.36f, 0.25f, 0.16f, 1f, 0f, 0f, 0f, 0.02f, 0.88f)

        // Palms & coastal broad-leaf trees (swaying sunlit foliage!)
        drawSimpleMesh(islandPalmTrunkMesh, 0.44f, 0.32f, 0.22f, 1f, 0f, 0f, 0f, 0.0f, 0.90f)
        drawSimpleMesh(islandParkTrunkMesh, 0.36f, 0.24f, 0.16f, 1f, 0f, 0f, 0f, 0.0f, 0.90f)
        GLES30.glUniform1i(uIsFoliage, 1)
        drawSimpleMesh(islandPalmFrondMesh, 0.22f, 0.52f, 0.22f, 1f, 0f, 0f, 0f, 0.0f, 0.72f)
        drawSimpleMesh(islandParkLeafMesh, 0.19f, 0.46f, 0.22f, 1f, 0f, 0f, 0f, 0.0f, 0.76f)
        GLES30.glUniform1i(uIsFoliage, 0)

        // Beach umbrellas, lifeguard watchtowers & coastal rocks
        drawSimpleMesh(islandUmbPoleMesh, 0.78f, 0.80f, 0.84f, 1f, 0f, 0f, 0f, 0.65f, 0.35f)
        drawSimpleMesh(islandUmbRedMesh, 0.92f, 0.28f, 0.22f, 1f, 0f, 0f, 0f, 0.0f, 0.74f)
        drawSimpleMesh(islandUmbBlueMesh, 0.14f, 0.58f, 0.86f, 1f, 0f, 0f, 0f, 0.0f, 0.74f)
        drawSimpleMesh(islandLifeguardMesh, 0.92f, 0.88f, 0.80f, 1f, 0f, 0f, 0f, 0.04f, 0.78f)
        drawSimpleMesh(islandRockMesh, 0.46f, 0.45f, 0.43f, 1f, 0f, 0f, 0f, 0.02f, 0.90f)

        GLES30.glEnableVertexAttribArray(2)
    }

    private fun drawDetailedTraffic(activeVp: FloatArray, emissiveBoost: Float) {
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glUniform1i(uUseTex, 0)
        GLES30.glUniform1i(uWaterMode, 0)
        val hGlow = 0.85f + emissiveBoost * 1.15f
        val tGlow = 0.70f + emissiveBoost * 0.95f

        val carWheelPos = arrayOf(
            floatArrayOf(-0.98f, 0.36f, 1.32f), floatArrayOf(0.98f, 0.36f, 1.32f),
            floatArrayOf(-0.98f, 0.36f, -1.28f), floatArrayOf(0.98f, 0.36f, -1.28f)
        )
        val autoWheelPos = arrayOf(
            floatArrayOf(0f, 0.26f, 1.10f),
            floatArrayOf(-0.62f, 0.26f, -0.88f), floatArrayOf(0.62f, 0.26f, -0.88f)
        )

        for (v in vehicles) {
            val x = if (v.isXAxis) v.pos else v.laneCoord
            val z = if (v.isXAxis) v.laneCoord else v.pos
            val rotY = if (v.isXAxis) (if (v.speed > 0f) 90f else -90f) else (if (v.speed > 0f) 0f else 180f)
            val lift = if (x in 38f..86f) 1.48f * sin(((x - 38f) / 48f) * PI).toFloat().coerceAtLeast(0f) else 0f

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, x, 0.08f + lift, z)
            Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, activeVp, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)

            if (!v.isAuto) {
                // Sculpted Sports Car!
                drawSimpleMesh(carBodyMesh, v.color[0], v.color[1], v.color[2], 1f, 0f, 0f, 0f, 0.62f, 0.20f)
                drawSimpleMesh(carStripeMesh, v.stripeColor[0], v.stripeColor[1], v.stripeColor[2], 1f, 0f, 0f, 0f, 0.45f, 0.24f)
                drawSimpleMesh(carTrimMesh, 0.11f, 0.12f, 0.14f, 1f, 0f, 0f, 0f, 0.55f, 0.40f)
                drawSimpleMesh(carGlassMesh, 0.08f, 0.13f, 0.22f, 1f, 0f, 0f, 0f, 0.85f, 0.12f)
                drawSimpleMesh(carHeadMesh, 1f, 0.96f, 0.82f, 1f, 1f * hGlow, 0.94f * hGlow, 0.72f * hGlow, 0f, 0.18f)
                drawSimpleMesh(carTailMesh, 1f, 0.16f, 0.14f, 1f, 1f * tGlow, 0.14f * tGlow, 0.12f * tGlow, 0f, 0.18f)

                for (wp in carWheelPos) {
                    Matrix.translateM(tmpMatrix, 0, modelMatrix, 0, wp[0], wp[1], wp[2])
                    Matrix.rotateM(tmpMatrix, 0, v.wheelAngleDeg, 1f, 0f, 0f)
                    Matrix.multiplyMM(tmpMvp, 0, activeVp, 0, tmpMatrix, 0)
                    GLES30.glUniformMatrix4fv(uModel, 1, false, tmpMatrix, 0)
                    GLES30.glUniformMatrix4fv(uMvp, 1, false, tmpMvp, 0)
                    drawSimpleMesh(carTireMesh, 0.09f, 0.10f, 0.11f, 1f, 0f, 0f, 0f, 0.05f, 0.86f)
                    drawSimpleMesh(carRimMesh, 0.78f, 0.80f, 0.84f, 1f, 0f, 0f, 0f, 0.90f, 0.22f)
                }
            } else {
                // Iconic 3-Wheel Green & Yellow Auto-Rickshaw ("Auto")!
                drawSimpleMesh(autoBodyMesh, 0.06f, 0.56f, 0.28f, 1f, 0f, 0f, 0f, 0.28f, 0.42f)
                drawSimpleMesh(autoCanopyMesh, 0.98f, 0.78f, 0.10f, 1f, 0f, 0f, 0f, 0.12f, 0.58f)
                drawSimpleMesh(autoFrameMesh, 0.76f, 0.79f, 0.82f, 1f, 0f, 0f, 0f, 0.85f, 0.26f)
                drawSimpleMesh(autoGlassMesh, 0.16f, 0.26f, 0.36f, 1f, 0f, 0f, 0f, 0.80f, 0.14f)
                drawSimpleMesh(autoIntMesh, 0.18f, 0.18f, 0.22f, 1f, 0.05f * emissiveBoost, 0.04f * emissiveBoost, 0.01f, 0.05f, 0.85f)
                drawSimpleMesh(autoHeadMesh, 1f, 0.95f, 0.76f, 1f, 1f * hGlow, 0.88f * hGlow, 0.56f * hGlow, 0f, 0.2f)
                drawSimpleMesh(autoTailMesh, 1f, 0.18f, 0.14f, 1f, 1f * tGlow, 0.16f * tGlow, 0.12f * tGlow, 0f, 0.2f)

                for (wp in autoWheelPos) {
                    Matrix.translateM(tmpMatrix, 0, modelMatrix, 0, wp[0], wp[1], wp[2])
                    Matrix.rotateM(tmpMatrix, 0, v.wheelAngleDeg, 1f, 0f, 0f)
                    Matrix.multiplyMM(tmpMvp, 0, activeVp, 0, tmpMatrix, 0)
                    GLES30.glUniformMatrix4fv(uModel, 1, false, tmpMatrix, 0)
                    GLES30.glUniformMatrix4fv(uMvp, 1, false, tmpMvp, 0)
                    drawSimpleMesh(autoTireMesh, 0.09f, 0.10f, 0.11f, 1f, 0f, 0f, 0f, 0.05f, 0.88f)
                    drawSimpleMesh(autoRimMesh, 0.82f, 0.78f, 0.62f, 1f, 0f, 0f, 0f, 0.82f, 0.28f)
                }
            }
        }
        GLES30.glEnableVertexAttribArray(2)
    }

    private fun drawNpcCharacters(activeVp: FloatArray) {
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glUniform1i(uUseTex, 0)
        GLES30.glUniform1i(uWaterMode, 0)
        for (a in npcs.agents) {
            val pierY = WorldData.pierHeightAt(a.x, a.z)
            val npcY = pierY ?: if (WorldData.beachDistance(a.x, a.z) > 0f) {
                WorldData.outerTerrainHeight(a.x, a.z) + 0.02f
            } else {
                0.02f
            }
            drawHumanCharacter(activeVp, a.x, npcY, a.z, a.yawDeg, a.walkPhase, false, a.shirtColor, a.pantsColor, a.skinColor, a.capColor, false)
        }
        GLES30.glEnableVertexAttribArray(2)
    }

    private fun drawHumanCharacter(
        activeVp: FloatArray,
        x: Float, y: Float, z: Float,
        yawDeg: Float, walkPhase: Float, crouching: Boolean,
        shirt: FloatArray, pants: FloatArray, skin: FloatArray, cap: FloatArray,
        withBackpack: Boolean
    ) {
        val crouchDrop = if (crouching) -0.34f else 0f
        val swing = sin(walkPhase) * (if (abs(walkPhase) > 0.05f) 28f else 0f)
        val bob = abs(sin(walkPhase)) * 0.045f

        Matrix.setIdentityM(charRootMatrix, 0)
        Matrix.translateM(charRootMatrix, 0, x, y + bob + crouchDrop, z)
        Matrix.rotateM(charRootMatrix, 0, yawDeg, 0f, 1f, 0f)

        fun part(tx: Float, ty: Float, tz: Float, rotX: Float, mesh: GpuSimpleMesh, c: FloatArray, metal: Float, rough: Float) {
            Matrix.translateM(tmpMatrix, 0, charRootMatrix, 0, tx, ty, tz)
            if (rotX != 0f) Matrix.rotateM(tmpMatrix, 0, rotX, 1f, 0f, 0f)
            Matrix.multiplyMM(tmpMvp, 0, activeVp, 0, tmpMatrix, 0)
            GLES30.glUniformMatrix4fv(uModel, 1, false, tmpMatrix, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, tmpMvp, 0)
            drawSimpleMesh(mesh, c[0], c[1], c[2], 1f, 0f, 0f, 0f, metal, rough)
        }

        // Torso & Backpack
        part(0f, 1.07f, 0f, if (crouching) 18f else 0f, humanTorsoMesh, shirt, 0.08f, 0.65f)
        if (withBackpack) part(0f, 1.09f, 0f, if (crouching) 18f else 0f, humanPackMesh, floatArrayOf(0.18f, 0.22f, 0.28f), 0.15f, 0.72f)
        // Head & Cap
        part(0f, 1.54f, 0f, 0f, humanHeadMesh, skin, 0.02f, 0.75f)
        part(0f, 1.58f, 0f, 0f, humanCapMesh, cap, 0.15f, 0.50f)
        // Swinging Arms
        part(-0.27f, 1.29f, 0f, -swing, humanArmMesh, shirt, 0.06f, 0.68f)
        part(0.27f, 1.29f, 0f, swing, humanArmMesh, shirt, 0.06f, 0.68f)
        // Striding Legs & Shoes
        part(-0.11f, 0.77f, 0f, swing, humanLegMesh, pants, 0.04f, 0.78f)
        part(-0.11f, 0.77f, 0f, swing, humanShoeMesh, floatArrayOf(0.92f, 0.36f, 0.16f), 0.1f, 0.55f)
        part(0.11f, 0.77f, 0f, -swing, humanLegMesh, pants, 0.04f, 0.78f)
        part(0.11f, 0.77f, 0f, -swing, humanShoeMesh, floatArrayOf(0.92f, 0.36f, 0.16f), 0.1f, 0.55f)
    }

    private fun drawCollectibleOrbs(activeVp: FloatArray, emissiveBoost: Float) {
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glUniform1i(uUseTex, 0)
        GLES30.glUniform1i(uWaterMode, 0)
        val pulse = 0.85f + 0.30f * sin(simTime * 4.4f) + emissiveBoost * 0.18f

        for (i in WorldData.COLLECTIBLE_ORBS.indices) {
            if (collectedOrbs[i]) continue
            val p = WorldData.COLLECTIBLE_ORBS[i]
            val bobY = p.y + sin(simTime * 2.4f + i * 0.9f) * 0.28f

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, bobY, p.z)
            Matrix.rotateM(modelMatrix, 0, simTime * 90f, 0f, 1f, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, activeVp, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
            drawSimpleMesh(orbSphereMesh, 1.0f, 0.86f, 0.20f, 1f, 1.0f * pulse, 0.72f * pulse, 0.14f * pulse, 0.6f, 0.16f)

            Matrix.rotateM(modelMatrix, 0, 28f, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, simTime * 135f, 0f, 1f, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, activeVp, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(uModel, 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
            drawSimpleMesh(orbHaloMesh, 0.22f, 0.78f, 1.0f, 1f, 0.25f * pulse, 0.82f * pulse, 1.0f * pulse, 0.75f, 0.2f)
        }
        GLES30.glEnableVertexAttribArray(2)
    }

    private fun drawInstancedBoids(activeVp: FloatArray, preset: AtmospherePreset, camX: Float, camY: Float, camZ: Float) {
        for (i in 0 until boids.count) {
            boidPosBuf[i * 4] = boids.px[i]
            boidPosBuf[i * 4 + 1] = boids.py[i]
            boidPosBuf[i * 4 + 2] = boids.pz[i]
            boidPosBuf[i * 4 + 3] = boids.scale[i]
            boidYawBuf[i * 2] = Math.toRadians(boids.yawDeg(i).toDouble()).toFloat()
            boidYawBuf[i * 2 + 1] = boids.phase[i]
        }
        boidPosFb.position(0); boidPosFb.put(boidPosBuf).position(0)
        boidYawFb.position(0); boidYawFb.put(boidYawBuf).position(0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, boidInstPosVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, boidPosBuf.size * 4, boidPosFb)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, boidInstYawVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, boidYawBuf.size * 4, boidYawFb)

        GLES30.glUseProgram(instProg)
        GLES30.glUniformMatrix4fv(instVp, 1, false, activeVp, 0)
        GLES30.glUniform1f(instFlapAmp, 0.42f)
        GLES30.glUniform1f(instTime, simTime)
        GLES30.glUniform3f(instCamPos, camX, camY, camZ)
        GLES30.glUniform3fv(instSunDir, 1, preset.sunDir, 0)
        GLES30.glUniform3fv(instSunColor, 1, preset.sunColor, 0)
        GLES30.glUniform3fv(instAmbientSky, 1, preset.ambientSky, 0)
        GLES30.glUniform3fv(instFogColor, 1, preset.fogColor, 0)
        GLES30.glUniform1f(instFogDensity, preset.fogDensity)
        GLES30.glUniform3f(instEmissiveAdd, 0f, 0f, 0f)

        GLES30.glBindVertexArray(boidVao)
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, boidIndexCount, boidIndexType, 0, boids.count)
        GLES30.glBindVertexArray(0)
    }

    private fun drawInstancedBollards(activeVp: FloatArray, preset: AtmospherePreset, camX: Float, camY: Float, camZ: Float) {
        GLES30.glUseProgram(instProg)
        GLES30.glUniformMatrix4fv(instVp, 1, false, activeVp, 0)
        GLES30.glUniform1f(instFlapAmp, 0f)
        GLES30.glUniform1f(instTime, simTime)
        GLES30.glUniform3f(instCamPos, camX, camY, camZ)
        GLES30.glUniform3fv(instSunDir, 1, preset.sunDir, 0)
        GLES30.glUniform3fv(instSunColor, 1, preset.sunColor, 0)
        GLES30.glUniform3fv(instAmbientSky, 1, preset.ambientSky, 0)
        GLES30.glUniform3fv(instFogColor, 1, preset.fogColor, 0)
        GLES30.glUniform1f(instFogDensity, preset.fogDensity)
        val em = if (presetIndex == 0) 0.02f else preset.emissiveBoost * 0.22f
        GLES30.glUniform3f(instEmissiveAdd, 1.0f * em, 0.72f * em, 0.28f * em)

        GLES30.glBindVertexArray(bollardVao)
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, bollardIndexCount, bollardIndexType, 0, bollardCount)
        GLES30.glBindVertexArray(0)
    }

    private fun drawVolumetricLighting(activeVp: FloatArray, preset: AtmospherePreset, camX: Float, camY: Float, camZ: Float) {
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE) // Additive volumetric scattering!
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(volProg)
        GLES30.glUniform3f(volCamPos, camX, camY, camZ)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(1)

        // 1. Streetlamp volumetric glow cones (strong during Sunset & Night!)
        val lampAlpha = when (presetIndex) { 1 -> 0.26f; 2 -> 0.34f; else -> 0.04f }
        if (lampAlpha > 0.03f) {
            GLES30.glUniform3f(volRayColor, 1.0f, 0.76f, 0.38f)
            GLES30.glUniform1f(volRayAlpha, lampAlpha)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, lampConeMesh.vbo)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, lampConeMesh.ibo)
            for (lp in lampSpots) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, lp[0], lp[1], lp[2])
                Matrix.multiplyMM(mvpMatrix, 0, activeVp, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(volModel, 1, false, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(volMvp, 1, false, mvpMatrix, 0)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, lampConeMesh.indexCount, lampConeMesh.indexType, 0)
            }
        }

        // 2. Massive diagonal golden SUNSET Volumetric God-Ray shafts streaming through the skyline!
        val shaftAlpha = when (presetIndex) { 1 -> 0.14f; 0 -> 0.045f; else -> 0.02f }
        GLES30.glUniform3f(volRayColor, preset.sunColor[0], preset.sunColor[1], preset.sunColor[2])
        GLES30.glUniform1f(volRayAlpha, shaftAlpha)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, sunShaftMesh.vbo)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sunShaftMesh.ibo)
        val shaftAnchors = arrayOf(
            floatArrayOf(-50f, 68f, -20f), floatArrayOf(-12f, 72f, -35f),
            floatArrayOf(28f, 64f, -10f), floatArrayOf(65f, 62f, 5f)
        )
        for (sa in shaftAnchors) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, sa[0], sa[1], sa[2])
            Matrix.rotateM(modelMatrix, 0, 28f, 0f, 0f, 1f)
            Matrix.rotateM(modelMatrix, 0, 22f, 1f, 0f, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, activeVp, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(volModel, 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(volMvp, 1, false, mvpMatrix, 0)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, sunShaftMesh.indexCount, sunShaftMesh.indexType, 0)
        }

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun drawParticles(activeVp: FloatArray, camX: Float, camY: Float, camZ: Float) {
        partPosFb.position(0); partPosFb.put(particles.pos).position(0)
        partColFb.position(0); partColFb.put(particles.col).position(0)
        partSizeFb.position(0); partSizeFb.put(particles.size).position(0)

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(partProg)
        GLES30.glUniformMatrix4fv(partVp, 1, false, activeVp, 0)
        GLES30.glUniform3f(partCamPos, camX, camY, camZ)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, partPosVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, particles.pos.size * 4, partPosFb)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, 0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, partColVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, particles.col.size * 4, partColFb)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, 0, 0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, partSizeVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, particles.size.size * 4, partSizeFb)
        GLES30.glEnableVertexAttribArray(2); GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, 0, 0)

        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, particles.maxParticles)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun drawSimpleMesh(
        mesh: GpuSimpleMesh,
        r: Float, g: Float, b: Float, a: Float,
        er: Float, eg: Float, eb: Float,
        metallic: Float, roughness: Float
    ) {
        GLES30.glUniform4f(uBaseColor, r, g, b, a)
        GLES30.glUniform3f(uEmissive, er, eg, eb)
        GLES30.glUniform1f(uMetallic, metallic)
        GLES30.glUniform1f(uRoughness, roughness)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.vbo)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.ibo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indexCount, mesh.indexType, 0)
    }

    private fun emitHudSnapshot() {
        var mask = 0; var nearestDist = 999f
        for (i in WorldData.COLLECTIBLE_ORBS.indices) {
            if (collectedOrbs[i]) mask = mask or (1 shl i)
            else {
                val p = WorldData.COLLECTIBLE_ORBS[i]
                val d = sqrt((p.x - playerX) * (p.x - playerX) + (p.z - playerZ) * (p.z - playerZ))
                if (d < nearestDist) nearestDist = d
            }
        }
        val blips = vehicles.map { v -> CarBlip(if (v.isXAxis) v.pos else v.laneCoord, if (v.isXAxis) v.laneCoord else v.pos, v.isXAxis, v.isAuto) }
        onHudUpdate(
            HudSnapshot(
                fps = currentFps, collectedCount = collectedCount, totalCollectibles = WorldData.COLLECTIBLE_ORBS.size,
                staminaRatio = (stamina / WorldData.MAX_STAMINA).coerceIn(0f, 1f),
                isCrouching = isCrouching, isSprinting = isSprinting, isThirdPerson = input.isThirdPerson,
                playerX = playerX, playerZ = playerZ, playerYawDeg = yawDeg,
                atmosphereIndex = presetIndex, autoCycle = input.autoCycle,
                currentDistrict = currentDistrictName, bannerDistrict = bannerDistrict, bannerTriggerId = bannerTriggerId,
                collectedMask = mask, carBlips = blips, nearestOrbDist = nearestDist,
                allCollected = collectedCount >= WorldData.COLLECTIBLE_ORBS.size, hasMoved = hasMoved
            )
        )
    }

    private fun uploadSimpleMesh(mesh: SimpleMesh): GpuSimpleMesh {
        val count = mesh.positions.size / 3
        val data = FloatArray(count * 6)
        for (i in 0 until count) {
            data[i * 6] = mesh.positions[i * 3]; data[i * 6 + 1] = mesh.positions[i * 3 + 1]; data[i * 6 + 2] = mesh.positions[i * 3 + 2]
            data[i * 6 + 3] = mesh.normals[i * 3]; data[i * 6 + 4] = mesh.normals[i * 3 + 1]; data[i * 6 + 5] = mesh.normals[i * 3 + 2]
        }
        val (ibo, indexType) = createIndexBuffer(mesh.indices)
        return GpuSimpleMesh(createFloatVbo(data), ibo, mesh.indices.size, indexType)
    }

    private fun allocFloatBuf(size: Int): FloatBuffer = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private fun createFloatVbo(data: FloatArray): Int {
        val ids = IntArray(1); GLES30.glGenBuffers(1, ids, 0)
        val fb = allocFloatBuf(data.size); fb.put(data).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, fb, GLES30.GL_STATIC_DRAW)
        return ids[0]
    }

    private fun createDynamicFloatVbo(bytes: Int): Int {
        val ids = IntArray(1); GLES30.glGenBuffers(1, ids, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, bytes, null, GLES30.GL_DYNAMIC_DRAW)
        return ids[0]
    }

    private fun createIndexBuffer(indices: IntArray): Pair<Int, Int> {
        var maxIdx = 0
        for (idx in indices) if (idx > maxIdx) maxIdx = idx
        return if (maxIdx > 65535) {
            Pair(createIntIbo(indices), GLES30.GL_UNSIGNED_INT)
        } else {
            Pair(createShortIbo(ShortArray(indices.size) { indices[it].toShort() }), GLES30.GL_UNSIGNED_SHORT)
        }
    }

    private fun createShortIbo(data: ShortArray): Int {
        val ids = IntArray(1); GLES30.glGenBuffers(1, ids, 0)
        val sb: ShortBuffer = ByteBuffer.allocateDirect(data.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        sb.put(data).position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ids[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, data.size * 2, sb, GLES30.GL_STATIC_DRAW)
        return ids[0]
    }

    private fun createIntIbo(data: IntArray): Int {
        val ids = IntArray(1); GLES30.glGenBuffers(1, ids, 0)
        val ib: IntBuffer = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
        ib.put(data).position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ids[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, data.size * 4, ib, GLES30.GL_STATIC_DRAW)
        return ids[0]
    }

    private fun uploadTexture(bmp: Bitmap): Int {
        if (bmp.isRecycled) return 0
        val ids = IntArray(1); GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        return ids[0]
    }

    private fun createProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs); GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        GLES30.glDetachShader(prog, vs); GLES30.glDetachShader(prog, fs)
        GLES30.glDeleteShader(vs); GLES30.glDeleteShader(fs)
        val ok = IntArray(1); GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(prog)
            GLES30.glDeleteProgram(prog)
            throw IllegalArgumentException("Shader link failed: $log")
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
        val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
        require(ok[0] != 0) { "Shader compile failed: ${GLES30.glGetShaderInfoLog(s)}" }
        return s
    }
}
