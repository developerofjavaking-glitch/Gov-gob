package com.example.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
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
    val bridgeStructMesh: SimpleMesh,
    val bridgeArchMesh: SimpleMesh,
    val civicStepsMesh: SimpleMesh,
    val pierDeckMesh: SimpleMesh,
    val pierRailMesh: SimpleMesh,
    val pierLampMesh: SimpleMesh,
    val lighthouseBodyMesh: SimpleMesh,
    val lighthouseAccentMesh: SimpleMesh,
    val lighthouseBeaconMesh: SimpleMesh,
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

    /** Adds a sloped deck/ramp block between (x0, y0) and (x1, y1) centered on zCenter with thickness thickY. */
    fun addSlopeX(x0: Float, y0: Float, x1: Float, y1: Float, zCenter: Float, zWidth: Float, thickY: Float) {
        val hz = zWidth * 0.5f
        val z0 = zCenter - hz; val z1 = zCenter + hz
        val dx = x1 - x0; val dy = y1 - y0
        val nLen = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
        val nx = -dy / nLen; val ny = dx / nLen
        // Top surface
        val t00 = addVert(x0, y0, z0, nx, ny, 0f)
        val t10 = addVert(x1, y1, z0, nx, ny, 0f)
        val t11 = addVert(x1, y1, z1, nx, ny, 0f)
        val t01 = addVert(x0, y0, z1, nx, ny, 0f)
        addQuad(t00, t01, t11, t10)
        // Side faces descending to y - thickY
        val b00 = addVert(x0, y0 - thickY, z0, 0f, 0f, -1f)
        val b10 = addVert(x1, y1 - thickY, z0, 0f, 0f, -1f)
        val s00 = addVert(x0, y0, z0, 0f, 0f, -1f)
        val s10 = addVert(x1, y1, z0, 0f, 0f, -1f)
        addQuad(s00, s10, b10, b00)

        val b01 = addVert(x0, y0 - thickY, z1, 0f, 0f, 1f)
        val b11 = addVert(x1, y1 - thickY, z1, 0f, 0f, 1f)
        val s01 = addVert(x0, y0, z1, 0f, 0f, 1f)
        val s11 = addVert(x1, y1, z1, 0f, 0f, 1f)
        addQuad(s11, s01, b01, b11)
    }

    /** Adds a sloped deck/ramp block between (z0, y0) and (z1, y1) centered on xCenter with thickness thickY. */
    fun addSlopeZ(z0: Float, y0: Float, z1: Float, y1: Float, xCenter: Float, xWidth: Float, thickY: Float) {
        val hx = xWidth * 0.5f
        val x0 = xCenter - hx; val x1 = xCenter + hx
        val dz = z1 - z0; val dy = y1 - y0
        val nLen = sqrt(dz * dz + dy * dy).coerceAtLeast(1e-4f)
        val nz = -dy / nLen; val ny = dz / nLen
        val t00 = addVert(x0, y0, z0, 0f, ny, nz)
        val t10 = addVert(x1, y0, z0, 0f, ny, nz)
        val t11 = addVert(x1, y1, z1, 0f, ny, nz)
        val t01 = addVert(x0, y1, z1, 0f, ny, nz)
        addQuad(t00, t01, t11, t10)

        val b00 = addVert(x0, y0 - thickY, z0, -1f, 0f, 0f)
        val b01 = addVert(x0, y1 - thickY, z1, -1f, 0f, 0f)
        val s00 = addVert(x0, y0, z0, -1f, 0f, 0f)
        val s01 = addVert(x0, y1, z1, -1f, 0f, 0f)
        addQuad(s01, s00, b00, b01)

        val b10 = addVert(x1, y0 - thickY, z0, 1f, 0f, 0f)
        val b11 = addVert(x1, y1 - thickY, z1, 1f, 0f, 0f)
        val s10 = addVert(x1, y0, z0, 1f, 0f, 0f)
        val s11 = addVert(x1, y1, z1, 1f, 0f, 0f)
        addQuad(s10, s11, b11, b10)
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
 * Redesigned gap-free coastal island, sandy beaches, ocean piers, bridge ramps & lighthouse:
 * - Zero void holes along the ±160m city border or river banks (X = 42.0..82.0)
 * - Smooth rounded-square greenbelt trimmed exactly to the inner beach curve (d = 0)
 * - Full-width 13.0m coastal ring boulevard & flush city road connectors
 * - Smooth concrete approach ramps on all 5 GLB city bridges (fixing the 1.78m vertical step wall!)
 * - Redesigned solid arched coastal river bridges with piers, concrete parapets & steel arch ribs
 * - Grand marble entrance stairs leading up to Civic Hall Plaza (Y = 1.40m)
 * - 4 wooden ocean piers with smooth entrance ramps, enclosed end railings, benches & glowing lanterns
 * - Northeast coastal headland Lighthouse landmark with pulsing warm beacon
 */
object IslandBuilder {

    private const val CORE = WorldData.CITY_CORE_HALF           // 160f
    private const val GREEN_HALF = WorldData.ISLAND_GREEN_HALF  // 232f
    private const val CORNER_R = WorldData.ISLAND_CORNER_RADIUS // 56f
    private const val INNER = GREEN_HALF - CORNER_R             // 176f
    private const val RIVER_MIN = WorldData.RIVER_MIN_X         // 42f
    private const val RIVER_MAX = WorldData.RIVER_MAX_X         // 82f
    private const val RW = WorldData.ROAD_WIDTH                 // 13.0f
    private const val RHW = WorldData.ROAD_HALF_WIDTH           // 6.5f

    fun build(): IslandWorldData {
        val colliders = mutableListOf<TrunkCollider>()

        val outerLand = buildOuterGreenbelt()
        val riverbank = buildRiverbankExtensions()
        val beachSand = buildBeachAndSeabedRing()
        val (coastalRoad, coastalStripe, bridgeStruct, bridgeArch) = buildCoastalRoadsAndBridges()
        val civicSteps = buildCivicHallSteps()
        val (pierDeck, pierRail, pierLamp) = buildOceanPiers(colliders)
        val (lhBody, lhAccent, lhBeacon) = buildCoastalLighthouse(colliders)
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
            bridgeStructMesh = bridgeStruct,
            bridgeArchMesh = bridgeArch,
            civicStepsMesh = civicSteps,
            pierDeckMesh = pierDeck,
            pierRailMesh = pierRail,
            pierLampMesh = pierLamp,
            lighthouseBodyMesh = lhBody,
            lighthouseAccentMesh = lhAccent,
            lighthouseBeaconMesh = lhBeacon,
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
    private fun roundedPerimeter(d: Float, edgeSteps: Int = 28, arcSteps: Int = 16): List<Pair<Float, Float>> {
        val r = (CORNER_R + d).coerceAtLeast(4f)
        val pts = ArrayList<Pair<Float, Float>>(4 * (edgeSteps + arcSteps))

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

    /**
     * Completely gap-free greenbelt covering the exact region between the square city core (±160m)
     * and the rounded-square beach inner edge (d = 0), strictly clipped outside the river channel (42..82).
     */
    private fun buildOuterGreenbelt(): SimpleMesh {
        val m = MeshAccum()
        val y = -0.004f // Flush just below GLB road/sidewalk (0.0..0.06), zero z-fighting

        fun addRect(x0: Float, z0: Float, x1: Float, z1: Float) {
            if (x1 <= x0 || z1 <= z0) return
            val a = m.addVert(x0, y, z0, 0f, 1f, 0f)
            val b = m.addVert(x1, y, z0, 0f, 1f, 0f)
            val c = m.addVert(x1, y, z1, 0f, 1f, 0f)
            val d = m.addVert(x0, y, z1, 0f, 1f, 0f)
            m.addQuad(a, d, c, b)
        }

        // 4 seamless straight apron bands (zero void gap anywhere along ±160m!)
        // West apron (X = -232..-160, Z = -176..176)
        addRect(-GREEN_HALF, -INNER, -CORE + 0.5f, INNER)
        // East apron (X = 160..232, Z = -176..176)
        addRect(CORE - 0.5f, -INNER, GREEN_HALF, INNER)
        // North apron split cleanly around river X ∈ [42.0, 82.0]
        addRect(-INNER, -GREEN_HALF, RIVER_MIN + 0.3f, -CORE + 0.5f)
        addRect(RIVER_MAX - 0.3f, -GREEN_HALF, INNER, -CORE + 0.5f)
        // South apron split cleanly around river X ∈ [42.0, 82.0]
        addRect(-INNER, CORE - 0.5f, RIVER_MIN + 0.3f, GREEN_HALF)
        addRect(RIVER_MAX - 0.3f, CORE - 0.5f, INNER, GREEN_HALF)

        // Exact rounded-square corner fans bridging (±160, ±160) cleanly out to the curved beach arc (r = 56 around ±176)
        fun addCornerQuadrant(sx: Float, sz: Float, startDeg: Float) {
            val cx = sx * INNER
            val cz = sz * INNER
            val pivotX = sx * (CORE - 0.5f)
            val pivotZ = sz * (CORE - 0.5f)
            // Small connector square filling [159.5..176] x [159.5..176]
            val qx0 = min(pivotX, cx); val qx1 = max(pivotX, cx)
            val qz0 = min(pivotZ, cz); val qz1 = max(pivotZ, cz)
            addRect(qx0, qz0, qx1, qz1)

            // Smooth rounded fan from corner center (±176, ±176) with radius CORNER_R
            val segs = 16
            val centerIdx = m.addVert(cx, y, cz, 0f, 1f, 0f)
            val ringIdx = IntArray(segs + 1)
            for (s in 0..segs) {
                val a = Math.toRadians((startDeg + 90f * s / segs).toDouble())
                val px = cx + (cos(a) * CORNER_R).toFloat()
                val pz = cz + (sin(a) * CORNER_R).toFloat()
                ringIdx[s] = m.addVert(px, y, pz, 0f, 1f, 0f)
            }
            for (s in 0 until segs) {
                m.addTri(centerIdx, ringIdx[s + 1], ringIdx[s])
            }
        }
        addCornerQuadrant(1f, 1f, 0f)     // SE (+X, +Z)
        addCornerQuadrant(-1f, 1f, 90f)   // SW (-X, +Z)
        addCornerQuadrant(-1f, -1f, 180f) // NW (-X, -Z)
        addCornerQuadrant(1f, -1f, 270f)  // NE (+X, -Z)

        // Ensure zero hairline gap right along ±160m North/South riverfront apron corners
        addRect(-INNER, -INNER, -CORE + 0.5f, -CORE + 0.5f)
        addRect(-INNER, CORE - 0.5f, -CORE + 0.5f, INNER)
        addRect(CORE - 0.5f, -INNER, INNER, -CORE + 0.5f)
        addRect(CORE - 0.5f, CORE - 0.5f, INNER, INNER)

        return m.build()
    }

    /** Extends the river concrete embankments flush with GLB banks (top Y = +0.60m, bottom Y = -3.0m) + seawall caps. */
    private fun buildRiverbankExtensions(): SimpleMesh {
        val m = MeshAccum()
        fun addWallPair(z0: Float, z1: Float) {
            val zMid = (z0 + z1) * 0.5f
            val zLen = abs(z1 - z0)
            // Exact match to GLB RiverAndWater Concrete (X=41.8..43.2 & 80.8..82.2, Y=-3.0..0.60)
            m.addBox(42.5f, -1.20f, zMid, 1.4f, 3.60f, zLen)
            m.addBox(81.5f, -1.20f, zMid, 1.4f, 3.60f, zLen)
            // Slightly flared concrete capstone coping along top promenade edge
            m.addBox(42.3f, 0.64f, zMid, 1.9f, 0.14f, zLen)
            m.addBox(81.7f, 0.64f, zMid, 1.9f, 0.14f, zLen)
        }
        addWallPair(CORE, GREEN_HALF + 2f)
        addWallPair(-GREEN_HALF - 2f, -CORE)

        // River-mouth seawall wing walls tapering gently into the beach
        for (signZ in floatArrayOf(-1f, 1f)) {
            val endZ = signZ * (GREEN_HALF + 2f)
            m.addBox(41.2f, -0.8f, endZ + signZ * 4f, 2.2f, 2.4f, 8.5f)
            m.addBox(82.8f, -0.8f, endZ + signZ * 4f, 2.2f, 2.4f, 8.5f)
        }
        return m.build()
    }

    /** Smooth rounded-square golden sandy beach sloping per-vertex down from Y=0.0 -> waterline -1.25m -> seabed -5.0m. */
    private fun buildBeachAndSeabedRing(): SimpleMesh {
        val m = MeshAccum()
        val dStops = floatArrayOf(-1.2f, 0f, 5f, 12f, 20f, 29f, 38f, 46f, 52f, 56f, 62f, 70f, 82f, 96f, 114f)
        val rings = dStops.map { roundedPerimeter(it) }
        val segCount = rings[0].size
        val stride = segCount + 1

        for (ri in dStops.indices) {
            val d = dStops[ri]
            val ring = rings[ri]
            for (si in 0..segCount) {
                val p = ring[si % segCount]
                var y = if (d <= 0f) -0.015f else WorldData.outerTerrainHeight(p.first, p.second)
                // Carve river mouth smoothly into the ocean where river exits (X in 41..83)
                if (p.first in (RIVER_MIN - 2.5f)..(RIVER_MAX + 2.5f) && abs(p.second) > GREEN_HALF - 2.5f) {
                    val center = (RIVER_MIN + RIVER_MAX) * 0.5f
                    val distC = abs(p.first - center) / ((RIVER_MAX - RIVER_MIN) * 0.5f + 2.5f)
                    val channelFactor = (1f - distC * distC).coerceIn(0f, 1f)
                    y = min(y, y - channelFactor * 2.55f)
                }
                val prevP = ring[(si - 1 + segCount) % segCount]
                val nextP = ring[(si + 1) % segCount]
                val tx = nextP.first - prevP.first
                val tz = nextP.second - prevP.second
                val tLen = sqrt(tx * tx + tz * tz).coerceAtLeast(1e-4f)
                val pLen = sqrt(p.first * p.first + p.second * p.second).coerceAtLeast(1f)
                var ox = p.first / pLen; var oz = p.second / pLen
                val sx = -tz / tLen; val sz = tx / tLen
                if (sx * ox + sz * oz >= 0f) { ox = sx; oz = sz } else { ox = -sx; oz = -sz }
                val slope = if (d in 0f..WorldData.BEACH_WIDTH) 0.048f else 0.06f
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

    private data class RoadBridgeBundle(
        val asphalt: SimpleMesh,
        val stripe: SimpleMesh,
        val bridgeStruct: SimpleMesh,
        val bridgeArch: SimpleMesh
    )

    /**
     * Full-width 13.0m coastal ring boulevard & city road extensions (matching GLB RoadH/RoadV flush),
     * smooth concrete approach ramps for ALL 5 GLB city river bridges,
     * and redesigned solid arched coastal river bridges with piers, white concrete parapets & arch ribs!
     */
    private fun buildCoastalRoadsAndBridges(): RoadBridgeBundle {
        val road = MeshAccum()
        val stripe = MeshAccum()
        val struct = MeshAccum()
        val arch = MeshAccum()

        val rc = WorldData.COASTAL_RING_COORD // 205f
        val ry = 0.05f
        val sy = 0.072f
        val curbY = 0.14f

        fun flatStrip(x0: Float, z0: Float, x1: Float, z1: Float, yy: Float, target: MeshAccum) {
            val a = target.addVert(x0, yy, z0, 0f, 1f, 0f)
            val b = target.addVert(x1, yy, z0, 0f, 1f, 0f)
            val c = target.addVert(x1, yy, z1, 0f, 1f, 0f)
            val d = target.addVert(x0, yy, z1, 0f, 1f, 0f)
            target.addQuad(a, d, c, b)
        }

        // West & East ring boulevard (exact 13.0m width)
        flatStrip(-rc - RHW, -rc + 18f, -rc + RHW, rc - 18f, ry, road)
        flatStrip(rc - RHW, -rc + 18f, rc + RHW, rc - 18f, ry, road)
        // North & South ring boulevard (split cleanly around coastal bridges X ∈ [38..86])
        flatStrip(-rc + 18f, -rc - RHW, 38f, -rc + RHW, ry, road)
        flatStrip(86f, -rc - RHW, rc - 18f, -rc + RHW, ry, road)
        flatStrip(-rc + 18f, rc - RHW, 38f, rc + RHW, ry, road)
        flatStrip(86f, rc - RHW, rc - 18f, rc + RHW, ry, road)

        // Coastal sidewalk curbs flanking the ring road outside
        struct.addBox(-rc - RHW - 0.9f, curbY * 0.5f, 0f, 1.8f, curbY, (rc - 18f) * 2f)
        struct.addBox(rc + RHW + 0.9f, curbY * 0.5f, 0f, 1.8f, curbY, (rc - 18f) * 2f)
        for (bz in floatArrayOf(-rc, rc)) {
            val outerSign = if (bz > 0f) 1f else -1f
            struct.addBox((-rc + 18f + 38f) * 0.5f, curbY * 0.5f, bz + outerSign * (RHW + 0.9f), 38f - (-rc + 18f), curbY, 1.8f)
            struct.addBox((86f + rc - 18f) * 0.5f, curbY * 0.5f, bz + outerSign * (RHW + 0.9f), (rc - 18f) - 86f, curbY, 1.8f)
        }

        // Smooth rounded corner road fillets (exact 13.0m wide)
        val cr = 18f
        val corners = arrayOf(
            floatArrayOf(rc - cr, rc - cr, 0f),
            floatArrayOf(-rc + cr, rc - cr, 90f),
            floatArrayOf(-rc + cr, -rc + cr, 180f),
            floatArrayOf(rc - cr, -rc + cr, 270f)
        )
        for (c in corners) {
            val segs = 12
            val base = road.pos.size / 3
            for (s in 0..segs) {
                val a = Math.toRadians((c[2] + (90f * s / segs)).toDouble())
                val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                road.addVert(c[0] + ca * (cr - RHW), ry, c[1] + sa * (cr - RHW), 0f, 1f, 0f)
                road.addVert(c[0] + ca * (cr + RHW), ry, c[1] + sa * (cr + RHW), 0f, 1f, 0f)
            }
            for (s in 0 until segs) {
                val i0 = base + s * 2
                road.addQuad(i0, i0 + 1, i0 + 3, i0 + 2)
            }
        }

        // Extend city X roads flush at 13.0m width (North & South from ±160m to ±205m)
        for (rx in WorldData.ROAD_X) {
            flatStrip(rx - RHW, -rc, rx + RHW, -CORE + 0.5f, ry, road)
            flatStrip(rx - RHW, CORE - 0.5f, rx + RHW, rc, ry, road)
            var z = -rc + 8f
            while (z < -CORE - 2f) {
                flatStrip(rx - 0.16f, z, rx + 0.16f, z + 3.8f, sy, stripe); z += 8.5f
            }
            z = CORE + 2f
            while (z < rc - 8f) {
                flatStrip(rx - 0.16f, z, rx + 0.16f, z + 3.8f, sy, stripe); z += 8.5f
            }
        }
        // Extend city Z roads flush at 13.0m width (West & East from ±160m to ±205m)
        for (rz in WorldData.ROAD_Z) {
            flatStrip(-rc, rz - RHW, -CORE + 0.5f, rz + RHW, ry, road)
            flatStrip(CORE - 0.5f, rz - RHW, rc, rz + RHW, ry, road)
            var x = -rc + 8f
            while (x < -CORE - 2f) {
                flatStrip(x, rz - 0.16f, x + 3.8f, rz + 0.16f, sy, stripe); x += 8.5f
            }
            x = CORE + 2f
            while (x < rc - 8f) {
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

        // Smooth concrete approach ramps for ALL 5 GLB city river bridges!
        // Fixes the 1.78m vertical step cliff at X = 35 and X = 89!
        for (rz in WorldData.ROAD_Z) {
            val rampSegs = 8
            for (s in 0 until rampSegs) {
                val t0 = s.toFloat() / rampSegs; val t1 = (s + 1).toFloat() / rampSegs
                val s0 = t0 * t0 * (3f - 2f * t0); val s1 = t1 * t1 * (3f - 2f * t1)
                val y0 = 0.04f + s0 * 1.78f; val y1 = 0.04f + s1 * 1.78f
                // West approach (X = 24 -> 35)
                val wx0 = 24f + t0 * 11f; val wx1 = 24f + t1 * 11f
                road.addSlopeX(wx0, y0, wx1, y1, rz, RW, 0.65f)
                // Side parapet curbs along West ramp
                struct.addBox((wx0 + wx1) * 0.5f, (y0 + y1) * 0.5f + 0.38f, rz - RHW - 0.15f, 1.5f, 0.78f, 0.45f)
                struct.addBox((wx0 + wx1) * 0.5f, (y0 + y1) * 0.5f + 0.38f, rz + RHW + 0.15f, 1.5f, 0.78f, 0.45f)
                // East approach (X = 100 -> 89)
                val ex0 = 89f + t0 * 11f; val ex1 = 89f + t1 * 11f
                val ey0 = 1.82f - s0 * 1.78f; val ey1 = 1.82f - s1 * 1.78f
                road.addSlopeX(ex0, ey0, ex1, ey1, rz, RW, 0.65f)
                struct.addBox((ex0 + ex1) * 0.5f, (ey0 + ey1) * 0.5f + 0.38f, rz - RHW - 0.15f, 1.5f, 0.78f, 0.45f)
                struct.addBox((ex0 + ex1) * 0.5f, (ey0 + ey1) * 0.5f + 0.38f, rz + RHW + 0.15f, 1.5f, 0.78f, 0.45f)
            }
            // Centerline dashed markings climbing each ramp
            stripe.addBox(27.5f, 0.52f, rz, 2.2f, 0.04f, 0.30f)
            stripe.addBox(32.5f, 1.48f, rz, 2.2f, 0.04f, 0.30f)
            stripe.addBox(91.5f, 1.48f, rz, 2.2f, 0.04f, 0.30f)
            stripe.addBox(96.5f, 0.52f, rz, 2.2f, 0.04f, 0.30f)
        }

        // Redesigned solid arched coastal ring road river bridges at Z = ±205m over X ∈ [38..86]
        for (bz in floatArrayOf(-rc, rc)) {
            val segs = 18
            for (s in 0 until segs) {
                val t0 = s.toFloat() / segs; val t1 = (s + 1).toFloat() / segs
                val x0 = 38f + t0 * 48f; val x1 = 38f + t1 * 48f
                val xm = (x0 + x1) * 0.5f
                val y0 = 0.05f + sin(t0 * PI).toFloat() * 1.72f
                val y1 = 0.05f + sin(t1 * PI).toFloat() * 1.72f
                val ym = (y0 + y1) * 0.5f
                // Solid thick roadbed deck
                road.addSlopeX(x0, y0, x1, y1, bz, RW, 0.90f)
                // White concrete side parapet guardrails (NOT yellow stripe mesh!)
                struct.addBox(xm, ym + 0.50f, bz - RHW - 0.15f, (x1 - x0) + 0.18f, 1.05f, 0.55f)
                struct.addBox(xm, ym + 0.50f, bz + RHW + 0.15f, (x1 - x0) + 0.18f, 1.05f, 0.55f)
                // Road centerline stripe hugging the arch
                if (s % 2 == 0) {
                    stripe.addBox(xm, ym + 0.04f, bz, (x1 - x0) * 0.72f, 0.03f, 0.32f)
                }
                // Graceful overhead steel arch ribs framing each coastal bridge
                val ay0 = y0 + 0.8f + sin(t0 * PI).toFloat() * 6.8f
                val ay1 = y1 + 0.8f + sin(t1 * PI).toFloat() * 6.8f
                arch.addBox(xm, (ay0 + ay1) * 0.5f, bz - RHW - 0.15f, (x1 - x0) + 0.2f, 0.58f, 0.55f)
                arch.addBox(xm, (ay0 + ay1) * 0.5f, bz + RHW + 0.15f, (x1 - x0) + 0.2f, 0.58f, 0.55f)
                if (s % 2 == 1) {
                    val colH = max(0.5f, (ay0 + ay1) * 0.5f - ym)
                    arch.addBox(xm, ym + colH * 0.5f, bz - RHW - 0.15f, 0.22f, colH, 0.22f)
                    arch.addBox(xm, ym + colH * 0.5f, bz + RHW + 0.15f, 0.22f, colH, 0.22f)
                }
            }
            // Twin solid concrete river support piers under deck & heavy bank abutments
            for (px in floatArrayOf(50f, 74f)) {
                struct.addBox(px, -1.6f, bz - 4.2f, 2.2f, 4.4f, 2.2f)
                struct.addBox(px, -1.6f, bz + 4.2f, 2.2f, 4.4f, 2.2f)
            }
            struct.addBox(40.5f, -0.9f, bz, 3.6f, 2.8f, RW + 1.4f)
            struct.addBox(83.5f, -0.9f, bz, 3.6f, 2.8f, RW + 1.4f)
        }

        return RoadBridgeBundle(road.build(), stripe.build(), struct.build(), arch.build())
    }

    /** Grand marble steps climbing cleanly up to Civic Hall Plaza (X=83..117, Z=-44..-16, Y=1.40m). */
    private fun buildCivicHallSteps(): SimpleMesh {
        val m = MeshAccum()
        val steps = 7
        // South wide entrance staircase (Z = -11.2 -> -16.2, X = 92..108)
        for (i in 0 until steps) {
            val h = ((i + 1).toFloat() / steps) * 1.40f
            val depth = 5.0f / steps
            val zCenter = -11.2f - (i + 0.5f) * depth
            m.addBox(100f, h * 0.5f, zCenter, 16.0f, h, depth + 0.08f)
        }
        // West plaza staircase (X = 78.2 -> 83.2, Z = -36..-24)
        for (i in 0 until steps) {
            val h = ((i + 1).toFloat() / steps) * 1.40f
            val depth = 5.0f / steps
            val xCenter = 78.2f + (i + 0.5f) * depth
            m.addBox(xCenter, h * 0.5f, -30f, depth + 0.08f, h, 12.0f)
        }
        return m.build()
    }

    /** 4 wooden ocean piers with smooth boardwalk entrance ramps, enclosed end railings & glowing lanterns! */
    private fun buildOceanPiers(colliders: MutableList<TrunkCollider>): Triple<SimpleMesh, SimpleMesh, SimpleMesh> {
        val deck = MeshAccum()
        val rail = MeshAccum()
        val lamps = MeshAccum()
        val rampStart = WorldData.COASTAL_RING_COORD + RHW // 211.5f
        val deckStart = 228f

        fun buildPierAlongZ(px: Float, signZ: Float) {
            val zRamp0 = signZ * rampStart
            val zDeck0 = signZ * deckStart
            val zEnd = signZ * 310f
            val zMin = min(zDeck0, zEnd); val zMax = max(zDeck0, zEnd)
            val len = zMax - zMin; val midZ = (zMin + zMax) * 0.5f

            // Smooth boardwalk ramp from coastal road (Y=0.05m) up to pier deck (Y=0.55m)
            deck.addSlopeZ(zRamp0, 0.05f, zDeck0, 0.55f, px, 8.4f, 0.25f)
            // Pier main deck + widened viewing platform at ocean end
            deck.addBox(px, 0.43f, midZ, 8.4f, 0.24f, len)
            val tipZ = if (signZ > 0f) zMax - 4.2f else zMin + 4.2f
            deck.addBox(px, 0.45f, tipZ, 11.8f, 0.28f, 8.8f)

            // Side railings along main walkway & front end safety rail across viewing platform
            rail.addBox(px - 3.95f, 1.38f, midZ, 0.18f, 0.14f, len)
            rail.addBox(px + 3.95f, 1.38f, midZ, 0.18f, 0.14f, len)
            val frontZ = if (signZ > 0f) zMax - 0.15f else zMin + 0.15f
            rail.addBox(px, 1.38f, frontZ, 11.4f, 0.14f, 0.20f)
            rail.addBox(px - 5.75f, 1.38f, tipZ, 0.20f, 0.14f, 8.6f)
            rail.addBox(px + 5.75f, 1.38f, tipZ, 0.20f, 0.14f, 8.6f)

            // Wooden ramp side rails
            val rMidZ = (zRamp0 + zDeck0) * 0.5f; val rLen = abs(zDeck0 - zRamp0)
            rail.addBox(px - 3.95f, 0.96f, rMidZ, 0.18f, 0.12f, rLen)
            rail.addBox(px + 3.95f, 0.96f, rMidZ, 0.18f, 0.12f, rLen)

            // Wooden pilings, posts & glowing sunset/night pier lantern globes
            var z = zMin + 6f
            var pIdx = 0
            while (z <= zMax - 2f) {
                for (dx in floatArrayOf(-3.9f, 3.9f)) {
                    rail.addBox(px + dx, 1.0f, z, 0.28f, 1.0f, 0.28f)
                    rail.addBox(px + dx, -2.5f, z, 0.46f, 6.2f, 0.46f)
                    if (pIdx % 2 == 0) {
                        rail.addBox(px + dx, 2.25f, z, 0.14f, 1.65f, 0.14f)
                        lamps.addCanopyPuff(px + dx, 3.16f, z, 0.24f, 0.28f, 0.24f, 4, 6)
                    }
                }
                z += 10f
                pIdx++
            }
            // Entry archway beams welcoming visitors to the ocean pier
            rail.addBox(px - 4.1f, 2.25f, zDeck0 + signZ * 1.5f, 0.36f, 3.6f, 0.36f)
            rail.addBox(px + 4.1f, 2.25f, zDeck0 + signZ * 1.5f, 0.36f, 3.6f, 0.36f)
            rail.addBox(px, 4.15f, zDeck0 + signZ * 1.5f, 8.9f, 0.42f, 0.45f)
            lamps.addCanopyPuff(px, 3.8f, zDeck0 + signZ * 1.5f, 0.26f, 0.26f, 0.26f, 4, 6)

            // Wooden benches at viewing platform edges
            rail.addBox(px - 4.7f, 0.88f, tipZ, 0.9f, 0.36f, 3.4f)
            rail.addBox(px + 4.7f, 0.88f, tipZ, 0.9f, 0.36f, 3.4f)

            colliders.add(TrunkCollider(px - 4.8f, frontZ, 0.45f))
            colliders.add(TrunkCollider(px + 4.8f, frontZ, 0.45f))
        }

        fun buildPierAlongX(pz: Float, signX: Float) {
            val xRamp0 = signX * rampStart
            val xDeck0 = signX * deckStart
            val xEnd = signX * 310f
            val xMin = min(xDeck0, xEnd); val xMax = max(xDeck0, xEnd)
            val len = xMax - xMin; val midX = (xMin + xMax) * 0.5f

            deck.addSlopeX(xRamp0, 0.05f, xDeck0, 0.55f, pz, 8.4f, 0.25f)
            deck.addBox(midX, 0.43f, pz, len, 0.24f, 8.4f)
            val tipX = if (signX > 0f) xMax - 4.2f else xMin + 4.2f
            deck.addBox(tipX, 0.45f, pz, 8.8f, 0.28f, 11.8f)

            rail.addBox(midX, 1.38f, pz - 3.95f, len, 0.14f, 0.18f)
            rail.addBox(midX, 1.38f, pz + 3.95f, len, 0.14f, 0.18f)
            val frontX = if (signX > 0f) xMax - 0.15f else xMin + 0.15f
            rail.addBox(frontX, 1.38f, pz, 0.20f, 0.14f, 11.4f)
            rail.addBox(tipX, 1.38f, pz - 5.75f, 8.6f, 0.14f, 0.20f)
            rail.addBox(tipX, 1.38f, pz + 5.75f, 8.6f, 0.14f, 0.20f)

            val rMidX = (xRamp0 + xDeck0) * 0.5f; val rLen = abs(xDeck0 - xRamp0)
            rail.addBox(rMidX, 0.96f, pz - 3.95f, rLen, 0.12f, 0.18f)
            rail.addBox(rMidX, 0.96f, pz + 3.95f, rLen, 0.12f, 0.18f)

            var x = xMin + 6f
            var pIdx = 0
            while (x <= xMax - 2f) {
                for (dz in floatArrayOf(-3.9f, 3.9f)) {
                    rail.addBox(x, 1.0f, pz + dz, 0.28f, 1.0f, 0.28f)
                    rail.addBox(x, -2.5f, pz + dz, 0.46f, 6.2f, 0.46f)
                    if (pIdx % 2 == 0) {
                        rail.addBox(x, 2.25f, pz + dz, 0.14f, 1.65f, 0.14f)
                        lamps.addCanopyPuff(x, 3.16f, pz + dz, 0.24f, 0.28f, 0.24f, 4, 6)
                    }
                }
                x += 10f
                pIdx++
            }
            rail.addBox(xDeck0 + signX * 1.5f, 2.25f, pz - 4.1f, 0.36f, 3.6f, 0.36f)
            rail.addBox(xDeck0 + signX * 1.5f, 2.25f, pz + 4.1f, 0.36f, 3.6f, 0.36f)
            rail.addBox(xDeck0 + signX * 1.5f, 4.15f, pz, 0.45f, 0.42f, 8.9f)
            lamps.addCanopyPuff(xDeck0 + signX * 1.5f, 3.8f, pz, 0.26f, 0.26f, 0.26f, 4, 6)

            rail.addBox(tipX, 0.88f, pz - 4.7f, 3.4f, 0.36f, 0.9f)
            rail.addBox(tipX, 0.88f, pz + 4.7f, 3.4f, 0.36f, 0.9f)

            colliders.add(TrunkCollider(frontX, pz - 4.8f, 0.45f))
            colliders.add(TrunkCollider(frontX, pz + 4.8f, 0.45f))
        }

        buildPierAlongZ(-30f, 1f)   // South Pier
        buildPierAlongZ(-30f, -1f)  // North Pier
        buildPierAlongX(0f, -1f)    // West Pier
        buildPierAlongX(0f, 1f)     // East Pier

        return Triple(deck.build(), rail.build(), lamps.build())
    }

    /** Iconic Northeast coastal headland Lighthouse with red/white stripes & glowing warm beacon! */
    private fun buildCoastalLighthouse(colliders: MutableList<TrunkCollider>): Triple<SimpleMesh, SimpleMesh, SimpleMesh> {
        val body = MeshAccum()
        val accent = MeshAccum()
        val beacon = MeshAccum()

        val lx = 222f
        val lz = -218f
        val gy = WorldData.outerTerrainHeight(lx, lz)

        // Stone base plinth
        body.addTaperedSeg(lx, gy - 0.8f, lz, 5.2f, lx, gy + 1.8f, lz, 4.6f, 12)
        // Alternating crisp white & crimson maritime bands
        body.addTaperedSeg(lx, gy + 1.8f, lz, 4.0f, lx, gy + 7.2f, lz, 3.4f, 12)
        accent.addTaperedSeg(lx, gy + 7.2f, lz, 3.4f, lx, gy + 12.6f, lz, 2.85f, 12)
        body.addTaperedSeg(lx, gy + 12.6f, lz, 2.85f, lx, gy + 18.0f, lz, 2.35f, 12)
        accent.addTaperedSeg(lx, gy + 18.0f, lz, 2.35f, lx, gy + 22.8f, lz, 2.0f, 12)
        // Observation deck gallery & conical cap roof
        accent.addTaperedSeg(lx, gy + 22.6f, lz, 3.1f, lx, gy + 23.4f, lz, 3.1f, 12)
        accent.addTaperedSeg(lx, gy + 26.8f, lz, 2.4f, lx, gy + 29.8f, lz, 0.12f, 12)
        // Glowing golden lantern glass room
        beacon.addTaperedSeg(lx, gy + 23.4f, lz, 1.85f, lx, gy + 26.8f, lz, 1.85f, 12)
        beacon.addCanopyPuff(lx, gy + 25.1f, lz, 1.45f, 1.45f, 1.45f, 5, 8)

        colliders.add(TrunkCollider(lx, lz, 4.8f, minY = -2f, maxY = 24f))
        return Triple(body.build(), accent.build(), beacon.build())
    }

    /** Endless animated ocean sheet surrounding all 4 sides at exact GLB river height Y = -1.25f. */
    private fun buildSurroundingOcean(): SimpleMesh {
        val m = MeshAccum()
        val y = WorldData.WATER_LEVEL // -1.25f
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

        val mid = 380f
        addGridPatch(-mid, -mid, mid, -innerEdge, 28, 12)
        addGridPatch(-far, -far, far, -mid, 14, 8)
        addGridPatch(-mid, innerEdge, mid, mid, 28, 12)
        addGridPatch(-far, mid, far, far, 14, 8)
        addGridPatch(-mid, -innerEdge, -innerEdge, innerEdge, 12, 24)
        addGridPatch(-far, -mid, -mid, mid, 8, 12)
        addGridPatch(innerEdge, -innerEdge, mid, innerEdge, 12, 24)
        addGridPatch(mid, -mid, far, mid, 8, 12)

        // Seamless river mouth extension strips flush with GLB river [-160, 160] out to ±225m
        addGridPatch(RIVER_MIN, CORE, RIVER_MAX, innerEdge, 6, 10)
        addGridPatch(RIVER_MIN, -innerEdge, RIVER_MAX, -CORE, 6, 10)

        return m.build()
    }

    /** Places palm trees, coastal park trees, beach umbrellas, lifeguard watchtowers & coastal boulders cleanly clear of roads/ramps/piers. */
    private fun populateBeachesAndGreenbelt(
        palmTrunk: MeshAccum, palmFrond: MeshAccum,
        parkTrunk: MeshAccum, parkLeaf: MeshAccum,
        umbRed: MeshAccum, umbBlue: MeshAccum, umbPole: MeshAccum,
        lifeguard: MeshAccum, rocks: MeshAccum,
        colliders: MutableList<TrunkCollider>
    ) {
        val rng = Random(7788)

        fun isNearPierOrRiverOrLighthouse(x: Float, z: Float, pad: Float = 11f): Boolean {
            if (x in (RIVER_MIN - pad)..(RIVER_MAX + pad)) return true
            if (abs(x - (-30f)) < pad + 5.5f && abs(z) > 208f) return true
            if (abs(z) < pad + 5.5f && abs(x) > 208f) return true
            val ldx = x - 222f; val ldz = z - (-218f)
            if (ldx * ldx + ldz * ldz < 18f * 18f) return true
            return false
        }

        fun isNearRoad(x: Float, z: Float): Boolean {
            if (abs(abs(x) - WorldData.COASTAL_RING_COORD) < 11.2f) return true
            if (abs(abs(z) - WorldData.COASTAL_RING_COORD) < 11.2f) return true
            for (rx in WorldData.ROAD_X) if (abs(x - rx) < 10.5f && abs(z) < 214f) return true
            for (rz in WorldData.ROAD_Z) if (abs(z - rz) < 10.5f && abs(x) < 214f) return true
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

        // Coconut palms lining all 4 beaches & rounded coves
        val palmRing = roundedPerimeter(d = 12f, edgeSteps = 12, arcSteps = 6)
        for (i in palmRing.indices) {
            if (i % 2 != 0 && rng.nextFloat() < 0.45f) continue
            val p = palmRing[i]
            if (isNearPierOrRiverOrLighthouse(p.first, p.second, 11f)) continue
            val sc = 0.85f + rng.nextFloat() * 0.45f
            val leanAngle = atan2(p.second, p.first) + (rng.nextFloat() - 0.5f) * 0.7f
            addPalm(p.first + (rng.nextFloat() - 0.5f) * 3f, p.second + (rng.nextFloat() - 0.5f) * 3f, sc, leanAngle)
        }

        // Coastal broad-leaf trees strictly inside the greenbelt (never overlapping 13m roads or pier ramps)
        val greenPts = roundedPerimeter(d = -10f, edgeSteps = 16, arcSteps = 7) +
            roundedPerimeter(d = -52f, edgeSteps = 16, arcSteps = 7)
        for (p in greenPts) {
            val x = p.first + (rng.nextFloat() - 0.5f) * 4f
            val z = p.second + (rng.nextFloat() - 0.5f) * 4f
            if (abs(x) < CORE + 5f && abs(z) < CORE + 5f) continue
            if (isNearRoad(x, z) || isNearPierOrRiverOrLighthouse(x, z, 9f)) continue
            if (WorldData.beachDistance(x, z) > -4f) continue
            val h = 4.0f + rng.nextFloat() * 1.4f
            val r = 2.4f + rng.nextFloat() * 0.8f
            parkTrunk.addTaperedSeg(x, -0.1f, z, 0.34f, x, h, z, 0.22f, 6)
            parkLeaf.addCanopyPuff(x, h + 1.0f, z, r, r * 0.85f, r)
            parkLeaf.addCanopyPuff(x + r * 0.48f, h + 0.35f, z + r * 0.3f, r * 0.72f, r * 0.65f, r * 0.72f, 4, 7)
            parkLeaf.addCanopyPuff(x - r * 0.45f, h + 0.45f, z - r * 0.32f, r * 0.68f, r * 0.62f, r * 0.68f, 4, 7)
            colliders.add(TrunkCollider(x, z, 0.46f))
        }

        // Colorful Beach Umbrellas along the dry/mid sand
        val umbRing = roundedPerimeter(d = 26f, edgeSteps = 10, arcSteps = 4)
        for (i in umbRing.indices) {
            if (i % 2 == 0) continue
            val p = umbRing[i]
            if (isNearPierOrRiverOrLighthouse(p.first, p.second, 12f)) continue
            val gy = WorldData.outerTerrainHeight(p.first, p.second)
            val ux = p.first; val uz = p.second
            umbPole.addTaperedSeg(ux, gy - 0.1f, uz, 0.06f, ux, gy + 2.45f, uz, 0.06f, 5)
            val target = if (i % 4 == 1) umbRed else umbBlue
            val apex = target.addVert(ux, gy + 2.95f, uz, 0f, 1f, 0f)
            val segs = 8; val ur = 2.05f
            val baseIdx = target.pos.size / 3
            for (s in 0..segs) {
                val a = (s.toFloat() / segs) * 2f * PI.toFloat()
                val ca = cos(a); val sa = sin(a)
                target.addVert(ux + ca * ur, gy + 2.15f, uz + sa * ur, ca * 0.4f, 0.92f, sa * 0.4f)
            }
            for (s in 0 until segs) target.addTri(apex, baseIdx + s + 1, baseIdx + s)
        }

        // 4 Wooden Lifeguard Watchtowers overlooking each beach
        val towers = arrayOf(
            Pair(-72f, 255f),  // South Beach
            Pair(-72f, -255f), // North Beach
            Pair(-255f, 48f),  // West Beach
            Pair(255f, 48f)    // East Beach
        )
        for (t in towers) {
            val gy = WorldData.outerTerrainHeight(t.first, t.second)
            val tx = t.first; val tz = t.second
            for (dx in floatArrayOf(-1.35f, 1.35f)) {
                for (dz in floatArrayOf(-1.35f, 1.35f)) {
                    lifeguard.addBox(tx + dx, gy + 1.5f, tz + dz, 0.24f, 3.4f, 0.24f)
                }
            }
            lifeguard.addBox(tx, gy + 3.2f, tz, 3.6f, 0.22f, 3.6f)
            lifeguard.addBox(tx, gy + 4.35f, tz, 2.5f, 2.1f, 2.5f)
            lifeguard.addBox(tx, gy + 5.55f, tz, 3.5f, 0.25f, 3.5f)
            colliders.add(TrunkCollider(tx, tz, 2.1f))
        }

        // Coastal boulders framing the 4 rounded beach headlands (clear of coastal ring & lighthouse)
        val boulderSpots = arrayOf(
            Pair(226f, 224f), Pair(-226f, 224f), Pair(-226f, -224f), Pair(232f, -206f),
            Pair(238f, 198f), Pair(-238f, 198f), Pair(-238f, -198f), Pair(214f, -230f),
            Pair(198f, 238f), Pair(-198f, 238f), Pair(-198f, -238f), Pair(228f, -228f)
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
