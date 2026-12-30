package com.example.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class SimpleMesh(
    val positions: FloatArray,
    val normals: FloatArray,
    val indices: IntArray
)

object ProceduralGeometry {
    /**
     * Generates a unit box centered at (cx, cy, cz) with size (sx, sy, sz).
     */
    fun createBox(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float): SimpleMesh {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f
        val pos = floatArrayOf(
            // Front (+Z)
            cx - hx, cy - hy, cz + hz, cx + hx, cy - hy, cz + hz, cx + hx, cy + hy, cz + hz, cx - hx, cy + hy, cz + hz,
            // Back (-Z)
            cx + hx, cy - hy, cz - hz, cx - hx, cy - hy, cz - hz, cx - hx, cy + hy, cz - hz, cx + hx, cy + hy, cz - hz,
            // Right (+X)
            cx + hx, cy - hy, cz + hz, cx + hx, cy - hy, cz - hz, cx + hx, cy + hy, cz - hz, cx + hx, cy + hy, cz + hz,
            // Left (-X)
            cx - hx, cy - hy, cz - hz, cx - hx, cy - hy, cz + hz, cx - hx, cy + hy, cz + hz, cx - hx, cy + hy, cz - hz,
            // Top (+Y)
            cx - hx, cy + hy, cz + hz, cx + hx, cy + hy, cz + hz, cx + hx, cy + hy, cz - hz, cx - hx, cy + hy, cz - hz,
            // Bottom (-Y)
            cx - hx, cy - hy, cz - hz, cx + hx, cy - hy, cz - hz, cx + hx, cy - hy, cz + hz, cx - hx, cy - hy, cz + hz
        )
        val norm = floatArrayOf(
            0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f,
            0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f,
            1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f,
            -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f,
            0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f,
            0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f
        )
        val idx = IntArray(36)
        for (f in 0 until 6) {
            val v = f * 4
            val o = f * 6
            idx[o] = v; idx[o + 1] = v + 1; idx[o + 2] = v + 2
            idx[o + 3] = v; idx[o + 4] = v + 2; idx[o + 5] = v + 3
        }
        return SimpleMesh(pos, norm, idx)
    }

    /**
     * Generates a smooth UV sphere for the glowing City Orb collectible.
     */
    fun createSphere(radius: Float, stacks: Int = 14, slices: Int = 20): SimpleMesh {
        val pos = ArrayList<Float>()
        val norm = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (i in 0..stacks) {
            val v = i.toFloat() / stacks
            val phi = v * PI
            val sinP = sin(phi).toFloat()
            val cosP = cos(phi).toFloat()
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = u * 2.0 * PI
                val x = (cos(theta) * sinP).toFloat()
                val y = cosP
                val z = (sin(theta) * sinP).toFloat()
                pos.add(x * radius); pos.add(y * radius); pos.add(z * radius)
                norm.add(x); norm.add(y); norm.add(z)
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = i * stride + j
                val b = a + stride
                val c = b + 1
                val d = a + 1
                idx.add(a); idx.add(b); idx.add(d)
                idx.add(b); idx.add(c); idx.add(d)
            }
        }
        return SimpleMesh(pos.toFloatArray(), norm.toFloatArray(), idx.toIntArray())
    }

    /**
     * Generates a subtle compass ring halo around each collectible City Orb.
     */
    fun createTorus(majorR: Float, minorR: Float, segs: Int = 28, sides: Int = 8): SimpleMesh {
        val pos = ArrayList<Float>()
        val norm = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (i in 0..segs) {
            val u = (i.toFloat() / segs) * 2.0 * PI
            val cu = cos(u).toFloat()
            val su = sin(u).toFloat()
            for (j in 0..sides) {
                val v = (j.toFloat() / sides) * 2.0 * PI
                val cv = cos(v).toFloat()
                val sv = sin(v).toFloat()
                val x = (majorR + minorR * cv) * cu
                val y = minorR * sv
                val z = (majorR + minorR * cv) * su
                pos.add(x); pos.add(y); pos.add(z)
                norm.add(cv * cu); norm.add(sv); norm.add(cv * su)
            }
        }
        val stride = sides + 1
        for (i in 0 until segs) {
            for (j in 0 until sides) {
                val a = i * stride + j
                val b = a + stride
                idx.add(a); idx.add(b); idx.add(a + 1)
                idx.add(b); idx.add(b + 1); idx.add(a + 1)
            }
        }
        return SimpleMesh(pos.toFloatArray(), norm.toFloatArray(), idx.toIntArray())
    }

    /**
     * Generates a sky dome (inward-facing sphere) rendered behind the scene.
     */
    fun createSkyDome(radius: Float = 420f, stacks: Int = 12, slices: Int = 24): FloatArray {
        val verts = ArrayList<Float>()
        for (i in 0 until stacks) {
            val p0 = (i.toFloat() / stacks) * PI
            val p1 = ((i + 1).toFloat() / stacks) * PI
            for (j in 0 until slices) {
                val t0 = (j.toFloat() / slices) * 2.0 * PI
                val t1 = ((j + 1).toFloat() / slices) * 2.0 * PI
                fun v(p: Double, t: Double) {
                    verts.add((radius * sin(p) * cos(t)).toFloat())
                    verts.add((radius * cos(p)).toFloat())
                    verts.add((radius * sin(p) * sin(t)).toFloat())
                }
                v(p0, t0); v(p0, t1); v(p1, t0)
                v(p0, t1); v(p1, t1); v(p1, t0)
            }
        }
        return verts.toFloatArray()
    }
}
