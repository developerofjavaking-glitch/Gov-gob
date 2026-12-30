package com.example.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float, val y: Float, val z: Float)

data class DistrictZone(
    val id: String,
    val displayName: String,
    val centerX: Float,
    val centerY: Float,
    val centerZ: Float,
    val halfX: Float,
    val halfY: Float,
    val halfZ: Float
) {
    fun contains(px: Float, py: Float, pz: Float): Boolean {
        return abs(px - centerX) <= halfX &&
            abs(py - centerY) <= halfY &&
            abs(pz - centerZ) <= halfZ
    }
}

data class AtmospherePreset(
    val index: Int,
    val name: String,
    val skyZenith: FloatArray,
    val skyHorizon: FloatArray,
    val fogColor: FloatArray,
    val sunColor: FloatArray,
    val sunDiscColor: FloatArray,
    val ambientSky: FloatArray,
    val ambientGround: FloatArray,
    val sunIntensity: Float,
    val emissiveBoost: Float,
    val starAlpha: Float,
    val fogDensity: Float,
    val sunDir: FloatArray // normalized direction FROM origin TO sun/moon
)

enum class AtmosphereMode(val index: Int) {
    DAY(0), SUNSET(1), NIGHT(2);

    companion object {
        fun fromIndex(i: Int): AtmosphereMode = entries.getOrElse(i.mod(entries.size)) { DAY }
    }
}

object WorldData {
    // Player physics constants
    const val WALK_SPEED = 6.8f
    const val SPRINT_SPEED = 12.2f
    const val CROUCH_SPEED = 3.5f
    const val ACCELERATION = 15f
    const val JUMP_HEIGHT = 1.65f
    const val GRAVITY = -22f
    const val COYOTE_TIME = 0.14f

    const val STANDING_HEIGHT = 1.8f
    const val CROUCHING_HEIGHT = 1.05f
    const val CAMERA_STANDING_Y = 1.62f
    const val CAMERA_CROUCHING_Y = 0.92f
    const val PLAYER_RADIUS = 0.42f
    const val STEP_OFFSET = 0.56f

    const val BOB_FREQUENCY = 9.5f
    const val BOB_AMPLITUDE = 0.052f

    const val MAX_STAMINA = 100f
    const val STAMINA_DRAIN_PER_SEC = 22f
    const val STAMINA_REGEN_PER_SEC = 18f

    const val DEFAULT_TOUCH_SENSITIVITY = 0.16f
    const val MIN_TOUCH_SENSITIVITY = 0.06f
    const val MAX_TOUCH_SENSITIVITY = 0.45f
    const val MAX_PITCH_DEG = 82f

    // Spawn at Central Park edge facing North (-Z) toward fountain & Downtown skyscrapers
    const val SPAWN_X = -30f
    const val SPAWN_Y = 0.25f
    const val SPAWN_Z = 45f
    const val SPAWN_YAW_DEG = 0f
    const val FALL_RESPAWN_Y = -4.2f

    // ── Expanded Island, Beach & Surrounding Ocean Layout ─────────────────
    // Core GLB city covers X, Z in [-160, +160]
    const val CITY_CORE_HALF = 160f
    // Extended greenbelt / coastal promenade goes out to rounded half-extent 232m
    const val ISLAND_GREEN_HALF = 232f
    const val ISLAND_CORNER_RADIUS = 56f
    // Golden sandy beach slopes down from 232m -> waterline at 286m -> shallow seabed 326m
    const val BEACH_WIDTH = 54f
    const val SHORELINE_DIST = ISLAND_GREEN_HALF + BEACH_WIDTH // ~286m
    const val WATER_LEVEL = -1.20f
    const val SHALLOW_WATER_LIMIT = 296f // Player can wade knee-deep into surf!
    const val WORLD_HALF_EXTENT = 320f
    const val OCEAN_EXTENT = 1400f
    const val COASTAL_RING_COORD = 205f

    // River channel bounds running North-South straight into the surrounding ocean
    const val RIVER_MIN_X = 42f
    const val RIVER_MAX_X = 82f

    /**
     * Rounded-square Signed Distance Field measured from the edge of the flat island greenbelt (0 = inner edge of beach).
     * Negative = flat inland city/park/promenade.
     * 0 .. BEACH_WIDTH = sloping golden sandy beach down to waterline (Y = WATER_LEVEL).
     * > BEACH_WIDTH = ocean seabed sloping into deep sea.
     */
    fun beachDistance(x: Float, z: Float): Float {
        val inner = ISLAND_GREEN_HALF - ISLAND_CORNER_RADIUS
        val dx = max(abs(x) - inner, 0f)
        val dz = max(abs(z) - inner, 0f)
        val outside = sqrt(dx * dx + dz * dz)
        val inside = min(max(abs(x) - inner, abs(z) - inner), 0f)
        return outside + inside - ISLAND_CORNER_RADIUS
    }

    /**
     * Smooth analytical ground height for the expanded island, beaches, and seabed.
     * Matches GLB city height (Y = 0.0) seamlessly at the 160m city border.
     */
    fun outerTerrainHeight(x: Float, z: Float): Float {
        val d = beachDistance(x, z)
        return when {
            d <= 0f -> 0f
            d <= BEACH_WIDTH -> {
                val t = (d / BEACH_WIDTH).coerceIn(0f, 1f)
                // Gentle natural beach berm tapering smoothly into the waterline (-1.20m)
                val smooth = t * t * (3f - 2f * t)
                0f + (WATER_LEVEL - 0f) * smooth
            }
            d <= BEACH_WIDTH + 48f -> {
                val t = ((d - BEACH_WIDTH) / 48f).coerceIn(0f, 1f)
                WATER_LEVEL - t * 3.8f
            }
            else -> -5.0f
        }
    }

    /**
     * Checks whether (x, z) lies inside the wooden coastal beach piers.
     */
    fun pierHeightAt(x: Float, z: Float): Float? {
        // South Pier (from Z=230 to Z=310 at X=-30)
        if (abs(x - (-30f)) <= 4.2f && z in 228f..310f) return 0.55f
        // North Pier (from Z=-230 to Z=-310 at X=-30)
        if (abs(x - (-30f)) <= 4.2f && z in -310f..-228f) return 0.55f
        // West Pier (from X=-230 to X=-310 at Z=0)
        if (abs(z) <= 4.2f && x in -310f..-228f) return 0.55f
        // East Pier (from X=230 to X=310 at Z=0)
        if (abs(z) <= 4.2f && x in 228f..310f) return 0.55f
        return null
    }

    /**
     * Softly clamps a point so the player can walk on the entire island, all 4 beaches, piers,
     * and wade slightly into the ocean surf without falling into deep water.
     */
    fun clampToIsland(x: Float, z: Float): Pair<Float, Float> {
        if (pierHeightAt(x, z) != null) return Pair(x, z)
        val d = beachDistance(x, z)
        val maxD = BEACH_WIDTH + 9.5f // Wade slightly into turquoise surf!
        if (d <= maxD) return Pair(x, z)
        // Project smoothly back onto maxD along finite-difference gradient
        val eps = 1f
        var gx = beachDistance(x + eps, z) - beachDistance(x - eps, z)
        var gz = beachDistance(x, z + eps) - beachDistance(x, z - eps)
        val gl = sqrt(gx * gx + gz * gz).coerceAtLeast(1e-4f)
        gx /= gl; gz /= gl
        val push = d - maxD
        return Pair(x - gx * push, z - gz * push)
    }

    // Auto day/night cycle duration
    const val FULL_DAY_SECONDS = 180f

    // Districts including new coastal beaches & promenade
    val DISTRICTS: List<DistrictZone> = listOf(
        DistrictZone("downtown", "DOWNTOWN DISTRICT", -30f, 5f, -45f, 45f, 12f, 45f),
        DistrictZone("park", "CENTRAL PARK", -30f, 4f, 30f, 22f, 10f, 22f),
        DistrictZone("bridge", "GRAND RIVER BRIDGE", 62f, 5f, 0f, 22f, 12f, 14f),
        DistrictZone("civic", "CIVIC HALL PLAZA", 100f, 5f, -30f, 21f, 12f, 18f),
        DistrictZone("harbor", "HARBOR WAREHOUSE", 120f, 5f, 60f, 28f, 12f, 40f),
        DistrictZone("beach_south", "SUNSET SOUTH BEACH", 0f, 4f, 260f, 240f, 12f, 45f),
        DistrictZone("beach_north", "PALM NORTH BEACH", 0f, 4f, -260f, 240f, 12f, 45f),
        DistrictZone("beach_west", "GOLDEN WEST BEACH", -260f, 4f, 0f, 45f, 12f, 220f),
        DistrictZone("beach_east", "BAYVIEW EAST BEACH", 260f, 4f, 0f, 45f, 12f, 220f),
        DistrictZone("promenade", "COASTAL PROMENADE", 0f, 4f, 200f, 210f, 10f, 22f)
    )

    // 10 Collectible City & Beach Orbs (6 original city + 4 scenic ocean pier/beach orbs)
    val COLLECTIBLE_ORBS: List<Vec3> = listOf(
        Vec3(-30f, 1.9f, 21.5f),   // Central Park North fountain edge
        Vec3(0f, 1.7f, 0f),        // Midtown Crossroads
        Vec3(62f, 2.8f, 0f),       // Grand River Bridge arch center
        Vec3(100f, 2.2f, -15f),    // Civic Hall Plaza entrance
        Vec3(-60f, 1.7f, -60f),    // Downtown Skyscraper Plaza
        Vec3(118f, 1.7f, 60f),     // Harbor Warehouse yard
        Vec3(-30f, 2.1f, 304f),    // South Ocean Pier end
        Vec3(-30f, 2.1f, -304f),   // North Ocean Pier end
        Vec3(-304f, 2.1f, 0f),     // West Ocean Pier end
        Vec3(304f, 2.1f, 0f)       // East Ocean Pier end
    )

    // Traffic road coordinates (existing city + new coastal ring road at ±205m!)
    val ROAD_X = floatArrayOf(-120f, -60f, 0f, 118f)
    val ROAD_Z = floatArrayOf(-120f, -60f, 0f, 60f, 120f)
    const val CARS_PER_ROAD = 2
    const val CAR_MIN_SPEED = 10f
    const val CAR_MAX_SPEED = 18f
    const val CAR_LANE_OFFSET = 3.1f
    const val CAR_WRAP_BOUND = 198f // Traffic now flows cleanly to the coastal ring road!

    val CAR_COLORS: Array<FloatArray> = arrayOf(
        floatArrayOf(0.94f, 0.27f, 0.27f), // Red
        floatArrayOf(0.23f, 0.51f, 0.96f), // Blue
        floatArrayOf(0.98f, 0.80f, 0.08f), // Yellow
        floatArrayOf(0.95f, 0.96f, 0.98f), // White
        floatArrayOf(0.06f, 0.72f, 0.51f)  // Emerald
    )

    private fun dirFromEuler(pitchDeg: Float, yawDeg: Float): FloatArray {
        val p = Math.toRadians(pitchDeg.toDouble())
        val y = Math.toRadians(yawDeg.toDouble())
        val x = (cos(p) * sin(y)).toFloat()
        val yy = sin(p).toFloat()
        val z = (cos(p) * cos(y)).toFloat()
        val len = sqrt(x * x + yy * yy + z * z).coerceAtLeast(1e-5f)
        return floatArrayOf(x / len, yy / len, z / len)
    }

    val PRESETS: List<AtmospherePreset> = listOf(
        AtmospherePreset(
            index = 0,
            name = "DAY",
            skyZenith = floatArrayOf(0.20f, 0.52f, 0.88f),
            skyHorizon = floatArrayOf(0.66f, 0.84f, 0.96f),
            fogColor = floatArrayOf(0.63f, 0.81f, 0.94f),
            sunColor = floatArrayOf(1.0f, 0.96f, 0.87f),
            sunDiscColor = floatArrayOf(1.0f, 0.97f, 0.84f),
            ambientSky = floatArrayOf(0.62f, 0.72f, 0.84f),
            ambientGround = floatArrayOf(0.38f, 0.40f, 0.42f),
            sunIntensity = 1.65f,
            emissiveBoost = 0.55f,
            starAlpha = 0.0f,
            fogDensity = 0.00105f,
            sunDir = dirFromEuler(48f, -35f)
        ),
        AtmospherePreset(
            index = 1,
            name = "SUNSET",
            skyZenith = floatArrayOf(0.17f, 0.16f, 0.42f),
            skyHorizon = floatArrayOf(0.99f, 0.50f, 0.25f),
            fogColor = floatArrayOf(0.86f, 0.48f, 0.31f),
            sunColor = floatArrayOf(1.0f, 0.58f, 0.27f),
            sunDiscColor = floatArrayOf(1.0f, 0.78f, 0.36f),
            ambientSky = floatArrayOf(0.54f, 0.35f, 0.39f),
            ambientGround = floatArrayOf(0.24f, 0.16f, 0.18f),
            sunIntensity = 1.75f,
            emissiveBoost = 2.15f,
            starAlpha = 0.28f,
            fogDensity = 0.00115f,
            sunDir = dirFromEuler(14f, -152f)
        ),
        AtmospherePreset(
            index = 2,
            name = "NIGHT",
            skyZenith = floatArrayOf(0.01f, 0.03f, 0.10f),
            skyHorizon = floatArrayOf(0.06f, 0.13f, 0.28f),
            fogColor = floatArrayOf(0.04f, 0.09f, 0.20f),
            sunColor = floatArrayOf(0.56f, 0.74f, 1.0f),
            sunDiscColor = floatArrayOf(0.88f, 0.94f, 1.0f),
            ambientSky = floatArrayOf(0.19f, 0.28f, 0.44f),
            ambientGround = floatArrayOf(0.08f, 0.10f, 0.16f),
            sunIntensity = 0.65f,
            emissiveBoost = 2.85f,
            starAlpha = 1.0f,
            fogDensity = 0.00125f,
            sunDir = dirFromEuler(52f, 145f)
        )
    )
}
