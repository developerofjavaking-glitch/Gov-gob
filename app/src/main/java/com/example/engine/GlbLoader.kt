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
    val primitives: List<GlbPrimitive>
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

        return GlbCityScene(textures = textures, materials = materials, primitives = primitives)
    }
}
