package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class GlbMaterial(
    val name: String,
    val baseColor: FloatArray, // RGBA
    val metallic: Float,
    val roughness: Float,
    val emissive: FloatArray, // RGB
    val alphaBlend: Boolean,
    val textureIndex: Int // -1 if none
)

data class GlbPrimitive(
    val meshName: String,
    val materialIndex: Int,
    val positions: FloatArray,
    val normals: FloatArray,
    val uvs: FloatArray,
    val indices: IntArray,
    val isWater: Boolean
)

data class GlbCityScene(
    val textures: List<Bitmap>,
    val materials: List<GlbMaterial>,
    val primitives: List<GlbPrimitive>,
    val treeTrunks: List<Pair<Float, Float>> = emptyList()
) {
    fun recycleBitmaps() {
        textures.forEach { if (!it.isRecycled) it.recycle() }
    }
}

object GlbLoader {
    private const val GLB_MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A // "JSON"
    private const val CHUNK_BIN = 0x004E4942  // "BIN\0"

    private const val COMP_UNSIGNED_BYTE = 5121
    private const val COMP_UNSIGNED_SHORT = 5123
    private const val COMP_UNSIGNED_INT = 5125
    private const val COMP_FLOAT = 5126

    fun loadFromAssets(context: Context, assetName: String): GlbCityScene {
        val raw = context.assets.open(assetName).use { it.readBytes() }
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)

        val magic = buf.int
        require(magic == GLB_MAGIC) { "Invalid GLB magic header" }
        buf.int // version
        buf.int // total length

        var jsonText: String? = null
        var binOffset = 0
        var binLength = 0

        while (buf.remaining() >= 8) {
            val chunkLen = buf.int
            val chunkType = buf.int
            val chunkStart = buf.position()
            when (chunkType) {
                CHUNK_JSON -> {
                    jsonText = String(raw, chunkStart, chunkLen, Charsets.UTF_8)
                }
                CHUNK_BIN -> {
                    binOffset = chunkStart
                    binLength = chunkLen
                }
            }
            buf.position(chunkStart + chunkLen)
        }

        require(jsonText != null && binLength > 0) { "GLB missing JSON or BIN chunk" }
        val root = JSONObject(jsonText)
        val bufferViews = root.getJSONArray("bufferViews")
        val accessors = root.getJSONArray("accessors")

        // Decode embedded PNG textures
        val textures = mutableListOf<Bitmap>()
        val imagesArr = root.optJSONArray("images")
        val texArr = root.optJSONArray("textures")
        if (imagesArr != null) {
            val decodedImages = ArrayList<Bitmap>(imagesArr.length())
            for (i in 0 until imagesArr.length()) {
                val imgObj = imagesArr.getJSONObject(i)
                val bvIdx = imgObj.getInt("bufferView")
                val bv = bufferViews.getJSONObject(bvIdx)
                val off = binOffset + bv.optInt("byteOffset", 0)
                val len = bv.getInt("byteLength")
                val opts = BitmapFactory.Options().apply {
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = BitmapFactory.decodeByteArray(raw, off, len, opts)
                    ?: error("Failed to decode embedded texture $i")
                decodedImages.add(bmp)
            }
            if (texArr != null) {
                for (i in 0 until texArr.length()) {
                    val srcIdx = texArr.getJSONObject(i).getInt("source")
                    textures.add(decodedImages[srcIdx])
                }
            } else {
                textures.addAll(decodedImages)
            }
        }

        // Parse PBR materials
        val materials = mutableListOf<GlbMaterial>()
        val matsArr = root.optJSONArray("materials")
        if (matsArr != null) {
            for (i in 0 until matsArr.length()) {
                val m = matsArr.getJSONObject(i)
                val name = m.optString("name", "Mat_$i")
                val pbr = m.optJSONObject("pbrMetallicRoughness")
                val baseColor = floatArrayOf(1f, 1f, 1f, 1f)
                var metallic = 0.0f
                var roughness = 0.8f
                var texIndex = -1
                if (pbr != null) {
                    val bcf = pbr.optJSONArray("baseColorFactor")
                    if (bcf != null) {
                        for (c in 0 until 4.coerceAtMost(bcf.length())) {
                            baseColor[c] = bcf.getDouble(c).toFloat()
                        }
                    }
                    metallic = pbr.optDouble("metallicFactor", 0.0).toFloat()
                    roughness = pbr.optDouble("roughnessFactor", 0.8).toFloat()
                    val texInfo = pbr.optJSONObject("baseColorTexture")
                    if (texInfo != null) {
                        texIndex = texInfo.getInt("index")
                    }
                }
                val em = floatArrayOf(0f, 0f, 0f)
                val emArr = m.optJSONArray("emissiveFactor")
                if (emArr != null) {
                    for (c in 0 until 3.coerceAtMost(emArr.length())) {
                        em[c] = emArr.getDouble(c).toFloat()
                    }
                }
                val alphaBlend = m.optString("alphaMode", "OPAQUE") == "BLEND"
                materials.add(
                    GlbMaterial(
                        name = name,
                        baseColor = baseColor,
                        metallic = metallic,
                        roughness = roughness,
                        emissive = em,
                        alphaBlend = alphaBlend,
                        textureIndex = texIndex
                    )
                )
            }
        }

        // Helper to read float accessor
        fun readFloatAccessor(accIdx: Int, components: Int): FloatArray {
            val acc = accessors.getJSONObject(accIdx)
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val count = acc.getInt("count")
            val byteStride = bv.optInt("byteStride", 0).let { if (it == 0) components * 4 else it }
            val start = binOffset + bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val compType = acc.getInt("componentType")
            require(compType == COMP_FLOAT) { "Expected FLOAT accessor, got $compType" }
            val out = FloatArray(count * components)
            for (i in 0 until count) {
                var p = start + i * byteStride
                for (c in 0 until components) {
                    out[i * components + c] = buf.getFloat(p)
                    p += 4
                }
            }
            return out
        }

        // Helper to read index accessor
        fun readIndexAccessor(accIdx: Int): IntArray {
            val acc = accessors.getJSONObject(accIdx)
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val count = acc.getInt("count")
            val start = binOffset + bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val compType = acc.getInt("componentType")
            val out = IntArray(count)
            when (compType) {
                COMP_UNSIGNED_INT -> {
                    for (i in 0 until count) out[i] = buf.getInt(start + i * 4)
                }
                COMP_UNSIGNED_SHORT -> {
                    for (i in 0 until count) out[i] = buf.getShort(start + i * 2).toInt() and 0xFFFF
                }
                COMP_UNSIGNED_BYTE -> {
                    for (i in 0 until count) out[i] = buf.get(start + i).toInt() and 0xFF
                }
                else -> error("Unsupported index component type: $compType")
            }
            return out
        }

        val primitives = mutableListOf<GlbPrimitive>()
        val meshesArr = root.getJSONArray("meshes")
        for (mi in 0 until meshesArr.length()) {
            val meshObj = meshesArr.getJSONObject(mi)
            val meshName = meshObj.optString("name", "Mesh_$mi")
            val primsArr = meshObj.getJSONArray("primitives")
            for (pi in 0 until primsArr.length()) {
                val prim = primsArr.getJSONObject(pi)
                val attrs = prim.getJSONObject("attributes")
                val pos = readFloatAccessor(attrs.getInt("POSITION"), 3)
                val norm = if (attrs.has("NORMAL")) {
                    readFloatAccessor(attrs.getInt("NORMAL"), 3)
                } else {
                    FloatArray(pos.size) { if (it % 3 == 1) 1f else 0f }
                }
                val uvs = if (attrs.has("TEXCOORD_0")) {
                    readFloatAccessor(attrs.getInt("TEXCOORD_0"), 2)
                } else {
                    FloatArray((pos.size / 3) * 2)
                }
                val idx = if (prim.has("indices")) {
                    readIndexAccessor(prim.getInt("indices"))
                } else {
                    IntArray(pos.size / 3) { it }
                }
                val matIdx = prim.optInt("material", 0)
                val mat = materials.getOrNull(matIdx)
                val isWater = mat?.name?.contains("Water", ignoreCase = true) == true
                primitives.add(
                    GlbPrimitive(
                        meshName = meshName,
                        materialIndex = matIdx,
                        positions = pos,
                        normals = norm,
                        uvs = uvs,
                        indices = idx,
                        isWater = isWater
                    )
                )
            }
        }

        val extractedTrunks = mutableListOf<Pair<Float, Float>>()
        val cleanedPrimitives = processTreesAndFoliage(primitives, materials, extractedTrunks)

        return GlbCityScene(
            textures = textures,
            materials = materials,
            primitives = cleanedPrimitives,
            treeTrunks = extractedTrunks
        )
    }

    /**
     * Fixes GLB tree bugs discovered in big_city_unity_map.glb:
     * 1. Removes the tree standing directly on ROAD_X = 118 near (117.3, -13.0) (both trunk and canopy).
     * 2. Extracts unique trunk base (x, z) coordinates for cylindrical collision.
     * 3. Recomputes smooth outward+upward vertex normals for Leaf0/Leaf1 (replacing flat horizontal ny=0 normals)
     *    and flips any inward-wound canopy triangles.
     */
    private fun processTreesAndFoliage(
        rawPrims: List<GlbPrimitive>,
        materials: List<GlbMaterial>,
        outTrunks: MutableList<Pair<Float, Float>>
    ): List<GlbPrimitive> {
        val blockX = 117.3f
        val blockZ = -13.0f
        val blockRadSq = 4.6f * 4.6f

        val result = ArrayList<GlbPrimitive>(rawPrims.size)

        // First pass: filter road-blocking tree triangles and extract trunk base positions
        for (p in rawPrims) {
            if (p.meshName != "TreesAndFoliage") {
                result.add(p)
                continue
            }
            val matName = materials.getOrNull(p.materialIndex)?.name ?: ""
            val isTrunk = matName.contains("Trunk", ignoreCase = true) || matName.contains("Bark", ignoreCase = true) || matName.contains("Wood", ignoreCase = true)

            // Filter out triangles belonging to the road-blocking tree
            val keptIdx = ArrayList<Int>(p.indices.size)
            var t = 0
            while (t + 2 < p.indices.size) {
                val i0 = p.indices[t]
                val i1 = p.indices[t + 1]
                val i2 = p.indices[t + 2]
                t += 3
                val cx = (p.positions[i0 * 3] + p.positions[i1 * 3] + p.positions[i2 * 3]) / 3f
                val cz = (p.positions[i0 * 3 + 2] + p.positions[i1 * 3 + 2] + p.positions[i2 * 3 + 2]) / 3f
                val dx = cx - blockX
                val dz = cz - blockZ
                if (dx * dx + dz * dz < blockRadSq) continue
                keptIdx.add(i0); keptIdx.add(i1); keptIdx.add(i2)
            }
            val filteredIndices = keptIdx.toIntArray()

            if (isTrunk) {
                // Cluster trunk base vertices (y < 0.25m) into unique tree centers
                val seen = mutableListOf<Pair<Float, Float>>()
                val vertCount = p.positions.size / 3
                for (vi in 0 until vertCount) {
                    val x = p.positions[vi * 3]
                    val y = p.positions[vi * 3 + 1]
                    val z = p.positions[vi * 3 + 2]
                    if (y > 0.25f) continue
                    val bdx = x - blockX; val bdz = z - blockZ
                    if (bdx * bdx + bdz * bdz < blockRadSq) continue
                    if (seen.none { (sx, sz) -> (x - sx) * (x - sx) + (z - sz) * (z - sz) < 2.2f * 2.2f }) {
                        seen.add(Pair(x, z))
                    }
                }
                outTrunks.addAll(seen)
                result.add(p.copy(indices = filteredIndices))
            } else {
                // Recompute lush outward+upward normals for canopy leaves using nearest trunk as crown center
                val newNorms = p.normals.copyOf()
                result.add(p.copy(normals = newNorms, indices = filteredIndices))
            }
        }

        // Second pass: smooth Leaf0/Leaf1 canopy normals & winding around the extracted trunk centers
        if (outTrunks.isNotEmpty()) {
            for (ri in result.indices) {
                val p = result[ri]
                if (p.meshName != "TreesAndFoliage") continue
                val matName = materials.getOrNull(p.materialIndex)?.name ?: ""
                val isLeaf = matName.contains("Leaf", ignoreCase = true) || matName.contains("Foliage", ignoreCase = true)
                if (!isLeaf) continue

                val pos = p.positions
                val norms = p.normals
                val idx = p.indices
                val vc = pos.size / 3
                for (vi in 0 until vc) {
                    val x = pos[vi * 3]
                    val y = pos[vi * 3 + 1]
                    val z = pos[vi * 3 + 2]
                    var bestTx = x; var bestTz = z; var bestDSq = Float.MAX_VALUE
                    for (tr in outTrunks) {
                        val dSq = (x - tr.first) * (x - tr.first) + (z - tr.second) * (z - tr.second)
                        if (dSq < bestDSq) {
                            bestDSq = dSq; bestTx = tr.first; bestTz = tr.second
                        }
                    }
                    val crownY = 4.6f
                    var nx = x - bestTx
                    var ny = (y - crownY) * 0.85f + 2.35f // Strong sunlit upward bias
                    var nz = z - bestTz
                    val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
                    nx /= len; ny /= len; nz /= len
                    norms[vi * 3] = nx
                    norms[vi * 3 + 1] = ny
                    norms[vi * 3 + 2] = nz
                }

                // Fix flipped triangle winding relative to outward crown direction
                var t = 0
                while (t + 2 < idx.size) {
                    val a = idx[t] * 3; val b = idx[t + 1] * 3; val c = idx[t + 2] * 3
                    val ux = pos[b] - pos[a]; val uy = pos[b + 1] - pos[a + 1]; val uz = pos[b + 2] - pos[a + 2]
                    val vx = pos[c] - pos[a]; val vy = pos[c + 1] - pos[a + 1]; val vz = pos[c + 2] - pos[a + 2]
                    val fnx = uy * vz - uz * vy
                    val fny = uz * vx - ux * vz
                    val fnz = ux * vy - uy * vx
                    val anx = norms[a] + norms[b] + norms[c]
                    val any = norms[a + 1] + norms[b + 1] + norms[c + 1]
                    val anz = norms[a + 2] + norms[b + 2] + norms[c + 2]
                    if (fnx * anx + fny * any + fnz * anz < 0f) {
                        val tmp = idx[t + 1]; idx[t + 1] = idx[t + 2]; idx[t + 2] = tmp
                    }
                    t += 3
                }
            }
        }

        return result
    }
}
