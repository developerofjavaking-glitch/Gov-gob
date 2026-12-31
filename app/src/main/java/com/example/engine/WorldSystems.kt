package com.example.engine

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Craig Reynolds Boids flocking simulation for 48 soaring birds over the city skyline & river.
 * Rendered via OpenGL ES 3.0 Hardware Instancing (glDrawElementsInstanced).
 */
class BoidsSystem(val count: Int = 48) {
    val px = FloatArray(count)
    val py = FloatArray(count)
    val pz = FloatArray(count)
    val vx = FloatArray(count)
    val vy = FloatArray(count)
    val vz = FloatArray(count)
    val phase = FloatArray(count)
    val scale = FloatArray(count)

    init {
        val rng = Random(2026)
        for (i in 0 until count) {
            px[i] = (rng.nextFloat() - 0.5f) * 140f
            py[i] = 28f + rng.nextFloat() * 34f
            pz[i] = (rng.nextFloat() - 0.5f) * 140f
            val a = rng.nextFloat() * 2f * PI.toFloat()
            val spd = 8f + rng.nextFloat() * 5f
            vx[i] = cos(a) * spd
            vy[i] = (rng.nextFloat() - 0.5f) * 1.2f
            vz[i] = sin(a) * spd
            phase[i] = rng.nextFloat() * 2f * PI.toFloat()
            scale[i] = 0.85f + rng.nextFloat() * 0.65f
        }
    }

    fun update(dt: Float) {
        val neighborR = 19f
        val sepR = 5.5f
        val maxSpeed = 14f
        val minSpeed = 7.5f

        for (i in 0 until count) {
            var sepX = 0f; var sepY = 0f; var sepZ = 0f
            var aliX = 0f; var aliY = 0f; var aliZ = 0f
            var cohX = 0f; var cohY = 0f; var cohZ = 0f
            var nCount = 0

            val xi = px[i]; val yi = py[i]; val zi = pz[i]

            for (j in 0 until count) {
                if (i == j) continue
                val dx = px[j] - xi
                val dy = py[j] - yi
                val dz = pz[j] - zi
                val dSq = dx * dx + dy * dy + dz * dz
                if (dSq < neighborR * neighborR && dSq > 0.001f) {
                    val d = sqrt(dSq)
                    aliX += vx[j]; aliY += vy[j]; aliZ += vz[j]
                    cohX += px[j]; cohY += py[j]; cohZ += pz[j]
                    if (d < sepR) {
                        val push = (sepR - d) / sepR
                        sepX -= (dx / d) * push
                        sepY -= (dy / d) * push
                        sepZ -= (dz / d) * push
                    }
                    nCount++
                }
            }

            var ax = 0f; var ay = 0f; var az = 0f
            if (nCount > 0) {
                val inv = 1f / nCount
                ax += (aliX * inv - vx[i]) * 0.9f
                ay += (aliY * inv - vy[i]) * 0.9f
                az += (aliZ * inv - vz[i]) * 0.9f

                ax += (cohX * inv - xi) * 0.25f
                ay += (cohY * inv - yi) * 0.25f
                az += (cohZ * inv - zi) * 0.25f

                ax += sepX * 9.5f
                ay += sepY * 6.5f
                az += sepZ * 9.5f
            }

            // Soft flock orbit across city skyline, beaches & ocean piers
            val orbitX = 0f
            val orbitZ = 0f
            if (xi - orbitX > 195f) ax -= 6.5f
            if (xi - orbitX < -195f) ax += 6.5f
            if (zi - orbitZ > 195f) az -= 6.5f
            if (zi - orbitZ < -195f) az += 6.5f
            if (yi < 24f) ay += 4.5f
            if (yi > 72f) ay -= 4.5f

            vx[i] += ax * dt
            vy[i] += ay * dt
            vz[i] += az * dt

            val spd = sqrt(vx[i] * vx[i] + vy[i] * vy[i] + vz[i] * vz[i]).coerceAtLeast(0.01f)
            val clamped = spd.coerceIn(minSpeed, maxSpeed)
            val k = clamped / spd
            vx[i] *= k; vy[i] *= k; vz[i] *= k

            px[i] += vx[i] * dt
            py[i] += vy[i] * dt
            pz[i] += vz[i] * dt
            phase[i] += dt * (6.5f + clamped * 0.25f)
        }
    }

    fun yawDeg(i: Int): Float = Math.toDegrees(atan2(vx[i].toDouble(), vz[i].toDouble())).toFloat()
}

/**
 * Animated articulated NPC pedestrians walking smoothly along sidewalks, park walkways, beaches & piers.
 */
class NpcAgent(
    var x: Float,
    var z: Float,
    val startX: Float,
    val startZ: Float,
    val endX: Float,
    val endZ: Float,
    val speed: Float,
    val shirtColor: FloatArray,
    val pantsColor: FloatArray,
    val skinColor: FloatArray,
    val capColor: FloatArray,
    var towardEnd: Boolean = true,
    var yawDeg: Float = 0f,
    var walkPhase: Float = 0f
)

class NpcSystem {
    val agents: List<NpcAgent>

    init {
        val shirts = arrayOf(
            floatArrayOf(0.92f, 0.30f, 0.24f),
            floatArrayOf(0.20f, 0.56f, 0.90f),
            floatArrayOf(0.95f, 0.68f, 0.16f),
            floatArrayOf(0.14f, 0.72f, 0.54f),
            floatArrayOf(0.64f, 0.36f, 0.88f),
            floatArrayOf(0.96f, 0.96f, 0.97f),
            floatArrayOf(0.96f, 0.44f, 0.18f)
        )
        val pants = arrayOf(
            floatArrayOf(0.14f, 0.18f, 0.26f),
            floatArrayOf(0.22f, 0.28f, 0.36f),
            floatArrayOf(0.32f, 0.26f, 0.20f),
            floatArrayOf(0.18f, 0.22f, 0.28f)
        )
        val skins = arrayOf(
            floatArrayOf(0.88f, 0.70f, 0.56f),
            floatArrayOf(0.76f, 0.55f, 0.40f),
            floatArrayOf(0.62f, 0.43f, 0.30f),
            floatArrayOf(0.92f, 0.78f, 0.64f)
        )
        val caps = arrayOf(
            floatArrayOf(0.12f, 0.12f, 0.15f),
            floatArrayOf(0.35f, 0.22f, 0.12f),
            floatArrayOf(0.90f, 0.34f, 0.18f),
            floatArrayOf(0.16f, 0.34f, 0.62f)
        )
        // Sidewalk, plaza, beach boardwalk & pier patrol routes staying strictly clear of car lanes & buildings
        val routes = listOf(
            // Central Park scenic perimeter
            floatArrayOf(-44f, 44f, -16f, 44f),
            floatArrayOf(-44f, 16f, -16f, 16f),
            floatArrayOf(-44f, 16f, -44f, 44f),
            floatArrayOf(-16f, 16f, -16f, 44f),
            floatArrayOf(-38f, 38f, -22f, 38f),
            floatArrayOf(-22f, 22f, -38f, 22f),
            // Downtown boulevard sidewalks
            floatArrayOf(-50f, -8f, -10f, -8f),
            floatArrayOf(-8f, -10f, -8f, -50f),
            floatArrayOf(8f, -10f, 8f, -50f),
            floatArrayOf(-50f, -52f, -10f, -52f),
            // Civic Hall Plaza promenade (clear of marble grand staircase at Z=-11.2..-16.2)
            floatArrayOf(88f, -18f, 112f, -18f),
            floatArrayOf(90f, -9.5f, 110f, -9.5f),
            // Bridge approaches (clear of bridge ramps)
            floatArrayOf(21f, -16f, 21f, 16f),
            floatArrayOf(103f, -16f, 103f, 16f),
            // Harbor Warehouse approach sidewalk
            floatArrayOf(110f, 12f, 110f, 52f),
            floatArrayOf(126f, 12f, 126f, 52f),
            // Beach promenade & 4 scenic ocean piers
            floatArrayOf(-30f, 234f, -30f, 294f),
            floatArrayOf(-30f, -234f, -30f, -294f),
            floatArrayOf(-234f, 0f, -294f, 0f),
            floatArrayOf(234f, 0f, 294f, 0f),
            floatArrayOf(-92f, 248f, -44f, 248f),
            floatArrayOf(-92f, -248f, -44f, -248f),
            floatArrayOf(-248f, 20f, -248f, 92f),
            floatArrayOf(248f, 20f, 248f, 92f)
        )

        val rng = Random(99)
        agents = routes.mapIndexed { idx, r ->
            val t = rng.nextFloat()
            val x = r[0] + (r[2] - r[0]) * t
            val z = r[1] + (r[3] - r[1]) * t
            val dirEnd = rng.nextBoolean()
            val yaw = Math.toDegrees(atan2((r[2] - r[0]).toDouble(), (r[3] - r[1]).toDouble())).toFloat()
            NpcAgent(
                x = x, z = z,
                startX = r[0], startZ = r[1],
                endX = r[2], endZ = r[3],
                speed = 1.5f + rng.nextFloat() * 1.15f,
                shirtColor = shirts[idx % shirts.size],
                pantsColor = pants[idx % pants.size],
                skinColor = skins[idx % skins.size],
                capColor = caps[idx % caps.size],
                towardEnd = dirEnd,
                yawDeg = if (dirEnd) yaw else yaw + 180f,
                walkPhase = rng.nextFloat() * 6.28f
            )
        }
    }

    fun update(dt: Float, playerX: Float, playerZ: Float) {
        for (a in agents) {
            // Pause briefly if player stands right in front
            val pdx = playerX - a.x
            val pdz = playerZ - a.z
            if (pdx * pdx + pdz * pdz < 2.2f * 2.2f) {
                a.walkPhase *= 0.90f
                continue
            }

            val tx = if (a.towardEnd) a.endX else a.startX
            val tz = if (a.towardEnd) a.endZ else a.startZ
            val dx = tx - a.x
            val dz = tz - a.z
            val d = sqrt(dx * dx + dz * dz)
            if (d < 0.6f) {
                a.towardEnd = !a.towardEnd
                continue
            }
            val nx = dx / d
            val nz = dz / d
            a.x += nx * a.speed * dt
            a.z += nz * a.speed * dt
            a.yawDeg = Math.toDegrees(atan2(nx.toDouble(), nz.toDouble())).toFloat()
            a.walkPhase += dt * (4.8f + a.speed * 1.4f)
        }
    }
}

/**
 * Lightweight real-time particle system for fountain mist, sunset embers, exhaust smoke, footstep dust, and orb bursts.
 */
class ParticleSystem(val maxParticles: Int = 260) {
    val pos = FloatArray(maxParticles * 3)
    val col = FloatArray(maxParticles * 4)
    val size = FloatArray(maxParticles)
    private val vel = FloatArray(maxParticles * 3)
    private val life = FloatArray(maxParticles)
    private val maxLife = FloatArray(maxParticles)
    private val hasGravity = BooleanArray(maxParticles)
    private var cursor = 0
    private val rng = Random(77)

    private var fountainTimer = 0f
    private var ambientTimer = 0f

    fun spawn(
        x: Float, y: Float, z: Float,
        vx: Float, vy: Float, vz: Float,
        r: Float, g: Float, b: Float, a: Float,
        pSize: Float, lifetime: Float,
        applyGravity: Boolean = false
    ) {
        val i = cursor
        cursor = (cursor + 1) % maxParticles
        val p3 = i * 3
        val c4 = i * 4
        pos[p3] = x; pos[p3 + 1] = y; pos[p3 + 2] = z
        vel[p3] = vx; vel[p3 + 1] = vy; vel[p3 + 2] = vz
        col[c4] = r; col[c4 + 1] = g; col[c4 + 2] = b; col[c4 + 3] = a
        size[i] = pSize
        life[i] = lifetime
        maxLife[i] = lifetime
        hasGravity[i] = applyGravity
    }

    fun emitFootstepDust(x: Float, y: Float, z: Float) {
        repeat(3) {
            spawn(
                x + (rng.nextFloat() - 0.5f) * 0.4f, y + 0.08f, z + (rng.nextFloat() - 0.5f) * 0.4f,
                (rng.nextFloat() - 0.5f) * 1.1f, 0.4f + rng.nextFloat() * 0.8f, (rng.nextFloat() - 0.5f) * 1.1f,
                0.85f, 0.80f, 0.72f, 0.48f,
                14f + rng.nextFloat() * 10f, 0.45f + rng.nextFloat() * 0.25f
            )
        }
    }

    fun emitOrbBurst(x: Float, y: Float, z: Float) {
        repeat(28) { i ->
            val a = rng.nextFloat() * 2f * PI.toFloat()
            val spd = 2.5f + rng.nextFloat() * 5.0f
            val isGold = i % 2 == 0
            spawn(
                x, y, z,
                cos(a) * spd, 1.5f + rng.nextFloat() * 4.5f, sin(a) * spd,
                if (isGold) 1.0f else 0.25f,
                if (isGold) 0.84f else 0.82f,
                if (isGold) 0.22f else 1.0f,
                0.95f,
                18f + rng.nextFloat() * 14f,
                0.7f + rng.nextFloat() * 0.5f
            )
        }
    }

    fun emitExhaust(x: Float, y: Float, z: Float, dirX: Float, dirZ: Float, isAuto: Boolean) {
        spawn(
            x - dirX * (if (isAuto) 1.35f else 2.25f) + (rng.nextFloat() - 0.5f) * 0.25f,
            y + 0.36f,
            z - dirZ * (if (isAuto) 1.35f else 2.25f) + (rng.nextFloat() - 0.5f) * 0.25f,
            -dirX * 1.0f + (rng.nextFloat() - 0.5f) * 0.5f,
            0.55f + rng.nextFloat() * 0.45f,
            -dirZ * 1.0f + (rng.nextFloat() - 0.5f) * 0.5f,
            0.76f, 0.78f, 0.82f, 0.32f,
            13f + rng.nextFloat() * 9f,
            0.65f + rng.nextFloat() * 0.35f
        )
    }

    fun update(dt: Float, playerX: Float, playerY: Float, playerZ: Float, presetIndex: Int) {
        // 1. Continuous Central Park Fountain spray at (-30, 1.4, 30)
        fountainTimer += dt
        if (fountainTimer >= 0.045f) {
            fountainTimer = 0f
            val a = rng.nextFloat() * 2f * PI.toFloat()
            val rSpd = 0.8f + rng.nextFloat() * 1.8f
            spawn(
                -30f + cos(a) * 0.3f, 2.75f, 30f + sin(a) * 0.3f,
                cos(a) * rSpd, 2.6f + rng.nextFloat() * 1.8f, sin(a) * rSpd,
                0.76f, 0.92f, 1.0f, 0.65f,
                14f + rng.nextFloat() * 10f,
                1.1f + rng.nextFloat() * 0.45f,
                applyGravity = true
            )
        }

        // 2. Ambient floating particles (golden sunset embers / night fireflies / daytime pollen)
        ambientTimer += dt
        val emitRate = if (presetIndex == 1) 0.06f else 0.14f
        if (ambientTimer >= emitRate) {
            ambientTimer = 0f
            val px = playerX + (rng.nextFloat() - 0.5f) * 46f
            val py = playerY + 1.0f + rng.nextFloat() * 10f
            val pz = playerZ + (rng.nextFloat() - 0.5f) * 46f
            when (presetIndex) {
                1 -> spawn(px, py, pz, (rng.nextFloat() - 0.5f) * 0.8f, 0.35f + rng.nextFloat() * 0.4f, (rng.nextFloat() - 0.5f) * 0.8f, 1.0f, 0.72f, 0.34f, 0.85f, 11f + rng.nextFloat() * 7f, 3.2f)
                2 -> spawn(px, py, pz, (rng.nextFloat() - 0.5f) * 0.5f, 0.25f, (rng.nextFloat() - 0.5f) * 0.5f, 0.55f, 0.90f, 1.0f, 0.75f, 9f + rng.nextFloat() * 6f, 3.0f)
                else -> spawn(px, py, pz, (rng.nextFloat() - 0.5f) * 0.6f, 0.15f, (rng.nextFloat() - 0.5f) * 0.6f, 1.0f, 0.98f, 0.90f, 0.45f, 7f + rng.nextFloat() * 5f, 2.8f)
            }
        }

        // Integrate active particles
        for (i in 0 until maxParticles) {
            if (life[i] <= 0f) {
                col[i * 4 + 3] = 0f
                continue
            }
            life[i] -= dt
            if (life[i] <= 0f) {
                col[i * 4 + 3] = 0f
                continue
            }
            val p3 = i * 3
            val c4 = i * 4
            // Gravity only on particles flagged as falling drops (e.g., fountain spray)
            if (hasGravity[i]) {
                vel[p3 + 1] -= 5.8f * dt
            }
            pos[p3] += vel[p3] * dt
            pos[p3 + 1] += vel[p3 + 1] * dt
            pos[p3 + 2] += vel[p3 + 2] * dt
            val ratio = (life[i] / maxLife[i]).coerceIn(0f, 1f)
            col[c4 + 3] = ratio * 0.85f
        }
    }
}
