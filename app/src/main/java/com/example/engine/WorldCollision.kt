package com.example.engine

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class FloorTri(
    val x0: Float, val y0: Float, val z0: Float,
    val x1: Float, val y1: Float, val z1: Float,
    val x2: Float, val y2: Float, val z2: Float,
    val minX: Float, val maxX: Float,
    val minZ: Float, val maxZ: Float,
    val maxY: Float
)

data class WallSeg(
    val x0: Float, val z0: Float,
    val x1: Float, val z1: Float,
    val minY: Float, val maxY: Float
)

data class MinimapRect(
    val minX: Float,
    val minZ: Float,
    val maxX: Float,
    val maxZ: Float,
    val category: MinimapCategory
)

enum class MinimapCategory {
    WATER, PARK, ROAD, BUILDING, CIVIC, HARBOR
}

/**
 * Spatial-grid collision & ground solver built directly from the loaded GLB meshes.
 * Matches CityMapInitializer.cs SolidGroups exactly.
 */
class WorldCollision(scene: GlbCityScene) {
    private val cellSize = 12f
    private val gridMin = -324f
    private val gridCount = 54 // covers -324..324

    private val floorGrid = Array(gridCount * gridCount) { mutableListOf<FloorTri>() }
    private val wallGrid = Array(gridCount * gridCount) { mutableListOf<WallSeg>() }
    private val trunkGrid = Array(gridCount * gridCount) { mutableListOf<TrunkCollider>() }
    private var extraTrunksRegistered = false

    val minimapRects: List<MinimapRect>

    private val solidFloorGroups = setOf(
        "TerrainAndGround",
        "RoadsAndBridges",
        "CentralPark",
        "CivicHall",
        "WarehouseHarbor"
    )
    private val solidWallGroups = setOf(
        "DowntownSkyscrapers",
        "MidRiseDistrict",
        "CivicHall",
        "WarehouseHarbor",
        "RiverAndWater"
    )

    init {
        val rects = mutableListOf<MinimapRect>()

        // River stretching seamlessly all the way through the island into the surrounding ocean
        rects.add(MinimapRect(WorldData.RIVER_MIN_X, -320f, WorldData.RIVER_MAX_X, 320f, MinimapCategory.WATER))
        rects.add(MinimapRect(-52f, 8f, -8f, 52f, MinimapCategory.PARK))

        val rc = WorldData.COASTAL_RING_COORD
        // Coastal ring road
        rects.add(MinimapRect(-rc - 5.5f, -rc - 5.5f, -rc + 5.5f, rc + 5.5f, MinimapCategory.ROAD))
        rects.add(MinimapRect(rc - 5.5f, -rc - 5.5f, rc + 5.5f, rc + 5.5f, MinimapCategory.ROAD))
        rects.add(MinimapRect(-rc - 5.5f, -rc - 5.5f, rc + 5.5f, -rc + 5.5f, MinimapCategory.ROAD))
        rects.add(MinimapRect(-rc - 5.5f, rc - 5.5f, rc + 5.5f, rc + 5.5f, MinimapCategory.ROAD))

        // City roads extended to connect directly into the coastal ring road
        for (rz in WorldData.ROAD_Z) {
            rects.add(MinimapRect(-rc, rz - 5.5f, rc, rz + 5.5f, MinimapCategory.ROAD))
        }
        for (rx in WorldData.ROAD_X) {
            rects.add(MinimapRect(rx - 5.5f, -rc, rx + 5.5f, rc, MinimapCategory.ROAD))
        }

        // 4 Wooden ocean piers on minimap (harbor wood tone)
        rects.add(MinimapRect(-34.2f, 228f, -25.8f, 310f, MinimapCategory.HARBOR))
        rects.add(MinimapRect(-34.2f, -310f, -25.8f, -228f, MinimapCategory.HARBOR))
        rects.add(MinimapRect(-310f, -4.2f, -228f, 4.2f, MinimapCategory.HARBOR))
        rects.add(MinimapRect(228f, -4.2f, 310f, 4.2f, MinimapCategory.HARBOR))

        val buildingFootprintSeen = HashSet<Long>()

        for (prim in scene.primitives) {
            val mesh = prim.meshName
            val mat = scene.materials.getOrNull(prim.materialIndex)
            val matName = mat?.name ?: ""
            val isFloorGroup = mesh in solidFloorGroups && !prim.isWater
            val isWallGroup = mesh in solidWallGroups && !prim.isWater
            val isBuildingMapGroup = mesh == "DowntownSkyscrapers" ||
                mesh == "MidRiseDistrict" ||
                mesh == "CivicHall" ||
                mesh == "WarehouseHarbor"

            val pos = prim.positions
            val idx = prim.indices

            // Skip bridge towers/cables from solid floor height so player walks cleanly on deck
            val isTallBridgeDecor = mesh == "RoadsAndBridges" && matName == "WhiteMetal"

            // Skip street-level plaza base for building minimap footprints
            val isGroundMat = matName == "Plaza" || matName == "Concrete" || matName == "Grass"

            var t = 0
            while (t + 2 < idx.size) {
                val i0 = idx[t] * 3
                val i1 = idx[t + 1] * 3
                val i2 = idx[t + 2] * 3
                t += 3
                if (i0 < 0 || i1 < 0 || i2 < 0 || i0 + 2 >= pos.size || i1 + 2 >= pos.size || i2 + 2 >= pos.size) continue

                val x0 = pos[i0]; val y0 = pos[i0 + 1]; val z0 = pos[i0 + 2]
                val x1 = pos[i1]; val y1 = pos[i1 + 1]; val z1 = pos[i1 + 2]
                val x2 = pos[i2]; val y2 = pos[i2 + 1]; val z2 = pos[i2 + 2]

                val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
                val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
                val nx = uy * vz - uz * vy
                val ny = uz * vx - ux * vz
                val nz = ux * vy - uy * vx
                val nLen = sqrt(nx * nx + ny * ny + nz * nz)
                if (nLen < 1e-5f) continue
                val nny = ny / nLen

                val minX = min(x0, min(x1, x2))
                val maxX = max(x0, max(x1, x2))
                val minY = min(y0, min(y1, y2))
                val maxY = max(y0, max(y1, y2))
                val minZ = min(z0, min(z1, z2))
                val maxZ = max(z0, max(z1, z2))

                // 1. Register walkable upward-facing triangles
                if (isFloorGroup && !isTallBridgeDecor && nny > 0.52f && maxY <= 4.5f) {
                    val tri = FloorTri(x0, y0, z0, x1, y1, z1, x2, y2, z2, minX, maxX, minZ, maxZ, maxY)
                    forEachCell(minX, maxX, minZ, maxZ) { cell ->
                        floorGrid[cell].add(tri)
                    }
                }

                // 2. Register solid vertical walls for buildings & river embankments
                if (isWallGroup && abs(nny) < 0.35f && maxY > 0.45f && minY < 4.5f) {
                    val d01 = (x1 - x0) * (x1 - x0) + (z1 - z0) * (z1 - z0)
                    val d12 = (x2 - x1) * (x2 - x1) + (z2 - z1) * (z2 - z1)
                    val d20 = (x0 - x2) * (x0 - x2) + (z0 - z2) * (z0 - z2)
                    val seg = when {
                        d01 >= d12 && d01 >= d20 -> WallSeg(x0, z0, x1, z1, minY, maxY)
                        d12 >= d01 && d12 >= d20 -> WallSeg(x1, z1, x2, z2, minY, maxY)
                        else -> WallSeg(x2, z2, x0, z0, minY, maxY)
                    }
                    val segLenSq = (seg.x1 - seg.x0) * (seg.x1 - seg.x0) + (seg.z1 - seg.z0) * (seg.z1 - seg.z0)
                    if (segLenSq > 0.09f) {
                        forEachCell(minX, maxX, minZ, maxZ) { cell ->
                            wallGrid[cell].add(seg)
                        }
                    }
                }

                // 3. Extract simplified building blocks for top-down minimap
                if (isBuildingMapGroup && !isGroundMat && nny > 0.7f && maxY > 2.2f) {
                    val bw = maxX - minX
                    val bd = maxZ - minZ
                    if (bw in 2f..65f && bd in 2f..65f) {
                        val key = ((minX.toInt() / 2) and 0xFFFF).toLong() or
                            (((minZ.toInt() / 2) and 0xFFFF).toLong() shl 16) or
                            (((maxX.toInt() / 2) and 0xFFFF).toLong() shl 32) or
                            (((maxZ.toInt() / 2) and 0xFFFF).toLong() shl 48)
                        if (buildingFootprintSeen.add(key)) {
                            val cat = when (mesh) {
                                "CivicHall" -> MinimapCategory.CIVIC
                                "WarehouseHarbor" -> MinimapCategory.HARBOR
                                else -> MinimapCategory.BUILDING
                            }
                            rects.add(MinimapRect(minX, minZ, maxX, maxZ, cat))
                        }
                    }
                }
            }
        }

        // Guardrails along the 5 city bridges + 2 new coastal ring bridges over X ∈ [41, 83]
        val allBridgeZs = WorldData.ROAD_Z + floatArrayOf(-rc, rc)
        for (rz in allBridgeZs) {
            wallGrid.forEachCell(41f, 83f, rz - 6.6f, rz - 6.0f, WallSeg(41f, rz - 6.3f, 83f, rz - 6.3f, 0f, 3.0f))
            wallGrid.forEachCell(41f, 83f, rz + 6.0f, rz + 6.6f, WallSeg(41f, rz + 6.3f, 83f, rz + 6.3f, 0f, 3.0f))
        }

        // River embankment extension guardrails from Z = ±160m to ±230m (leaving coastal bridges at ±205 open)
        for (sideX in floatArrayOf(WorldData.RIVER_MIN_X - 0.5f, WorldData.RIVER_MAX_X + 0.5f)) {
            wallGrid.forEachCell(sideX - 0.5f, sideX + 0.5f, 160f, 199f, WallSeg(sideX, 160f, sideX, 199f, -2f, 2.5f))
            wallGrid.forEachCell(sideX - 0.5f, sideX + 0.5f, 211f, 232f, WallSeg(sideX, 211f, sideX, 232f, -2f, 2.5f))
            wallGrid.forEachCell(sideX - 0.5f, sideX + 0.5f, -199f, -160f, WallSeg(sideX, -199f, sideX, -160f, -2f, 2.5f))
            wallGrid.forEachCell(sideX - 0.5f, sideX + 0.5f, -232f, -211f, WallSeg(sideX, -232f, sideX, -211f, -2f, 2.5f))
        }

        // Register city tree trunk colliders extracted by GlbLoader
        for (t in scene.treeTrunks) {
            addTrunkCollider(TrunkCollider(t.first, t.second, 0.52f))
        }

        // Wooden pier side railings so player walks safely along all 4 ocean piers
        for (px in floatArrayOf(-30f)) {
            wallGrid.forEachCell(px - 4.3f, px - 3.7f, 232f, 302f, WallSeg(px - 3.95f, 232f, px - 3.95f, 302f, 0f, 3.0f))
            wallGrid.forEachCell(px + 3.7f, px + 4.3f, 232f, 302f, WallSeg(px + 3.95f, 232f, px + 3.95f, 302f, 0f, 3.0f))
            wallGrid.forEachCell(px - 4.3f, px - 3.7f, -302f, -232f, WallSeg(px - 3.95f, -302f, px - 3.95f, -232f, 0f, 3.0f))
            wallGrid.forEachCell(px + 3.7f, px + 4.3f, -302f, -232f, WallSeg(px + 3.95f, -302f, px + 3.95f, -232f, 0f, 3.0f))
        }
        wallGrid.forEachCell(-302f, -232f, -4.3f, -3.7f, WallSeg(-302f, -3.95f, -232f, -3.95f, 0f, 3.0f))
        wallGrid.forEachCell(-302f, -232f, 3.7f, 4.3f, WallSeg(-302f, 3.95f, -232f, 3.95f, 0f, 3.0f))
        wallGrid.forEachCell(232f, 302f, -4.3f, -3.7f, WallSeg(232f, -3.95f, 302f, -3.95f, 0f, 3.0f))
        wallGrid.forEachCell(232f, 302f, 3.7f, 4.3f, WallSeg(232f, 3.95f, 302f, 3.95f, 0f, 3.0f))

        minimapRects = rects
    }

    fun addTrunkCollider(tc: TrunkCollider) {
        forEachCell(tc.x - tc.radius, tc.x + tc.radius, tc.z - tc.radius, tc.z + tc.radius) { cell ->
            trunkGrid[cell].add(tc)
        }
    }

    fun addTrunkColliders(list: List<TrunkCollider>) {
        for (tc in list) addTrunkCollider(tc)
    }

    /** Idempotently registers procedural island colliders so GL surface recreation never duplicates them. */
    fun setExtraTrunkColliders(list: List<TrunkCollider>) {
        if (extraTrunksRegistered) return
        extraTrunksRegistered = true
        for (tc in list) addTrunkCollider(tc)
    }

    private fun Array<MutableList<WallSeg>>.forEachCell(minX: Float, maxX: Float, minZ: Float, maxZ: Float, seg: WallSeg) {
        val c0x = cellIndex(minX); val c1x = cellIndex(maxX)
        val c0z = cellIndex(minZ); val c1z = cellIndex(maxZ)
        for (cz in c0z..c1z) {
            for (cx in c0x..c1x) {
                this[cz * gridCount + cx].add(seg)
            }
        }
    }

    private inline fun forEachCell(minX: Float, maxX: Float, minZ: Float, maxZ: Float, action: (Int) -> Unit) {
        val c0x = cellIndex(minX); val c1x = cellIndex(maxX)
        val c0z = cellIndex(minZ); val c1z = cellIndex(maxZ)
        for (cz in c0z..c1z) {
            for (cx in c0x..c1x) {
                action(cz * gridCount + cx)
            }
        }
    }

    private fun cellIndex(coord: Float): Int {
        return floor((coord - gridMin) / cellSize).toInt().coerceIn(0, gridCount - 1)
    }

    /**
     * Queries highest walkable floor at (px, pz) below (currentFeetY + stepOffset).
     * Includes coastal piers, arched coastal bridges, sloping beaches, and seam fallback.
     */
    fun queryGroundHeight(px: Float, pz: Float, currentFeetY: Float, stepOffset: Float = WorldData.STEP_OFFSET): Float {
        val maxAllowedY = currentFeetY + stepOffset
        var bestY = Float.NEGATIVE_INFINITY

        // 1. Spatial grid from GLB city
        val cx = cellIndex(px)
        val cz = cellIndex(pz)
        val tris = floorGrid[cz * gridCount + cx]
        for (i in tris.indices) {
            val t = tris[i]
            if (px < t.minX - 0.08f || px > t.maxX + 0.08f || pz < t.minZ - 0.08f || pz > t.maxZ + 0.08f) continue
            val y = barycentricHeight(t, px, pz)
            if (y != null && y <= maxAllowedY && y > bestY) {
                bestY = y
            }
        }

        // 2. Wooden ocean piers
        val pierY = WorldData.pierHeightAt(px, pz)
        if (pierY != null && pierY <= maxAllowedY && pierY > bestY) {
            bestY = pierY
        }

        // 3. Coastal ring road river bridges at Z = ±205m spanning X ∈ [38..86]
        val rc = WorldData.COASTAL_RING_COORD
        if (px in 38f..86f && (abs(pz - rc) < 6.0f || abs(pz + rc) < 6.0f)) {
            val t = ((px - 38f) / 48f).coerceIn(0f, 1f)
            val bridgeY = 0.06f + kotlin.math.sin(t * kotlin.math.PI).toFloat() * 1.65f
            if (bridgeY <= maxAllowedY && bridgeY > bestY) bestY = bridgeY
        }

        // 4. Analytical fallback for outer greenbelt, golden sloping beaches, seabed & tiny GLB seams
        if (!bestY.isFinite()) {
            val inRiverChannel = px in (WorldData.RIVER_MIN_X + 0.5f)..(WorldData.RIVER_MAX_X - 0.5f) && abs(pz) < WorldData.ISLAND_GREEN_HALF
            bestY = if (inRiverChannel) {
                WorldData.WATER_LEVEL - 0.35f // Shallow splash floor in river if somehow reached
            } else {
                WorldData.outerTerrainHeight(px, pz)
            }
        }
        return bestY
    }

    /**
     * Resolves player horizontal circle (px, pz, radius) against solid building/river walls,
     * tree trunk cylinders, fountain basin, and softly clamps to the island + shallow beach surf.
     */
    fun resolveWalls(px: Float, py: Float, pz: Float, radius: Float, playerHeight: Float): Pair<Float, Float> {
        var (x, z) = WorldData.clampToIsland(px, pz)
        val footY = py + 0.25f
        val headY = py + playerHeight - 0.1f
        val rSq = radius * radius

        repeat(3) {
            val c0x = cellIndex(x - radius - 1.2f)
            val c1x = cellIndex(x + radius + 1.2f)
            val c0z = cellIndex(z - radius - 1.2f)
            val c1z = cellIndex(z + radius + 1.2f)

            for (cz in c0z..c1z) {
                for (cx in c0x..c1x) {
                    val cellIdx = cz * gridCount + cx
                    val segs = wallGrid[cellIdx]
                    for (i in segs.indices) {
                        val s = segs[i]
                        if (s.maxY < footY || s.minY > headY) continue
                        val abx = s.x1 - s.x0
                        val abz = s.z1 - s.z0
                        val abLenSq = abx * abx + abz * abz
                        if (abLenSq < 1e-6f) continue
                        val t = (((x - s.x0) * abx + (z - s.z0) * abz) / abLenSq).coerceIn(0f, 1f)
                        val closestX = s.x0 + abx * t
                        val closestZ = s.z0 + abz * t
                        val dx = x - closestX
                        val dz = z - closestZ
                        val distSq = dx * dx + dz * dz
                        if (distSq < rSq) {
                            val dist = sqrt(distSq)
                            if (dist > 1e-4f) {
                                val push = radius - dist
                                x += (dx / dist) * push
                                z += (dz / dist) * push
                            } else {
                                val len = sqrt(abLenSq)
                                x += (-abz / len) * radius
                                z += (abx / len) * radius
                            }
                        }
                    }

                    // Tree trunks, palms, lifeguard towers & coastal boulders
                    val trunks = trunkGrid[cellIdx]
                    for (i in trunks.indices) {
                        val tc = trunks[i]
                        if (tc.maxY < footY || tc.minY > headY) continue
                        val dx = x - tc.x
                        val dz = z - tc.z
                        val minR = radius + tc.radius
                        val dSq = dx * dx + dz * dz
                        if (dSq < minR * minR) {
                            val d = sqrt(dSq).coerceAtLeast(1e-4f)
                            x = tc.x + (dx / d) * minR
                            z = tc.z + (dz / d) * minR
                        }
                    }
                }
            }
        }

        // Prevent walking into Central Park central water fountain pedestal at (-30, 30)
        val fx = x - (-30f)
        val fz = z - 30f
        val fDistSq = fx * fx + fz * fz
        val fMinR = 5.6f + radius
        if (fDistSq < fMinR * fMinR && py < 1.2f) {
            val fDist = sqrt(fDistSq).coerceAtLeast(1e-4f)
            x = -30f + (fx / fDist) * fMinR
            z = 30f + (fz / fDist) * fMinR
        }

        return WorldData.clampToIsland(x, z)
    }

    private fun barycentricHeight(t: FloorTri, px: Float, pz: Float): Float? {
        val v0x = t.x2 - t.x0; val v0z = t.z2 - t.z0
        val v1x = t.x1 - t.x0; val v1z = t.z1 - t.z0
        val v2x = px - t.x0; val v2z = pz - t.z0
        val denom = v0x * v1z - v1x * v0z
        if (abs(denom) < 1e-5f) return null
        val u = (v2x * v1z - v1x * v2z) / denom
        val v = (v0x * v2z - v2x * v0z) / denom
        val eps = -0.02f
        if (u >= eps && v >= eps && u + v <= 1f - eps) {
            val w = 1f - u - v
            return w * t.y0 + v * t.y1 + u * t.y2
        }
        return null
    }
}
