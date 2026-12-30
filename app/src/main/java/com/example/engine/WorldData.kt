package com.example.engine

import kotlin.math.cos
import kotlin.math.sin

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
        return kotlin.math.abs(px - centerX) <= halfX &&
            kotlin.math.abs(py - centerY) <= halfY &&
            kotlin.math.abs(pz - centerZ) <= halfZ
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
    // Player physics constants ported directly from MobileFPSController.cs
    const val WALK_SPEED = 6.2f
    const val SPRINT_SPEED = 10.5f
    const val CROUCH_SPEED = 3.2f
    const val ACCELERATION = 14f
    const val JUMP_HEIGHT = 1.65f
    const val GRAVITY = -22f
    const val COYOTE_TIME = 0.14f

    const val STANDING_HEIGHT = 1.8f
    const val CROUCHING_HEIGHT = 1.05f
    const val CAMERA_STANDING_Y = 1.62f
    const val CAMERA_CROUCHING_Y = 0.92f
    const val PLAYER_RADIUS = 0.42f
    const val STEP_OFFSET = 0.48f

    const val BOB_FREQUENCY = 9.5f
    const val BOB_AMPLITUDE = 0.055f

    const val MAX_STAMINA = 100f
    const val STAMINA_DRAIN_PER_SEC = 22f
    const val STAMINA_REGEN_PER_SEC = 16f

    const val DEFAULT_TOUCH_SENSITIVITY = 0.16f
    const val MIN_TOUCH_SENSITIVITY = 0.06f
    const val MAX_TOUCH_SENSITIVITY = 0.45f
    const val MAX_PITCH_DEG = 82f

    // Spawn at Central Park edge facing North (-Z) toward fountain & Downtown skyscrapers
    const val SPAWN_X = -30f
    const val SPAWN_Y = 0.2f
    const val SPAWN_Z = 45f
    const val SPAWN_YAW_DEG = 0f
    const val FALL_RESPAWN_Y = -1.8f
    const val WORLD_HALF_EXTENT = 156f

    // Auto day/night cycle duration from DayNightCycle.cs
    const val FULL_DAY_SECONDS = 180f

    // Exact 5 District Zones from CityProjectSetupWizard.cs
    val DISTRICTS: List<DistrictZone> = listOf(
        DistrictZone("downtown", "DOWNTOWN DISTRICT", -30f, 5f, -45f, 45f, 12f, 45f),
        DistrictZone("park", "CENTRAL PARK", -30f, 4f, 30f, 22f, 10f, 22f),
        DistrictZone("bridge", "GRAND RIVER BRIDGE", 62f, 5f, 0f, 22f, 12f, 14f),
        DistrictZone("civic", "CIVIC HALL PLAZA", 100f, 5f, -30f, 21f, 12f, 18f),
        DistrictZone("harbor", "HARBOR WAREHOUSE", 120f, 5f, 60f, 28f, 12f, 40f)
    )

    // Exact 6 City Orb collectible positions from CityProjectSetupWizard.cs
    val COLLECTIBLE_ORBS: List<Vec3> = listOf(
        Vec3(-30f, 1.9f, 21.5f),  // Central Park North fountain edge
        Vec3(0f, 1.7f, 0f),       // Midtown Crossroads
        Vec3(62f, 2.8f, 0f),      // Grand River Bridge arch center
        Vec3(100f, 2.2f, -15f),   // Civic Hall Plaza entrance
        Vec3(-60f, 1.7f, -60f),   // Downtown Skyscraper Plaza
        Vec3(118f, 1.7f, 60f)     // Harbor Warehouse yard
    )

    // Exact traffic road coordinates from TrafficManager.cs
    val ROAD_X = floatArrayOf(-120f, -60f, 0f, 118f)
    val ROAD_Z = floatArrayOf(-120f, -60f, 0f, 60f, 120f)
    const val CARS_PER_ROAD = 2
    const val CAR_MIN_SPEED = 10f
    const val CAR_MAX_SPEED = 18f
    const val CAR_LANE_OFFSET = 3.1f
    const val CAR_WRAP_BOUND = 152f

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
        val len = kotlin.math.sqrt(x * x + yy * yy + z * z).coerceAtLeast(1e-5f)
        return floatArrayOf(x / len, yy / len, z / len)
    }

    // Atmosphere presets directly matching DayNightCycle.cs with enhanced sky gradient & night glow
    val PRESETS: List<AtmospherePreset> = listOf(
        AtmospherePreset(
            index = 0,
            name = "DAY",
            skyZenith = floatArrayOf(0.24f, 0.54f, 0.86f),
            skyHorizon = floatArrayOf(0.68f, 0.83f, 0.95f),
            fogColor = floatArrayOf(0.64f, 0.80f, 0.93f),
            sunColor = floatArrayOf(1.0f, 0.96f, 0.87f),
            sunDiscColor = floatArrayOf(1.0f, 0.97f, 0.84f),
            ambientSky = floatArrayOf(0.60f, 0.69f, 0.80f),
            ambientGround = floatArrayOf(0.38f, 0.40f, 0.42f),
            sunIntensity = 1.65f,
            emissiveBoost = 0.55f,
            starAlpha = 0.0f,
            fogDensity = 0.0020f,
            sunDir = dirFromEuler(48f, -35f)
        ),
        AtmospherePreset(
            index = 1,
            name = "SUNSET",
            skyZenith = floatArrayOf(0.18f, 0.17f, 0.42f),
            skyHorizon = floatArrayOf(0.99f, 0.52f, 0.28f),
            fogColor = floatArrayOf(0.86f, 0.48f, 0.32f),
            sunColor = floatArrayOf(1.0f, 0.58f, 0.28f),
            sunDiscColor = floatArrayOf(1.0f, 0.78f, 0.36f),
            ambientSky = floatArrayOf(0.52f, 0.34f, 0.38f),
            ambientGround = floatArrayOf(0.24f, 0.16f, 0.18f),
            sunIntensity = 1.75f,
            emissiveBoost = 2.15f,
            starAlpha = 0.28f,
            fogDensity = 0.0023f,
            sunDir = dirFromEuler(15f, -152f)
        ),
        AtmospherePreset(
            index = 2,
            name = "NIGHT",
            skyZenith = floatArrayOf(0.01f, 0.03f, 0.10f),
            skyHorizon = floatArrayOf(0.06f, 0.12f, 0.26f),
            fogColor = floatArrayOf(0.04f, 0.08f, 0.19f),
            sunColor = floatArrayOf(0.56f, 0.74f, 1.0f),
            sunDiscColor = floatArrayOf(0.88f, 0.94f, 1.0f),
            ambientSky = floatArrayOf(0.18f, 0.26f, 0.42f),
            ambientGround = floatArrayOf(0.07f, 0.09f, 0.14f),
            sunIntensity = 0.65f,
            emissiveBoost = 2.85f,
            starAlpha = 1.0f,
            fogDensity = 0.0027f,
            sunDir = dirFromEuler(52f, 145f)
        )
    )
}
