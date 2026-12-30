package com.example.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class TrunkCollider(val x: Float, val z: Float, val radius: Float, val minY: Float = -2f, val maxY: Float = 8f)

data class IslandWorldData(
    val outerLandMesh: SimpleMesh,
    val riverbankMesh: SimpleMesh,
    val beachSandMesh: SimpleMesh,
    val coastalRoadMesh: SimpleMesh,
    val coastalStripeMesh: SimpleMesh,
    val pierDeckMesh: SimpleMesh,
    val pierRailMesh: SimpleMesh,
    val oceanMesh: SimpleMesh,
    val palmTrunkMesh: SimpleMesh,
    val palmFrondMesh: SimpleMesh,
    val parkTreeTrunkMesh: SimpleMesh,
    val parkTreeLeafMesh: SimpleMesh,
    val umbrellaRedMesh: SimpleMesh,
    val umbrellaBlueMesh: SimpleMesh,
    val umbrellaPoleMesh: SimpleMesh,
    val lifeguardMesh: SimpleMesh,
    val rockMesh: SimpleMesh,
    val trunkColliders: List<TrunkCollider>
)

private class MeshAccum {
    val pos = ArrayList<Float>()
    val norm = ArrayList<Float>()
    val idx = ArrayList<Int>()

    fun addVert(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float): Int {
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        val i = pos.size / 3
        pos.add(x); pos.add(y); pos.add(z)
        norm.add(nx / len); norm.add(ny / len); norm.add(nz / len)
        return i
    }

    fun addTri(a: Int, b: Int, c: Int) {
        idx.add(a); idx.add(b); idx.add(c)
    }

    fun addQuad(a: Int, b: Int, c: Int, d: Int) {
        idx.add(a); idx.add(b); idx.add(c)
        idx.add(a); idx.add(c); idx.add(d)
    }

    fun addBox(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float) {
        val m = ProceduralGeometry.createBox(cx, cy, cz, sx, sy, sz)
        val base = pos.size / 3
        for (v in m.positions) pos.add(v)
        for (n in m.normals) norm.add(n)
        for (id in m.indices) idx.add(base + id)
    }

    fun addTaperedSeg(
        x0: Float, y0: Float, z0: Float, r0: Float,
        x1: Float, y1: Float, z1: Float, r1: Float,
        sides: Int = 6
    ) {
        val base = pos.size / 3
        for (s in 0..sides) {
            val a = (s.toFloat() / sides) * 2f * PI.toFloat()
            val ca = cos(a); val sa = sin(a)
            addVert(x0 + ca * r0, y0, z0 + sa * r0, ca, 0.1f, sa)
            addVert(x1 + ca * r1, y1, z1 + sa * r1, ca, 0.1f, sa)
        }
        for (s in 0 until sides) {
            val i0 = base + s * 2
            addQuad(i0, i0 + 2, i0 + 3, i0 + 1)
        }
    }

    fun addCanopyPuff(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, stacks: Int = 5, slices: Int = 8) {
        val base = pos.size / 3
        for (i in 0..stacks) {
            val phi = (i.toFloat() / stacks) * PI.toFloat()
            val sp = sin(phi); val cp = cos(phi)
            for (j in 0..slices) {
                val theta = (j.toFloat() / slices) * 2f * PI.toFloat()
                val dx = cos(theta) * sp
                val dy = cp
                val dz = sin(theta) * sp
                // Bias canopy normals upward for soft sunlit foliage shading
                addVert(cx + dx * rx, cy + dy * ry, cz + dz * rz, dx, dy + 0.52f, dz)
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = base + i * stride + j
                val b = a + stride
                addTri(a, b, a + 1)
                addTri(b, b + 1, a + 1)
            }
        }
    }

    fun build(): SimpleMesh = SimpleMesh(pos.toFloatArray(), norm.toFloatArray(), idx.toIntArray())
}

/**
 * Generates the expanded coastal island surrounding the core GLB city:
 * - Greenbelt promenade extending out to rounded ±232m
 * - Sloping golden sandy beach around all 4 sides & 4 rounded corners (232m -> 286m waterline -> 334m seabed)
 * - Endless animated surrounding ocean out to ±1400m on all 4 sides
 * - Coastal ring road at ±205m with 2 river bridges & road connector extensions
 * - 4 detailed wooden ocean piers extending to ±310m
 * - Palms, broad-leaf coastal trees, beach umbrellas, lifeguard watchtowers & corner boulders
 */
object IslandBuilder {

    private const val CORE = WorldData.CITY_CORE_HALF           // 160f
    private const val GREEN_HALF = WorldData.ISLAND_GREEN_HALF  // 232f
    private const val CORNER_R = WorldData.ISLAND_CORNER_RADIUS // 56f
    private const val INNER = GREEN_HALF - CORNER_R             // 176f
    private const val RIVER_MIN = WorldData.RIVER_MIN_X         // 42f
    private const val RIVER_MAX = WorldData.RIVER_MAX_X         // 82f

    fun build(): IslandWorldData {
        val colliders = mutableListOf<TrunkCollider>()

        val outerLand = buildOuterGreenbelt()
        val riverbank = buildRiverbankExtensions()
        val beachSand = buildBeachAndSeabedRing()
        val (coastalRoad, coastalStripe) = buildCoastalRoads()
        val (pierDeck, pierRail) = buildOceanPiers(colliders)
        val ocean = buildSurroundingOcean()

        val palmTrunk = MeshAccum()
        val palmFrond = MeshAccum()
        val parkTrunk = MeshAccum()
        val parkLeaf = MeshAccum()
        val umbRed = MeshAccum()
        val umbBlue = MeshAccum()
        val umbPole = MeshAccum()
        val lifeguard = MeshAccum()
        val rocks = MeshAccum()

        populateBeachesAndGreenbelt(
            palmTrunk, palmFrond, parkTrunk, parkLeaf,
            umbRed, umbBlue, umbPole, lifeguard, rocks, colliders
        )

        return IslandWorldData(
            outerLandMesh = outerLand,
            riverbankMesh = riverbank,
            beachSandMesh = beachSand,
            coastalRoadMesh = coastalRoad,
            coastalStripeMesh = coastalStripe,
            pierDeckMesh = pierDeck,
            pierRailMesh = pierRail,
            oceanMesh = ocean,
            palmTrunkMesh = palmTrunk.build(),
            palmFrondMesh = palmFrond.build(),
            parkTreeTrunkMesh = parkTrunk.build(),
            parkTreeLeafMesh = parkLeaf.build(),
            umbrellaRedMesh = umbRed.build(),
            umbrellaBlueMesh = umbBlue.build(),
            umbrellaPoleMesh = umbPole.build(),
            lifeguardMesh = lifeguard.build(),
            rockMesh = rocks.build(),
            trunkColliders = colliders
        )
    }

    /** Generates points along the rounded-square island perimeter at SDF offset `d` (0 = inner beach edge). */
    private fun roundedPerimeter(d: Float, edgeSteps: Int = 26, arcSteps: Int = 14): List<Pair<Float, Float>> {
        val r = (CORNER_R + d).coerceAtLeast(4f)
        val pts = ArrayList<Pair<Float, Float>>(4 * (edgeSteps + arcSteps))

        // Corner centers: TR(+I,+I), TL(-I,+I), BL(-I,-I), BR(+I,-I)
        fun arc(cx: Float, cz: Float, startDeg: Float, endDeg: Float) {
            for (s in 0 until arcSteps) {
                val a = Math.toRadians((startDeg + (endDeg - startDeg) * (s.toFloat() / arcSteps)).toDouble())
                pts.add(Pair(cx + (cos(a) * r).toFloat(), cz + (sin(a) * r).toFloat()))
            }
        }
        fun line(x0: Float, z0: Float, x1: Float, z1: Float) {
            for (s in 0 until edgeSteps) {
                val t = s.toFloat() / edgeSteps
                pts.add(Pair(x0 + (x1 - x0) * t, z0 + (z1 - z0) * t))
            }
        }

        // Right edge (+X, going +Z to -Z), then TR..BR
        arc(INNER, INNER, 0f, 90f)
        line(INNER, INNER + r, -INNER, INNER + r)
        arc(-INNER, INNER, 90f, 180f)
        line(-INNER - r, INNER, -INNER - r, -INNER)
        arc(-INNER, -INNER, 180f, 270f)
        line(-INNER, -INNER - r, INNER, -INNER - r)
        arc(INNER, -INNER, 270f, 360f)
        line(INNER + r, -INNER, INNER + r, INNER)

        return pts
    }

    /** Greenbelt ground filling the gap from core ±160m out to rounded ±232m, leaving the river open. */
    private fun buildOuterGreenbelt(): SimpleMesh {
        val m = MeshAccum()
        val y = -0.01f // Slightly below GLB road/plaza surfaces (0.04..0.06) and seamless with sidewalk (0.0)

        fun addRect(x0: Float, z0: Float, x1: Float, z1: Float) {
            val a = m.addVert(x0, y, z0, 0f, 1f, 0f)
            val b = m.addVert(x1, y, z0, 0f, 1f, 0f)
            val c = m.addVert(x1, y, z1, 0f, 1f, 0f)
            val d = m.addVert(x0, y, z1, 0f, 1f, 0f)
            m.addQuad(a, d, c, b)
        }

        // Subdivide outer annulus grid cleanly, keeping river open at X ∈ [42, 82] and city core open [-160, 160]
        val step = 12f
        val start = -GREEN_HALF
        val count = ((GREEN_HALF * 2f) / step).toInt()
        for (iz in 0 until count) {
            val z0 = start + iz * step
            val z1 = min(z0 + step, GREEN_HALF)
            val zc = (z0 + z1) * 0.5f
            for (ix in 0 until count) {
                val x0 = start + ix * step
                val x1 = min(x0 + step, GREEN_HALF)
                val xc = (x0 + x1) * 0.5f

                // Skip interior city square (GLB TerrainAndGround already covers [-160,160])
                if (xc > -CORE && xc < CORE && zc > -CORE && zc < CORE) continue
                // Skip river channel continuing North & South straight to the ocean!
                if (xc > RIVER_MIN && xc < RIVER_MAX) continue
                // Trim rounded outer corners cleanly where beach begins (d >= 0)
                val d00 = WorldData.beachDistance(x0, z0)
                val d10 = WorldData.beachDistance(x1, z0)
                val d11 = WorldData.beachDistance(x1, z1)
                val d01 = WorldData.beachDistance(x0, z1)
                if (d00 > 3f && d10 > 3f && d11 > 3f && d01 > 3f) continue

                addRect(x0, z0, x1, z1)
            }
        }
        // Subtle green transition skirt right along the 4 edges of ±160m core to eliminate any hairline gap
        addRect(-CORE - 1f, -CORE - 1f, RIVER_MIN, -CORE + 0.5f)
        addRect(RIVER_MAX, -CORE - 1f, CORE + 1f, -CORE + 0.5f)
        addRect(-CORE - 1f, CORE - 0.5f, RIVER_MIN, CORE + 1f)
        addRect(RIVER_MAX, CORE - 0.5f, CORE + 1f, CORE + 1f)
        addRect(-CORE - 1f, -CORE - 1f, -CORE + 0.5f, CORE + 1f)
        addRect(CORE - 0.5f, -CORE - 1f, CORE + 1f, CORE + 1f)

        return m.build()
    }

    /** Extends the river concrete embankments from Z = ±160m out to the beach at Z = ±232m. */
    private fun buildRiverbankExtensions(): SimpleMesh {
        val m = MeshAccum()
        fun addWallPair(z0: Float, z1: Float) {
            val zMid = (z0 + z1) * 0.5f
            val zLen = abs(z1 - z0)
            // West bank top curb & vertical face
            m.addBox(RIVER_MIN - 0.5f, -1.0f, zMid, 1.0f, 2.3f, zLen)
            // East bank top curb & vertical face
            m.addBox(RIVER_MAX + 0.5f, -1.0f, zMid, 1.0f, 2.3f, zLen)
        }
        addWallPair(CORE, GREEN_HALF - 2f)
        addWallPair(-GREEN_HALF + 2f, -CORE)
        return m.build()
    }

    /** Smooth rounded-square golden sandy beach sloping down from Y=0.0 -> waterline Y=-1.20m -> seabed Y=-5.0m. */
    private fun buildBeachAndSeabedRing(): SimpleMesh {
        val m = MeshAccum()
        val dStops = floatArrayOf(-3f, 0f, 5f, 12f, 20f, 29f, 38f, 46f, 52f, 56f, 62f, 70f, 82f, 96f, 114f)
        val rings = dStops.map { roundedPerimeter(it) }
        val segCount = rings[0].size
        val stride = segCount + 1

        for (ri in dStops.indices) {
            val d = dStops[ri]
            val ring = rings[ri]
            val baseY = when {
                d <= -1f -> -0.02f
                else -> WorldData.outerTerrainHeight(ring[0].first, ring[0].second)
            }
            for (si in 0..segCount) {
                val p = ring[si % segCount]
                var y = baseY
                // Carve river mouth gently open where river enters ocean (X in 42..82)
                if (p.first in (RIVER_MIN - 3f)..(RIVER_MAX + 3f) && abs(p.second) > GREEN_HALF - 4f) {
                    val center = (RIVER_MIN + RIVER_MAX) * 0.5f
                    val distC = abs(p.first - center) / ((RIVER_MAX - RIVER_MIN) * 0.5f + 3f)
                    val channelFactor = (1f - distC * distC).coerceIn(0f, 1f)
                    y = min(y, y - channelFactor * 2.4f)
                }
                // Compute smooth outward beach slope normal
                val prevP = ring[(si - 1 + segCount) % segCount]
                val nextP = ring[(si + 1) % segCount]
                val tx = nextP.first - prevP.first
                val tz = nextP.second - prevP.second
                val tLen = sqrt(tx * tx + tz * tz).coerceAtLeast(1e-4f)
                // Outward horizontal unit vector (CCW/CW around center)
                var ox = p.first / sqrt(p.first * p.first + p.second * p.second).coerceAtLeast(1f)
                var oz = p.second / sqrt(p.first * p.first + p.second * p.second).coerceAtLeast(1f)
                val sx = -tz / tLen; val sz = tx / tLen
                if (sx * ox + sz * oz >= 0f) { ox = sx; oz = sz } else { ox = -sx; oz = -sz }
                val slope = if (d in 0f..WorldData.BEACH_WIDTH) 0.045f else 0.06f
                m.addVert(p.first, y, p.second, ox * slope, 1f, oz * slope)
            }
        }

        for (ri in 0 until dStops.size - 1) {
            for (si in 0 until segCount) {
                val a = ri * stride + si
                val b = a + stride
                val c = b + 1
                val d = a + 1
                m.addQuad(a, b, c, d)
            }
        }
        return m.build()
    }

    /** Coastal ring boulevard at ±205m + 18 connector road strips + 2 coastal river bridges. */
    private fun buildCoastalRoads(): Pair<SimpleMesh, SimpleMesh> {
        val road = MeshAccum()
        val stripe = MeshAccum()
        val rc = WorldData.COASTAL_RING_COORD // 205f
        val rw = 10.6f
        val ry = 0.05f
        val sy = 0.075f

        fun flatStrip(x0: Float, z0: Float, x1: Float, z1: Float, yy: Float, target: MeshAccum) {
            val a = target.addVert(x0, yy, z0, 0f, 1f, 0f)
            val b = target.addVert(x1, yy, z0, 0f, 1f, 0f)
            val c = target.addVert(x1, yy, z1, 0f, 1f, 0f)
            val d = target.addVert(x0, yy, z1, 0f, 1f, 0f)
            target.addQuad(a, d, c, b)
        }

        // West & East ring segments
        flatStrip(-rc - rw * 0.5f, -rc + 18f, -rc + rw * 0.5f, rc - 18f, ry, road)
        flatStrip(rc - rw * 0.5f, -rc + 18f, rc + rw * 0.5f, rc - 18f, ry, road)
        // North & South ring segments (split around river bridge X ∈ [38..86])
        flatStrip(-rc + 18f, -rc - rw * 0.5f, 38f, -rc + rw * 0.5f, ry, road)
        flatStrip(86f, -rc - rw * 0.5f, rc - 18f, -rc + rw * 0.5f, ry, road)
        flatStrip(-rc + 18f, rc - rw * 0.5f, 38f, rc + rw * 0.5f, ry, road)
        flatStrip(86f, rc - rw * 0.5f, rc - 18f, rc + rw * 0.5f, ry, road)

        // Rounded corner road fillets (smooth arc around ±187m)
        val cr = 18f
        val corners = arrayOf(
            floatArrayOf(rc - cr, rc - cr, 0f),
            floatArrayOf(-rc + cr, rc - cr, 90f),
            floatArrayOf(-rc + cr, -rc + cr, 180f),
            floatArrayOf(rc - cr, -rc + cr, 270f)
        )
        for (c in corners) {
            val segs = 10
            val base = road.pos.size / 3
            for (s in 0..segs) {
                val a = Math.toRadians((c[2] + (90f * s / segs)).toDouble())
                val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                road.addVert(c[0] + ca * (cr - rw * 0.5f), ry, c[1] + sa * (cr - rw * 0.5f), 0f, 1f, 0f)
                road.addVert(c[0] + ca * (cr + rw * 0.5f), ry, c[1] + sa * (cr + rw * 0.5f), 0f, 1f, 0f)
            }
            for (s in 0 until segs) {
                val i0 = base + s * 2
                road.addQuad(i0, i0 + 1, i0 + 3, i0 + 2)
            }
        }

        // Extend city X roads (North & South from ±160m to ±205m)
        for (rx in WorldData.ROAD_X) {
            flatStrip(rx - rw * 0.5f, -rc, rx + rw * 0.5f, -CORE + 0.5f, ry, road)
            flatStrip(rx - rw * 0.5f, CORE - 0.5f, rx + rw * 0.5f, rc, ry, road)
            var z = -rc + 6f
            while (z < -CORE) {
                flatStrip(rx - 0.16f, z, rx + 0.16f, z + 3.8f, sy, stripe); z += 8.5f
            }
            z = CORE + 2f
            while (z < rc - 5f) {
                flatStrip(rx - 0.16f, z, rx + 0.16f, z + 3.8f, sy, stripe); z += 8.5f
            }
        }
        // Extend city Z roads (West & East from ±160m to ±205m)
        for (rz in WorldData.ROAD_Z) {
            flatStrip(-rc, rz - rw * 0.5f, -CORE + 0.5f, rz + rw * 0.5f, ry, road)
            flatStrip(CORE - 0.5f, rz - rw * 0.5f, rc, rz + rw * 0.5f, ry, road)
            var x = -rc + 6f
            while (x < -CORE) {
                flatStrip(x, rz - 0.16f, x + 3.8f, rz + 0.16f, sy, stripe); x += 8.5f
            }
            x = CORE + 2f
            while (x < rc - 5f) {
                flatStrip(x, rz - 0.16f, x + 3.8f, rz + 0.16f, sy, stripe); x += 8.5f
            }
        }

        // Dashed centerlines on coastal ring road
        var p = -rc + 22f
        while (p < rc - 24f) {
            stripe.addBox(-rc, sy, p, 0.34f, 0.02f, 4.0f)
            stripe.addBox(rc, sy, p, 0.34f, 0.02f, 4.0f)
            if (p < 36f || p > 88f) {
                stripe.addBox(p, sy, -rc, 4.0f, 0.02f, 0.34f)
                stripe.addBox(p, sy, rc, 4.0f, 0.02f, 0.34f)
            }
            p += 9.0f
        }

        // Two arched coastal river bridges at Z = ±205m over X ∈ [38..86]
        for (bz in floatArrayOf(-rc, rc)) {
            val segs = 16
            for (s in 0 until segs) {
                val t0 = s.toFloat() / segs
                val t1 = (s + 1).toFloat() / segs
                val x0 = 38f + t0 * 48f
                val x1 = 38f + t1 * 48f
                val y0 = 0.06f + sin(t0 * PI).toFloat() * 1.65f
                val y1 = 0.06f + sin(t1 * PI).toFloat() * 1.65f
                val a = road.addVert(x0, y0, bz - rw * 0.55f, 0f, 1f, 0f)
                val b = road.addVert(x1, y1, bz - rw * 0.55f, 0f, 1f, 0f)
                val c = road.addVert(x1, y1, bz + rw * 0.55f, 0f, 1f, 0f)
                val d = road.addVert(x0, y0, bz + rw * 0.55f, 0f, 1f, 0f)
                road.addQuad(a, d, c, b)
                // Side guardrails
                stripe.addBox((x0 + x1) * 0.5f, (y0 + y1) * 0.5f + 0.55f, bz - rw * 0.53f, 3.1f, 0.9f, 0.35f)
                stripe.addBox((x0 + x1) * 0.5f, (y0 + y1) * 0.5f + 0.55f, bz + rw * 0.53f, 3.1f, 0.9f, 0.35f)
            }
        }

        return Pair(road.build(), stripe.build())
    }

    /** 4 wooden ocean piers extending from the greenbelt across the golden beach into the ocean! */
    private fun buildOceanPiers(colliders: MutableList<TrunkCollider>): Pair<SimpleMesh, SimpleMesh> {
        val deck = MeshAccum()
        val rail = MeshAccum()

        fun buildPierAlongZ(px: Float, zStart: Float, zEnd: Float) {
            val zMin = min(zStart, zEnd); val zMax = max(zStart, zEnd)
            val len = zMax - zMin
            val midZ = (zMin + zMax) * 0.5f
            deck.addBox(px, 0.45f, midZ, 8.4f, 0.24f, len)
            // End viewing platform
            val tipZ = if (zEnd > 0f) zMax - 4f else zMin + 4f
            deck.addBox(px, 0.47f, tipZ, 11.4f, 0.28f, 8.4f)
            // Side railings
            rail.addBox(px - 3.95f, 1.38f, midZ, 0.18f, 0.14f, len)
            rail.addBox(px + 3.95f, 1.38f, midZ, 0.18f, 0.14f, len)
            // Pilings & railing posts
            var z = zMin + 4f
            while (z <= zMax - 2f) {
                for (dx in floatArrayOf(-3.9f, 3.9f)) {
                    rail.addBox(px + dx, 1.0f, z, 0.28f, 1.0f, 0.28f)
                    rail.addBox(px + dx, -2.5f, z, 0.46f, 6.2f, 0.46f)
                }
                z += 8f
            }
            // Add subtle end-rail bollards
            val endX = px; val endZ = if (zEnd > 0f) zMax else zMin
            colliders.add(TrunkCollider(endX - 4.8f, endZ, 0.45f))
            colliders.add(TrunkCollider(endX + 4.8f, endZ, 0.45f))
        }

        fun buildPierAlongX(pz: Float, xStart: Float, xEnd: Float) {
            val xMin = min(xStart, xEnd); val xMax = max(xStart, xEnd)
            val len = xMax - xMin
            val midX = (xMin + xMax) * 0.5f
            deck.addBox(midX, 0.45f, pz, len, 0.24f, 8.4f)
            val tipX = if (xEnd > 0f) xMax - 4f else xMin + 4f
            deck.addBox(tipX, 0.47f, pz, 8.4f, 0.28f, 11.4f)
            rail.addBox(midX, 1.38f, pz - 3.95f, len, 0.14f, 0.18f)
            rail.addBox(midX, 1.38f, pz + 3.95f, len, 0.14f, 0.18f)
            var x = xMin + 4f
            while (x <= xMax - 2f) {
                for (dz in floatArrayOf(-3.9f, 3.9f)) {
                    rail.addBox(x, 1.0f, pz + dz, 0.28f, 1.0f, 0.28f)
                    rail.addBox(x, -2.5f, pz + dz, 0.46f, 6.2f, 0.46f)
                }
                x += 8f
            }
            val endX = if (xEnd > 0f) xMax else xMin
            colliders.add(TrunkCollider(endX, pz - 4.8f, 0.45f))
            colliders.add(TrunkCollider(endX, pz + 4.8f, 0.45f))
        }

        buildPierAlongZ(-30f, 228f, 310f)    // South Pier
        buildPierAlongZ(-30f, -228f, -310f)  // North Pier
        buildPierAlongX(0f, -228f, -310f)    // West Pier
        buildPierAlongX(0f, 228f, 310f)      // East Pier

        return Pair(deck.build(), rail.build())
    }

    /** Endless animated ocean sheet surrounding all 4 sides from beach waterline out to ±1400m. */
    private fun buildSurroundingOcean(): SimpleMesh {
        val m = MeshAccum()
        val y = WorldData.WATER_LEVEL
        val innerEdge = 225f
        val far = WorldData.OCEAN_EXTENT // 1400f

        fun addGridPatch(x0: Float, z0: Float, x1: Float, z1: Float, nx: Int, nz: Int) {
            val base = m.pos.size / 3
            for (iz in 0..nz) {
                val z = z0 + (z1 - z0) * (iz.toFloat() / nz)
                for (ix in 0..nx) {
                    val x = x0 + (x1 - x0) * (ix.toFloat() / nx)
                    m.addVert(x, y, z, 0f, 1f, 0f)
                }
            }
            val stride = nx + 1
            for (iz in 0 until nz) {
                for (ix in 0 until nx) {
                    val a = base + iz * stride + ix
                    val b = a + stride
                    m.addQuad(a, b, b + 1, a + 1)
                }
            }
        }

        // Dense inner shoreline waves surrounding all 4 edges (225m -> 380m) + broad outer ocean (380m -> 1400m)
        val mid = 380f
        // North
        addGridPatch(-mid, -mid, mid, -innerEdge, 28, 12)
        addGridPatch(-far, -far, far, -mid, 14, 8)
        // South
        addGridPatch(-mid, innerEdge, mid, mid, 28, 12)
        addGridPatch(-far, mid, far, far, 14, 8)
        // West
        addGridPatch(-mid, -innerEdge, -innerEdge, innerEdge, 12, 24)
        addGridPatch(-far, -mid, -mid, mid, 8, 12)
        // East
        addGridPatch(innerEdge, -innerEdge, mid, innerEdge, 12, 24)
        addGridPatch(mid, -mid, far, mid, 8, 12)

        // Seamless river mouth extension strips from ±160m out to ±225m (never overlapping inner GLB river [-160,160] or outer ocean)
        addGridPatch(RIVER_MIN, CORE, RIVER_MAX, innerEdge, 4, 8)
        addGridPatch(RIVER_MIN, -innerEdge, RIVER_MAX, -CORE, 4, 8)

        return m.build()
    }

    /** Places palm trees, coastal park trees, beach umbrellas, lifeguard watchtowers & corner boulders. */
    private fun populateBeachesAndGreenbelt(
        palmTrunk: MeshAccum, palmFrond: MeshAccum,
        parkTrunk: MeshAccum, parkLeaf: MeshAccum,
        umbRed: MeshAccum, umbBlue: MeshAccum, umbPole: MeshAccum,
        lifeguard: MeshAccum, rocks: MeshAccum,
        colliders: MutableList<TrunkCollider>
    ) {
        val rng = Random(7788)

        fun isNearPierOrRiver(x: Float, z: Float, pad: Float = 10f): Boolean {
            if (x in (RIVER_MIN - pad)..(RIVER_MAX + pad)) return true
            if (abs(x - (-30f)) < pad + 5f && abs(z) > 218f) return true
            if (abs(z) < pad + 5f && abs(x) > 218f) return true
            return false
        }

        fun addPalm(px: Float, pz: Float, scale: Float, leanAngle: Float) {
            val groundY = WorldData.outerTerrainHeight(px, pz)
            val lx = cos(leanAngle); val lz = sin(leanAngle)
            val segs = 6
            val h = 7.4f * scale
            val lean = 1.55f * scale
            var cx = px; var cy = groundY - 0.15f; var cz = pz
            var rPrev = 0.34f * scale
            for (s in 1..segs) {
                val t = s.toFloat() / segs
                val nx = px + lx * lean * t * t
                val ny = groundY + h * t
                val nz = pz + lz * lean * t * t
                val rNext = (0.34f - t * 0.17f) * scale
                palmTrunk.addTaperedSeg(cx, cy, cz, rPrev, nx, ny, nz, rNext, 6)
                cx = nx; cy = ny; cz = nz; rPrev = rNext
            }
            // 7 arched drooping palm frond blades radiating from crown
            val fronds = 7
            val baseYaw = rng.nextFloat() * 2f * PI.toFloat()
            for (f in 0 until fronds) {
                val fa = baseYaw + (f.toFloat() / fronds) * 2f * PI.toFloat() + (rng.nextFloat() - 0.5f) * 0.25f
                val fx = cos(fa); val fz = sin(fa)
                val sx = -fz; val sz = fx
                val fLen = (3.4f + rng.nextFloat() * 0.7f) * scale
                val fW = 0.52f * scale
                val p0l = palmFrond.addVert(cx - sx * fW * 0.35f, cy, cz - sz * fW * 0.35f, fx * 0.2f, 1f, fz * 0.2f)
                val p0r = palmFrond.addVert(cx + sx * fW * 0.35f, cy, cz + sz * fW * 0.35f, fx * 0.2f, 1f, fz * 0.2f)
                val m1x = cx + fx * fLen * 0.52f; val m1y = cy + 0.55f * scale; val m1z = cz + fz * fLen * 0.52f
                val p1l = palmFrond.addVert(m1x - sx * fW, m1y, m1z - sz * fW, fx * 0.35f, 0.9f, fz * 0.35f)
                val p1r = palmFrond.addVert(m1x + sx * fW, m1y, m1z + sz * fW, fx * 0.35f, 0.9f, fz * 0.35f)
                val tipX = cx + fx * fLen; val tipY = cy - 1.15f * scale; val tipZ = cz + fz * fLen
                val tip = palmFrond.addVert(tipX, tipY, tipZ, fx * 0.7f, 0.4f, fz * 0.7f)
                palmFrond.addQuad(p0l, p0r, p1r, p1l)
                palmFrond.addTri(p1l, p1r, tip)
            }
            colliders.add(TrunkCollider(px, pz, 0.48f))
        }

        // Line all 4 golden sandy beaches & rounded coves with swaying coconut palms
        val palmRing = roundedPerimeter(d = 12f, edgeSteps = 12, arcSteps = 6)
        for (i in palmRing.indices) {
            if (i % 2 != 0 && rng.nextFloat() < 0.45f) continue
            val p = palmRing[i]
            if (isNearPierOrRiver(p.first, p.second, 10f)) continue
            val sc = 0.85f + rng.nextFloat() * 0.45f
            val leanAngle = kotlin.math.atan2(p.second, p.first) + (rng.nextFloat() - 0.5f) * 0.7f
            addPalm(p.first + (rng.nextFloat() - 0.5f) * 3f, p.second + (rng.nextFloat() - 0.5f) * 3f, sc, leanAngle)
        }

        // Add lush coastal greenbelt broad-leaf trees neatly inside 168..224m (avoiding coastal road ±205m & connectors)
        fun isNearRoad(x: Float, z: Float): Boolean {
            if (abs(abs(x) - WorldData.COASTAL_RING_COORD) < 9.5f) return true
            if (abs(abs(z) - WorldData.COASTAL_RING_COORD) < 9.5f) return true
            for (rx in WorldData.ROAD_X) if (abs(x - rx) < 8.5f && abs(z) < 210f) return true
            for (rz in WorldData.ROAD_Z) if (abs(z - rz) < 8.5f && abs(x) < 210f) return true
            return false
        }

        val greenPts = roundedPerimeter(d = -10f, edgeSteps = 16, arcSteps = 7) +
            roundedPerimeter(d = -52f, edgeSteps = 16, arcSteps = 7)
        for (p in greenPts) {
            val x = p.first + (rng.nextFloat() - 0.5f) * 4f
            val z = p.second + (rng.nextFloat() - 0.5f) * 4f
            if (abs(x) < CORE + 4f && abs(z) < CORE + 4f) continue
            if (isNearRoad(x, z) || isNearPierOrRiver(x, z, 8f)) continue
            if (WorldData.beachDistance(x, z) > -4f) continue
            val h = 4.0f + rng.nextFloat() * 1.4f
            val r = 2.4f + rng.nextFloat() * 0.8f
            parkTrunk.addTaperedSeg(x, -0.1f, z, 0.34f, x, h, z, 0.22f, 6)
            parkLeaf.addCanopyPuff(x, h + 1.0f, z, r, r * 0.85f, r)
            parkLeaf.addCanopyPuff(x + r * 0.48f, h + 0.35f, z + r * 0.3f, r * 0.72f, r * 0.65f, r * 0.72f, 4, 7)
            parkLeaf.addCanopyPuff(x - r * 0.45f, h + 0.45f, z - r * 0.32f, r * 0.68f, r * 0.62f, r * 0.68f, 4, 7)
            colliders.add(TrunkCollider(x, z, 0.46f))
        }

        // Colorful Beach Umbrellas along the dry/mid sand (d = 22m..34m)
        val umbRing = roundedPerimeter(d = 26f, edgeSteps = 10, arcSteps = 4)
        for (i in umbRing.indices) {
            if (i % 2 == 0) continue
            val p = umbRing[i]
            if (isNearPierOrRiver(p.first, p.second, 12f)) continue
            val gy = WorldData.outerTerrainHeight(p.first, p.second)
            val ux = p.first; val uz = p.second
            umbPole.addTaperedSeg(ux, gy - 0.1f, uz, 0.06f, ux, gy + 2.45f, uz, 0.06f, 5)
            val target = if (i % 4 == 1) umbRed else umbBlue
            val apex = target.addVert(ux, gy + 2.95f, uz, 0f, 1f, 0f)
            val segs = 8
            val ur = 2.05f
            val baseIdx = target.pos.size / 3
            for (s in 0..segs) {
                val a = (s.toFloat() / segs) * 2f * PI.toFloat()
                val ca = cos(a); val sa = sin(a)
                target.addVert(ux + ca * ur, gy + 2.15f, uz + sa * ur, ca * 0.4f, 0.92f, sa * 0.4f)
            }
            for (s in 0 until segs) target.addTri(apex, baseIdx + s + 1, baseIdx + s)
        }

        // 4 Wooden Lifeguard Watchtowers (one overlooking each beach!)
        val towers = arrayOf(
            Pair(-72f, 255f),  // South Beach
            Pair(-72f, -255f), // North Beach
            Pair(-255f, 48f),  // West Beach
            Pair(255f, 48f)    // East Beach
        )
        for (t in towers) {
            val gy = WorldData.outerTerrainHeight(t.first, t.second)
            val tx = t.first; val tz = t.second
            // 4 stilts
            for (dx in floatArrayOf(-1.35f, 1.35f)) {
                for (dz in floatArrayOf(-1.35f, 1.35f)) {
                    lifeguard.addBox(tx + dx, gy + 1.5f, tz + dz, 0.24f, 3.4f, 0.24f)
                }
            }
            // Deck, cabin walls & angled roof
            lifeguard.addBox(tx, gy + 3.2f, tz, 3.6f, 0.22f, 3.6f)
            lifeguard.addBox(tx, gy + 4.35f, tz, 2.5f, 2.1f, 2.5f)
            lifeguard.addBox(tx, gy + 5.55f, tz, 3.5f, 0.25f, 3.5f)
            colliders.add(TrunkCollider(tx, tz, 2.1f))
        }

        // Coastal rocky boulders near the 4 rounded beach corners
        val boulderSpots = arrayOf(
            Pair(218f, 218f), Pair(-218f, 218f), Pair(-218f, -218f), Pair(218f, -218f),
            Pair(234f, 198f), Pair(-234f, 198f), Pair(-234f, -198f), Pair(234f, -198f),
            Pair(198f, 234f), Pair(-198f, 234f), Pair(-198f, -234f), Pair(198f, -234f)
        )
        for (b in boulderSpots) {
            val gy = WorldData.outerTerrainHeight(b.first, b.second)
            val sx = 3.2f + rng.nextFloat() * 3.0f
            val sy = 1.6f + rng.nextFloat() * 1.4f
            val sz = 3.0f + rng.nextFloat() * 2.8f
            rocks.addCanopyPuff(b.first, gy + sy * 0.2f, b.second, sx, sy, sz, 4, 6)
            colliders.add(TrunkCollider(b.first, b.second, max(sx, sz) * 0.72f))
        }
    }
}
