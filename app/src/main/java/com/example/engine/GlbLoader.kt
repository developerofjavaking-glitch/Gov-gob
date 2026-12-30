package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.Matrix
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

enum class GlbAlphaMode {
    OPAQUE, MASK, BLEND
}

data class GlbMaterial(
    val name: String,
    val baseColor: FloatArray, // RGBA
    val metallic: Float,
    val roughness: Float,
    val emissive: FloatArray, // RGB
    val alphaBlend: Boolean,
    val textureIndex: Int, // -1 if none
    val alphaMode: GlbAlphaMode = if (alphaBlend) GlbAlphaMode.BLEND else GlbAlphaMode.OPAQUE,
    val alphaCutoff: Float = 0.5f
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GlbMaterial) return false
        return name == other.name &&
            baseColor.contentEquals(other.baseColor) &&
            metallic == other.metallic &&
            roughness == other.roughness &&
            emissive.contentEquals(other.emissive) &&
            alphaBlend == other.alphaBlend &&
            textureIndex == other.textureIndex &&
            alphaMode == other.alphaMode &&
            alphaCutoff == other.alphaCutoff
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + baseColor.contentHashCode()
        result = 31 * result + metallic.hashCode()
        result = 31 * result + roughness.hashCode()
        result = 31 * result + emissive.contentHashCode()
        result = 31 * result + alphaBlend.hashCode()
        result = 31 * result + textureIndex
        result = 31 * result + alphaMode.hashCode()
        result = 31 * result + alphaCutoff.hashCode()
        return result
    }
}

data class GlbPrimitive(
    val meshName: String,
    val materialIndex: Int,
    val positions: FloatArray,
    val normals: FloatArray,
    val uvs: FloatArray,
    val indices: IntArray,
    val isWater: Boolean
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GlbPrimitive) return false
        return meshName == other.meshName &&
            materialIndex == other.materialIndex &&
            positions.contentEquals(other.positions) &&
            normals.contentEquals(other.normals) &&
            uvs.contentEquals(other.uvs) &&
            indices.contentEquals(other.indices) &&
            isWater == other.isWater
    }

    override fun hashCode(): Int {
        var result = meshName.hashCode()
        result = 31 * result + materialIndex
        result = 31 * result + positions.contentHashCode()
        result = 31 * result + normals.contentHashCode()
        result = 31 * result + uvs.contentHashCode()
        result = 31 * result + indices.contentHashCode()
        result = 31 * result + isWater.hashCode()
        return result
    }
}

data class GlbCityScene(
    val textures: List<Bitmap>,
    val materials: List<GlbMaterial>,
    val primitives: List<GlbPrimitive>,
    val treeTrunks: List<Pair<Float, Float>> = emptyList()
) {
    private val bitmapLock = Any()
    @Volatile private var disposed = false

    /**
     * Thread-safely accesses texture bitmaps (e.g., on the GL thread during upload).
     * Skips uploading if the scene has already been disposed by ViewModel cleanup.
     */
    inline fun useTextures(block: (List<Bitmap>) -> Unit) {
        synchronized(getBitmapLock()) {
            if (isDisposed()) return
            block(textures)
        }
    }

    fun getBitmapLock(): Any = bitmapLock
    fun isDisposed(): Boolean = disposed

    fun markDisposedAndRecycle() {
        synchronized(bitmapLock) {
            disposed = true
            recycleBitmapsLocked()
        }
    }

    fun recycleBitmaps() {
        synchronized(bitmapLock) {
            recycleBitmapsLocked()
        }
    }

    private fun recycleBitmapsLocked() {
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

    // Asset-specific road-blocking tree exclusion zone for big_city_unity_map.glb (ROAD_X = 118)
    private val CITY_MAP_ROAD_EXCLUSIONS = listOf(
        Triple(117.3f, -13.0f, 4.6f)
    )

    fun loadFromAssets(context: Context, assetName: String): GlbCityScene {
        val raw = context.assets.open(assetName).use { it.readBytes() }
        require(raw.size >= 12) { "GLB file truncated: missing 12-byte header" }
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
            require(chunkLen >= 0) { "Negative GLB chunk length: $chunkLen" }
            val chunkEnd = chunkStart.toLong() + chunkLen.toLong()
            require(chunkEnd <= raw.size.toLong()) {
                "GLB chunk overflows file size ($chunkEnd > ${raw.size})"
            }
            when (chunkType) {
                CHUNK_JSON -> {
                    jsonText = String(raw, chunkStart, chunkLen, Charsets.UTF_8)
                }
                CHUNK_BIN -> {
                    binOffset = chunkStart
                    binLength = chunkLen
                }
            }
            buf.position(chunkEnd.toInt())
        }

        require(jsonText != null && binLength > 0) { "GLB missing JSON or BIN chunk" }
        val binEnd = binOffset.toLong() + binLength.toLong()
        require(binEnd <= raw.size.toLong()) { "GLB BIN chunk exceeds file size" }

        val root = JSONObject(jsonText)
        val bufferViews = root.getJSONArray("bufferViews")
        val accessors = root.getJSONArray("accessors")

        // Decode embedded textures with strict bounds checking
        val textures = mutableListOf<Bitmap>()
        val imagesArr = root.optJSONArray("images")
        val texArr = root.optJSONArray("textures")
        if (imagesArr != null) {
            val decodedImages = ArrayList<Bitmap?>(imagesArr.length())
            for (i in 0 until imagesArr.length()) {
                val imgObj = imagesArr.getJSONObject(i)
                val bvIdx = imgObj.optInt("bufferView", -1)
                if (bvIdx !in 0 until bufferViews.length()) {
                    decodedImages.add(null)
                    continue
                }
                val bv = bufferViews.getJSONObject(bvIdx)
                val bvOffset = bv.optInt("byteOffset", 0)
                val len = bv.optInt("byteLength", 0)
                val offLong = binOffset.toLong() + bvOffset.toLong()
                if (bvOffset < 0 || len <= 0 || offLong + len.toLong() > binEnd) {
                    decodedImages.add(null)
                    continue
                }
                val opts = BitmapFactory.Options().apply {
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = BitmapFactory.decodeByteArray(raw, offLong.toInt(), len, opts)
                    ?: error("Failed to decode embedded texture $i")
                decodedImages.add(bmp)
            }
            if (texArr != null) {
                for (i in 0 until texArr.length()) {
                    val texObj = texArr.getJSONObject(i)
                    val srcIdx = if (texObj.has("source")) texObj.optInt("source", -1) else -1
                    val bmp = decodedImages.getOrNull(srcIdx)
                    if (bmp != null) {
                        textures.add(bmp)
                    } else if (srcIdx !in decodedImages.indices) {
                        error("Texture $i references out-of-bounds image source index $srcIdx")
                    } else {
                        error("Texture $i references missing/invalid image bufferView at source $srcIdx")
                    }
                }
            } else {
                decodedImages.filterNotNullTo(textures)
            }
        }

        // Parse PBR materials with alphaMode OPAQUE / MASK / BLEND + bounds validation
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
                    if (texInfo != null && texInfo.has("index")) {
                        val candidate = texInfo.optInt("index", -1)
                        texIndex = if (candidate in textures.indices) candidate else -1
                    }
                }
                val em = floatArrayOf(0f, 0f, 0f)
                val emArr = m.optJSONArray("emissiveFactor")
                if (emArr != null) {
                    for (c in 0 until 3.coerceAtMost(emArr.length())) {
                        em[c] = emArr.getDouble(c).toFloat()
                    }
                }
                val alphaMode = when (m.optString("alphaMode", "OPAQUE").uppercase()) {
                    "BLEND" -> GlbAlphaMode.BLEND
                    "MASK" -> GlbAlphaMode.MASK
                    else -> GlbAlphaMode.OPAQUE
                }
                val alphaCutoff = m.optDouble("alphaCutoff", 0.5).toFloat().coerceIn(0f, 1f)
                materials.add(
                    GlbMaterial(
                        name = name,
                        baseColor = baseColor,
                        metallic = metallic,
                        roughness = roughness,
                        emissive = em,
                        alphaBlend = alphaMode == GlbAlphaMode.BLEND,
                        textureIndex = texIndex,
                        alphaMode = alphaMode,
                        alphaCutoff = alphaCutoff
                    )
                )
            }
        }

        // Helper to read float accessor with bounds validation
        fun readFloatAccessor(accIdx: Int, components: Int): FloatArray {
            require(accIdx in 0 until accessors.length()) { "Accessor index out of bounds: $accIdx" }
            val acc = accessors.getJSONObject(accIdx)
            val bvIdx = acc.getInt("bufferView")
            require(bvIdx in 0 until bufferViews.length()) { "BufferView index out of bounds: $bvIdx" }
            val bv = bufferViews.getJSONObject(bvIdx)
            val count = acc.getInt("count")
            require(count >= 0) { "Negative accessor count: $count" }
            val byteStride = bv.optInt("byteStride", 0).let { if (it == 0) components * 4 else it }
            val startLong = binOffset.toLong() + bv.optInt("byteOffset", 0).toLong() + acc.optInt("byteOffset", 0).toLong()
            val compType = acc.getInt("componentType")
            require(compType == COMP_FLOAT) { "Expected FLOAT accessor, got $compType" }
            val requiredEnd = if (count == 0) startLong else startLong + (count - 1).toLong() * byteStride.toLong() + (components * 4).toLong()
            require(startLong >= binOffset.toLong() && requiredEnd <= binEnd) {
                "Float accessor $accIdx exceeds BIN chunk bounds ($requiredEnd > $binEnd)"
            }
            val out = FloatArray(count * components)
            for (i in 0 until count) {
                var p = (startLong + i.toLong() * byteStride.toLong()).toInt()
                for (c in 0 until components) {
                    out[i * components + c] = buf.getFloat(p)
                    p += 4
                }
            }
            return out
        }

        // Helper to read index accessor with bounds validation
        fun readIndexAccessor(accIdx: Int): IntArray {
            require(accIdx in 0 until accessors.length()) { "Index accessor out of bounds: $accIdx" }
            val acc = accessors.getJSONObject(accIdx)
            val bvIdx = acc.getInt("bufferView")
            require(bvIdx in 0 until bufferViews.length()) { "Index bufferView out of bounds: $bvIdx" }
            val bv = bufferViews.getJSONObject(bvIdx)
            val count = acc.getInt("count")
            require(count >= 0) { "Negative index accessor count: $count" }
            val startLong = binOffset.toLong() + bv.optInt("byteOffset", 0).toLong() + acc.optInt("byteOffset", 0).toLong()
            val compType = acc.getInt("componentType")
            val elemSize = when (compType) {
                COMP_UNSIGNED_INT -> 4L
                COMP_UNSIGNED_SHORT -> 2L
                COMP_UNSIGNED_BYTE -> 1L
                else -> error("Unsupported index component type: $compType")
            }
            val requiredEnd = startLong + count.toLong() * elemSize
            require(startLong >= binOffset.toLong() && requiredEnd <= binEnd) {
                "Index accessor $accIdx exceeds BIN chunk bounds ($requiredEnd > $binEnd)"
            }
            val start = startLong.toInt()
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
            }
            return out
        }

        val meshesArr = root.getJSONArray("meshes")
        val primitives = mutableListOf<GlbPrimitive>()

        fun appendMesh(meshIdx: Int, worldMatrix: FloatArray) {
            if (meshIdx !in 0 until meshesArr.length()) return
            val meshObj = meshesArr.getJSONObject(meshIdx)
            val meshName = meshObj.optString("name", "Mesh_$meshIdx")
            val primsArr = meshObj.getJSONArray("primitives")
            val isIdentity = isIdentityMatrix(worldMatrix)

            for (pi in 0 until primsArr.length()) {
                val prim = primsArr.getJSONObject(pi)
                val attrs = prim.getJSONObject("attributes")
                val rawPos = readFloatAccessor(attrs.getInt("POSITION"), 3)
                val rawNorm = if (attrs.has("NORMAL")) {
                    readFloatAccessor(attrs.getInt("NORMAL"), 3)
                } else {
                    FloatArray(rawPos.size) { if (it % 3 == 1) 1f else 0f }
                }
                val uvs = if (attrs.has("TEXCOORD_0")) {
                    readFloatAccessor(attrs.getInt("TEXCOORD_0"), 2)
                } else {
                    FloatArray((rawPos.size / 3) * 2)
                }
                val rawIdx = if (prim.has("indices")) {
                    readIndexAccessor(prim.getInt("indices"))
                } else {
                    IntArray(rawPos.size / 3) { it }
                }

                val pos: FloatArray
                val norm: FloatArray
                val idx: IntArray
                if (isIdentity) {
                    pos = rawPos
                    norm = rawNorm
                    idx = rawIdx
                } else {
                    pos = transformPositions(rawPos, worldMatrix)
                    norm = transformNormals(rawNorm, worldMatrix)
                    idx = if (upper3x3Det(worldMatrix) < 0f) flipTriangleWinding(rawIdx) else rawIdx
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

        // Traverse active glTF scene node hierarchy so node TRS & matrix transforms are applied accurately
        val scenesArr = root.optJSONArray("scenes")
        val nodesArr = root.optJSONArray("nodes")
        if (scenesArr != null && nodesArr != null && scenesArr.length() > 0) {
            val activeSceneIdx = root.optInt("scene", 0).coerceIn(0, scenesArr.length() - 1)
            val rootNodes = scenesArr.getJSONObject(activeSceneIdx).optJSONArray("nodes")
            val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
            val visited = HashSet<Int>()

            fun visitNode(nodeIdx: Int, parentWorld: FloatArray) {
                if (nodeIdx !in 0 until nodesArr.length() || !visited.add(nodeIdx)) return
                val nodeObj = nodesArr.getJSONObject(nodeIdx)
                val local = readNodeLocalMatrix(nodeObj)
                val world = FloatArray(16)
                Matrix.multiplyMM(world, 0, parentWorld, 0, local, 0)
                if (nodeObj.has("mesh")) {
                    appendMesh(nodeObj.optInt("mesh", -1), world)
                }
                val children = nodeObj.optJSONArray("children")
                if (children != null) {
                    for (ci in 0 until children.length()) {
                        visitNode(children.getInt(ci), world)
                    }
                }
                visited.remove(nodeIdx)
            }

            if (rootNodes != null) {
                for (ri in 0 until rootNodes.length()) {
                    visitNode(rootNodes.getInt(ri), identity)
                }
            }
        } else {
            val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
            for (mi in 0 until meshesArr.length()) {
                appendMesh(mi, identity)
            }
        }

        val roadExclusions = if (assetName.endsWith("big_city_unity_map.glb", ignoreCase = true)) {
            CITY_MAP_ROAD_EXCLUSIONS
        } else {
            emptyList()
        }

        val extractedTrunks = mutableListOf<Pair<Float, Float>>()
        val cleanedPrimitives = processTreesAndFoliage(primitives, materials, extractedTrunks, roadExclusions)

        return GlbCityScene(
            textures = textures,
            materials = materials,
            primitives = cleanedPrimitives,
            treeTrunks = extractedTrunks
        )
    }

    private fun readNodeLocalMatrix(nodeObj: JSONObject): FloatArray {
        val m = FloatArray(16)
        Matrix.setIdentityM(m, 0)
        val matArr = nodeObj.optJSONArray("matrix")
        if (matArr != null && matArr.length() == 16) {
            for (i in 0 until 16) m[i] = matArr.getDouble(i).toFloat()
            return m
        }
        val tArr = nodeObj.optJSONArray("translation")
        if (tArr != null && tArr.length() >= 3) {
            Matrix.translateM(m, 0, tArr.getDouble(0).toFloat(), tArr.getDouble(1).toFloat(), tArr.getDouble(2).toFloat())
        }
        val rArr = nodeObj.optJSONArray("rotation")
        if (rArr != null && rArr.length() >= 4) {
            val rot = quatToMatrix(
                rArr.getDouble(0).toFloat(),
                rArr.getDouble(1).toFloat(),
                rArr.getDouble(2).toFloat(),
                rArr.getDouble(3).toFloat()
            )
            val tmp = FloatArray(16)
            Matrix.multiplyMM(tmp, 0, m, 0, rot, 0)
            System.arraycopy(tmp, 0, m, 0, 16)
        }
        val sArr = nodeObj.optJSONArray("scale")
        if (sArr != null && sArr.length() >= 3) {
            Matrix.scaleM(m, 0, sArr.getDouble(0).toFloat(), sArr.getDouble(1).toFloat(), sArr.getDouble(2).toFloat())
        }
        return m
    }

    private fun quatToMatrix(qx: Float, qy: Float, qz: Float, qw: Float): FloatArray {
        val len = sqrt(qx * qx + qy * qy + qz * qz + qw * qw).coerceAtLeast(1e-6f)
        val x = qx / len; val y = qy / len; val z = qz / len; val w = qw / len
        val xx = x * x; val yy = y * y; val zz = z * z
        val xy = x * y; val xz = x * z; val yz = y * z
        val wx = w * x; val wy = w * y; val wz = w * z
        return floatArrayOf(
            1f - 2f * (yy + zz), 2f * (xy + wz),      2f * (xz - wy),      0f,
            2f * (xy - wz),      1f - 2f * (xx + zz), 2f * (yz + wx),      0f,
            2f * (xz + wy),      2f * (yz - wx),      1f - 2f * (xx + yy), 0f,
            0f,                  0f,                  0f,                  1f
        )
    }

    private fun isIdentityMatrix(m: FloatArray): Boolean {
        for (i in 0 until 16) {
            val expected = if (i % 5 == 0) 1f else 0f
            if (abs(m[i] - expected) > 1e-5f) return false
        }
        return true
    }

    private fun upper3x3Det(m: FloatArray): Float {
        return m[0] * (m[5] * m[10] - m[6] * m[9]) -
            m[4] * (m[1] * m[10] - m[2] * m[9]) +
            m[8] * (m[1] * m[6] - m[2] * m[5])
    }

    private fun transformPositions(raw: FloatArray, m: FloatArray): FloatArray {
        val out = FloatArray(raw.size)
        var i = 0
        while (i + 2 < raw.size) {
            val x = raw[i]; val y = raw[i + 1]; val z = raw[i + 2]
            out[i]     = m[0] * x + m[4] * y + m[8] * z + m[12]
            out[i + 1] = m[1] * x + m[5] * y + m[9] * z + m[13]
            out[i + 2] = m[2] * x + m[6] * y + m[10] * z + m[14]
            i += 3
        }
        return out
    }

    private fun transformNormals(raw: FloatArray, m: FloatArray): FloatArray {
        // Compute inverse-transpose of column-major upper 3x3 so non-uniform scales stay correct
        val det = upper3x3Det(m)
        val useInvT = abs(det) > 1e-6f
        val invT00 = if (useInvT) (m[5] * m[10] - m[6] * m[9]) / det else m[0]
        val invT01 = if (useInvT) -(m[1] * m[10] - m[2] * m[9]) / det else m[4]
        val invT02 = if (useInvT) (m[1] * m[6] - m[2] * m[5]) / det else m[8]
        val invT10 = if (useInvT) -(m[4] * m[10] - m[6] * m[8]) / det else m[1]
        val invT11 = if (useInvT) (m[0] * m[10] - m[2] * m[8]) / det else m[5]
        val invT12 = if (useInvT) -(m[0] * m[6] - m[2] * m[4]) / det else m[9]
        val invT20 = if (useInvT) (m[4] * m[9] - m[5] * m[8]) / det else m[2]
        val invT21 = if (useInvT) -(m[0] * m[9] - m[1] * m[8]) / det else m[6]
        val invT22 = if (useInvT) (m[0] * m[5] - m[1] * m[4]) / det else m[10]

        val out = FloatArray(raw.size)
        var i = 0
        while (i + 2 < raw.size) {
            val x = raw[i]; val y = raw[i + 1]; val z = raw[i + 2]
            val nx = invT00 * x + invT01 * y + invT02 * z
            val ny = invT10 * x + invT11 * y + invT12 * z
            val nz = invT20 * x + invT21 * y + invT22 * z
            val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            out[i] = nx / len; out[i + 1] = ny / len; out[i + 2] = nz / len
            i += 3
        }
        return out
    }

    private fun flipTriangleWinding(raw: IntArray): IntArray {
        val out = raw.copyOf()
        var t = 0
        while (t + 2 < out.size) {
            val tmp = out[t + 1]; out[t + 1] = out[t + 2]; out[t + 2] = tmp
            t += 3
        }
        return out
    }

    /**
     * Cleans tree/foliage meshes:
     * 1. Removes triangles falling inside asset-specific road exclusion zones (e.g., ROAD_X = 118 blocker in big_city_unity_map.glb).
     * 2. Deduplicates trunk base (x, z) coordinates GLOBALLY across all trunk primitives for cylindrical collision.
     * 3. Recomputes smooth outward+upward canopy normals using the actual leaf vertical centroid (not a hardcoded height)
     *    and fixes any inward-wound canopy triangles.
     */
    private fun processTreesAndFoliage(
        rawPrims: List<GlbPrimitive>,
        materials: List<GlbMaterial>,
        outTrunks: MutableList<Pair<Float, Float>>,
        roadExclusions: List<Triple<Float, Float, Float>>
    ): List<GlbPrimitive> {
        val result = ArrayList<GlbPrimitive>(rawPrims.size)
        // Global deduplication across ALL trunk primitives (fixes duplicate trunk bug)
        val seenTrunks = mutableListOf<Pair<Float, Float>>()

        fun isExcluded(x: Float, z: Float): Boolean {
            for ((ex, ez, r) in roadExclusions) {
                val dx = x - ex; val dz = z - ez
                if (dx * dx + dz * dz < r * r) return true
            }
            return false
        }

        fun isTreeMesh(meshName: String): Boolean {
            return meshName == "TreesAndFoliage" ||
                meshName.contains("Tree", ignoreCase = true) ||
                meshName.contains("Foliage", ignoreCase = true)
        }

        // First pass: filter road-blocking tree triangles and globally deduplicate trunk base centers
        for (p in rawPrims) {
            if (!isTreeMesh(p.meshName)) {
                result.add(p)
                continue
            }
            val matName = materials.getOrNull(p.materialIndex)?.name ?: ""
            val isTrunk = matName.contains("Trunk", ignoreCase = true) ||
                matName.contains("Bark", ignoreCase = true) ||
                matName.contains("Wood", ignoreCase = true)

            val filteredIndices = if (roadExclusions.isEmpty()) {
                p.indices
            } else {
                val keptIdx = ArrayList<Int>(p.indices.size)
                var t = 0
                while (t + 2 < p.indices.size) {
                    val i0 = p.indices[t]
                    val i1 = p.indices[t + 1]
                    val i2 = p.indices[t + 2]
                    t += 3
                    val cx = (p.positions[i0 * 3] + p.positions[i1 * 3] + p.positions[i2 * 3]) / 3f
                    val cz = (p.positions[i0 * 3 + 2] + p.positions[i1 * 3 + 2] + p.positions[i2 * 3 + 2]) / 3f
                    if (isExcluded(cx, cz)) continue
                    keptIdx.add(i0); keptIdx.add(i1); keptIdx.add(i2)
                }
                keptIdx.toIntArray()
            }

            if (isTrunk) {
                val vertCount = p.positions.size / 3
                for (vi in 0 until vertCount) {
                    val x = p.positions[vi * 3]
                    val y = p.positions[vi * 3 + 1]
                    val z = p.positions[vi * 3 + 2]
                    if (y > 0.25f) continue
                    if (isExcluded(x, z)) continue
                    if (seenTrunks.none { (sx, sz) -> (x - sx) * (x - sx) + (z - sz) * (z - sz) < 2.2f * 2.2f }) {
                        seenTrunks.add(Pair(x, z))
                    }
                }
                result.add(p.copy(indices = filteredIndices))
            } else {
                result.add(p.copy(normals = p.normals.copyOf(), indices = filteredIndices))
            }
        }
        outTrunks.addAll(seenTrunks)

        // Second pass: smooth foliage canopy normals & winding using derived crown height
        if (seenTrunks.isNotEmpty()) {
            for (ri in result.indices) {
                val p = result[ri]
                if (!isTreeMesh(p.meshName)) continue
                val matName = materials.getOrNull(p.materialIndex)?.name ?: ""
                val isLeaf = matName.contains("Leaf", ignoreCase = true) ||
                    matName.contains("Foliage", ignoreCase = true)
                if (!isLeaf) continue

                val pos = p.positions
                val norms = p.normals
                val idx = p.indices
                val vc = pos.size / 3
                if (vc == 0) continue

                // Compute data-driven crown center Y from the actual leaf geometry
                var sumY = 0f
                for (vi in 0 until vc) sumY += pos[vi * 3 + 1]
                val crownY = sumY / vc

                for (vi in 0 until vc) {
                    val x = pos[vi * 3]
                    val y = pos[vi * 3 + 1]
                    val z = pos[vi * 3 + 2]
                    var bestTx = x; var bestTz = z; var bestDSq = Float.MAX_VALUE
                    for (tr in seenTrunks) {
                        val dSq = (x - tr.first) * (x - tr.first) + (z - tr.second) * (z - tr.second)
                        if (dSq < bestDSq) {
                            bestDSq = dSq; bestTx = tr.first; bestTz = tr.second
                        }
                    }
                    var nx = x - bestTx
                    var ny = (y - crownY) * 0.85f + 2.35f
                    var nz = z - bestTz
                    val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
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
