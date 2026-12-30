package com.example.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class SimpleMeshBuilder {
    private val pos = ArrayList<Float>()
    private val norm = ArrayList<Float>()
    private val idx = ArrayList<Int>()

    fun addBox(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, tiltXRad: Float = 0f) {
        val hx = sx * 0.5f
        val hy = sy * 0.5f
        val hz = sz * 0.5f
        val ct = cos(tiltXRad.toDouble()).toFloat()
        val st = sin(tiltXRad.toDouble()).toFloat()

        fun rotPush(lx: Float, ly: Float, lz: Float, nx: Float, ny: Float, nz: Float) {
            val ry = ly * ct - lz * st
            val rz = ly * st + lz * ct
            val rny = ny * ct - nz * st
            val rnz = ny * st + nz * ct
            pos.add(cx + lx); pos.add(cy + ry); pos.add(cz + rz)
            norm.add(nx); norm.add(rny); norm.add(rnz)
        }

        val faces = arrayOf(
            // front +Z
            arrayOf(floatArrayOf(-hx, -hy, hz), floatArrayOf(hx, -hy, hz), floatArrayOf(hx, hy, hz), floatArrayOf(-hx, hy, hz), floatArrayOf(0f, 0f, 1f)),
            // back -Z
            arrayOf(floatArrayOf(hx, -hy, -hz), floatArrayOf(-hx, -hy, -hz), floatArrayOf(-hx, hy, -hz), floatArrayOf(hx, hy, -hz), floatArrayOf(0f, 0f, -1f)),
            // right +X
            arrayOf(floatArrayOf(hx, -hy, hz), floatArrayOf(hx, -hy, -hz), floatArrayOf(hx, hy, -hz), floatArrayOf(hx, hy, hz), floatArrayOf(1f, 0f, 0f)),
            // left -X
            arrayOf(floatArrayOf(-hx, -hy, -hz), floatArrayOf(-hx, -hy, hz), floatArrayOf(-hx, hy, hz), floatArrayOf(-hx, hy, -hz), floatArrayOf(-1f, 0f, 0f)),
            // top +Y
            arrayOf(floatArrayOf(-hx, hy, hz), floatArrayOf(hx, hy, hz), floatArrayOf(hx, hy, -hz), floatArrayOf(-hx, hy, -hz), floatArrayOf(0f, 1f, 0f)),
            // bottom -Y
            arrayOf(floatArrayOf(-hx, -hy, -hz), floatArrayOf(hx, -hy, -hz), floatArrayOf(hx, -hy, hz), floatArrayOf(-hx, -hy, hz), floatArrayOf(0f, -1f, 0f))
        )
        for (f in faces) {
            val base = pos.size / 3
            val n = f[4]
            for (k in 0..3) {
                val p = f[k]
                rotPush(p[0], p[1], p[2], n[0], n[1], n[2])
            }
            idx.add(base); idx.add(base + 1); idx.add(base + 2)
            idx.add(base); idx.add(base + 2); idx.add(base + 3)
        }
    }

    /**
     * Adds a tapered box (wider at bottom or narrower at top/front) for sculpted car hoods, canopies, and limbs.
     */
    fun addTaperedBox(
        cx: Float, cy: Float, cz: Float,
        bottomW: Float, bottomL: Float,
        topW: Float, topL: Float,
        height: Float,
        topOffsetZ: Float = 0f
    ) {
        val bhx = bottomW * 0.5f; val bhz = bottomL * 0.5f
        val thx = topW * 0.5f; val thz = topL * 0.5f
        val hy = height * 0.5f
        val b0 = floatArrayOf(cx - bhx, cy - hy, cz + bhz)
        val b1 = floatArrayOf(cx + bhx, cy - hy, cz + bhz)
        val b2 = floatArrayOf(cx + bhx, cy - hy, cz - bhz)
        val b3 = floatArrayOf(cx - bhx, cy - hy, cz - bhz)
        val t0 = floatArrayOf(cx - thx, cy + hy, cz + thz + topOffsetZ)
        val t1 = floatArrayOf(cx + thx, cy + hy, cz + thz + topOffsetZ)
        val t2 = floatArrayOf(cx + thx, cy + hy, cz - thz + topOffsetZ)
        val t3 = floatArrayOf(cx - thx, cy + hy, cz - thz + topOffsetZ)

        fun quad(p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray) {
            val ux = p1[0] - p0[0]; val uy = p1[1] - p0[1]; val uz = p1[2] - p0[2]
            val vx = p3[0] - p0[0]; val vy = p3[1] - p0[1]; val vz = p3[2] - p0[2]
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val l = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            nx /= l; ny /= l; nz /= l
            val base = pos.size / 3
            for (p in arrayOf(p0, p1, p2, p3)) {
                pos.add(p[0]); pos.add(p[1]); pos.add(p[2])
                norm.add(nx); norm.add(ny); norm.add(nz)
            }
            idx.add(base); idx.add(base + 1); idx.add(base + 2)
            idx.add(base); idx.add(base + 2); idx.add(base + 3)
        }
        quad(b0, b1, t1, t0) // front
        quad(b2, b3, t3, t2) // back
        quad(b1, b2, t2, t1) // right
        quad(b3, b0, t0, t3) // left
        quad(t0, t1, t2, t3) // top
        quad(b3, b2, b1, b0) // bottom
    }

    /**
     * Adds a cylinder aligned along X axis (for car/auto wheels & axles) or Y axis (for bollards, torsos, limbs).
     */
    fun addCylinderX(cx: Float, cy: Float, cz: Float, radius: Float, width: Float, segs: Int = 14) {
        val hx = width * 0.5f
        val base = pos.size / 3
        // Side wall
        for (i in 0..segs) {
            val a = (i.toFloat() / segs) * 2.0 * PI
            val sy = sin(a).toFloat()
            val sz = cos(a).toFloat()
            pos.add(cx - hx); pos.add(cy + sy * radius); pos.add(cz + sz * radius)
            norm.add(0f); norm.add(sy); norm.add(sz)
            pos.add(cx + hx); pos.add(cy + sy * radius); pos.add(cz + sz * radius)
            norm.add(0f); norm.add(sy); norm.add(sz)
        }
        for (i in 0 until segs) {
            val v = base + i * 2
            idx.add(v); idx.add(v + 2); idx.add(v + 1)
            idx.add(v + 1); idx.add(v + 2); idx.add(v + 3)
        }
        // Caps
        val cLeft = pos.size / 3
        pos.add(cx - hx); pos.add(cy); pos.add(cz); norm.add(-1f); norm.add(0f); norm.add(0f)
        for (i in 0..segs) {
            val a = (i.toFloat() / segs) * 2.0 * PI
            pos.add(cx - hx); pos.add(cy + sin(a).toFloat() * radius); pos.add(cz + cos(a).toFloat() * radius)
            norm.add(-1f); norm.add(0f); norm.add(0f)
        }
        for (i in 1..segs) { idx.add(cLeft); idx.add(cLeft + i + 1); idx.add(cLeft + i) }

        val cRight = pos.size / 3
        pos.add(cx + hx); pos.add(cy); pos.add(cz); norm.add(1f); norm.add(0f); norm.add(0f)
        for (i in 0..segs) {
            val a = (i.toFloat() / segs) * 2.0 * PI
            pos.add(cx + hx); pos.add(cy + sin(a).toFloat() * radius); pos.add(cz + cos(a).toFloat() * radius)
            norm.add(1f); norm.add(0f); norm.add(0f)
        }
        for (i in 1..segs) { idx.add(cRight); idx.add(cRight + i); idx.add(cRight + i + 1) }
    }

    fun addCylinderY(cx: Float, cy: Float, cz: Float, rBottom: Float, rTop: Float, height: Float, segs: Int = 12) {
        val hy = height * 0.5f
        val base = pos.size / 3
        for (i in 0..segs) {
            val a = (i.toFloat() / segs) * 2.0 * PI
            val sx = cos(a).toFloat()
            val sz = sin(a).toFloat()
            pos.add(cx + sx * rBottom); pos.add(cy - hy); pos.add(cz + sz * rBottom)
            norm.add(sx); norm.add(0.15f); norm.add(sz)
            pos.add(cx + sx * rTop); pos.add(cy + hy); pos.add(cz + sz * rTop)
            norm.add(sx); norm.add(0.15f); norm.add(sz)
        }
        for (i in 0 until segs) {
            val v = base + i * 2
            idx.add(v); idx.add(v + 1); idx.add(v + 2)
            idx.add(v + 1); idx.add(v + 3); idx.add(v + 2)
        }
        val cTop = pos.size / 3
        pos.add(cx); pos.add(cy + hy); pos.add(cz); norm.add(0f); norm.add(1f); norm.add(0f)
        for (i in 0..segs) {
            val a = (i.toFloat() / segs) * 2.0 * PI
            pos.add(cx + cos(a).toFloat() * rTop); pos.add(cy + hy); pos.add(cz + sin(a).toFloat() * rTop)
            norm.add(0f); norm.add(1f); norm.add(0f)
        }
        for (i in 1..segs) { idx.add(cTop); idx.add(cTop + i + 1); idx.add(cTop + i) }
    }

    fun addSphere(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, stacks: Int = 10, slices: Int = 14) {
        val base = pos.size / 3
        for (i in 0..stacks) {
            val phi = (i.toFloat() / stacks) * PI
            val sp = sin(phi).toFloat()
            val cp = cos(phi).toFloat()
            for (j in 0..slices) {
                val theta = (j.toFloat() / slices) * 2.0 * PI
                val x = (cos(theta) * sp).toFloat()
                val z = (sin(theta) * sp).toFloat()
                pos.add(cx + x * rx); pos.add(cy + cp * ry); pos.add(cz + z * rz)
                norm.add(x); norm.add(cp); norm.add(z)
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = base + i * stride + j
                val b = a + stride
                idx.add(a); idx.add(b); idx.add(a + 1)
                idx.add(b); idx.add(b + 1); idx.add(a + 1)
            }
        }
    }

    fun build(): SimpleMesh = SimpleMesh(pos.toFloatArray(), norm.toFloatArray(), idx.toIntArray())
}

object DetailedModels {
    // ── SPORTS CAR ─────────────────────────────────────────────────────────
    fun sportsCarBody(): SimpleMesh = SimpleMeshBuilder().apply {
        // Low-slung main fuselage
        addBox(0f, 0.54f, 0f, 2.04f, 0.44f, 4.30f)
        // Sculpted sloping aerodynamic hood
        addTaperedBox(0f, 0.80f, 1.15f, 1.98f, 1.95f, 1.76f, 1.55f, 0.28f, -0.15f)
        // Sculpted front/rear fenders
        addBox(-0.84f, 0.80f, 1.32f, 0.40f, 0.22f, 1.15f)
        addBox(0.84f, 0.80f, 1.32f, 0.40f, 0.22f, 1.15f)
        addBox(-0.84f, 0.82f, -1.28f, 0.42f, 0.26f, 1.25f)
        addBox(0.84f, 0.82f, -1.28f, 0.42f, 0.26f, 1.25f)
        // Fastback roof shell
        addTaperedBox(0f, 1.28f, -0.25f, 1.66f, 2.25f, 1.34f, 1.35f, 0.44f, -0.12f)
        // Side mirrors
        addBox(-1.08f, 1.00f, 0.48f, 0.26f, 0.12f, 0.16f)
        addBox(1.08f, 1.00f, 0.48f, 0.26f, 0.12f, 0.16f)
        // Rear GT spoiler wing + dual uprights
        addBox(-0.62f, 1.08f, -1.96f, 0.08f, 0.30f, 0.22f)
        addBox(0.62f, 1.08f, -1.96f, 0.08f, 0.30f, 0.22f)
        addBox(0f, 1.24f, -2.02f, 1.98f, 0.07f, 0.38f, -0.12f)
        // Rear deck
        addBox(0f, 0.84f, -1.58f, 1.90f, 0.24f, 0.96f)
    }.build()

    fun sportsCarStripe(): SimpleMesh = SimpleMeshBuilder().apply {
        addBox(0f, 0.95f, 1.22f, 0.44f, 0.03f, 1.68f, 0.08f)
        addBox(0f, 1.51f, -0.37f, 0.38f, 0.03f, 1.30f)
        addBox(0f, 0.97f, -1.58f, 0.44f, 0.03f, 0.92f)
    }.build()

    fun sportsCarTrim(): SimpleMesh = SimpleMeshBuilder().apply {
        // Front aerodynamic splitter + aggressive grille
        addBox(0f, 0.28f, 2.18f, 2.12f, 0.10f, 0.32f)
        addBox(0f, 0.46f, 2.14f, 1.40f, 0.24f, 0.10f)
        // Side skirts
        addBox(-1.02f, 0.29f, 0f, 0.12f, 0.10f, 2.35f)
        addBox(1.02f, 0.29f, 0f, 0.12f, 0.10f, 2.35f)
        // Rear diffuser + twin exhaust tips
        addBox(0f, 0.30f, -2.18f, 1.96f, 0.16f, 0.18f)
        addCylinderX(-0.50f, 0.33f, -2.26f, 0.07f, 0.14f, 8)
        addCylinderX(0.50f, 0.33f, -2.26f, 0.07f, 0.14f, 8)
    }.build()

    fun sportsCarGlass(): SimpleMesh = SimpleMeshBuilder().apply {
        addTaperedBox(0f, 1.25f, -0.22f, 1.69f, 2.15f, 1.32f, 1.26f, 0.38f, -0.10f)
    }.build()

    fun sportsCarHeadlights(): SimpleMesh = SimpleMeshBuilder().apply {
        addBox(-0.70f, 0.72f, 2.12f, 0.46f, 0.12f, 0.10f)
        addBox(0.70f, 0.72f, 2.12f, 0.46f, 0.12f, 0.10f)
    }.build()

    fun sportsCarTaillights(): SimpleMesh = SimpleMeshBuilder().apply {
        addBox(0f, 0.80f, -2.15f, 1.78f, 0.10f, 0.08f)
    }.build()

    /** Articulated sports car door hinged at local (0, 0, 0), extending toward -Z along the cabin side. */
    fun sportsCarDoorPanel(side: Float): SimpleMesh = SimpleMeshBuilder().apply {
        // Outer sculpted door skin (offset slightly outward from hinge axis at X=0)
        addBox(side * 0.03f, 0.0f, -0.56f, 0.09f, 0.44f, 1.12f)
        // Upper window beltline trim & recessed door handle
        addBox(side * 0.065f, 0.10f, -0.86f, 0.04f, 0.055f, 0.18f)
        // Side mirror housing attached near front hinge
        addBox(side * 0.14f, 0.24f, -0.14f, 0.22f, 0.11f, 0.15f)
    }.build()

    /** Tinted side window mounted to the swinging sports car door. */
    fun sportsCarDoorGlass(side: Float): SimpleMesh = SimpleMeshBuilder().apply {
        addBox(side * 0.01f, 0.34f, -0.54f, 0.035f, 0.28f, 0.94f)
    }.build()

    fun wheelTire(radius: Float = 0.36f, width: Float = 0.28f): SimpleMesh = SimpleMeshBuilder().apply {
        addCylinderX(0f, 0f, 0f, radius, width, 16)
    }.build()

    fun wheelRim(radius: Float = 0.23f, width: Float = 0.30f): SimpleMesh = SimpleMeshBuilder().apply {
        addCylinderX(0f, 0f, 0f, radius, width, 10)
    }.build()

    // ── AUTO-RICKSHAW ("AUTO") ─────────────────────────────────────────────
    fun autoBodyGreen(): SimpleMesh = SimpleMeshBuilder().apply {
        // Lower chassis tub
        addBox(0f, 0.56f, -0.12f, 1.32f, 0.52f, 2.45f)
        // Curved iconic front nose cowl
        addTaperedBox(0f, 0.82f, 1.02f, 1.26f, 0.65f, 0.92f, 0.40f, 0.66f, -0.10f)
        // Rear engine hood + passenger back wall
        addBox(0f, 1.02f, -1.24f, 1.28f, 0.88f, 0.26f)
        // Side lower guards (rear passenger section stays fixed; front driver door hinges open!)
        addBox(-0.66f, 0.84f, -0.78f, 0.08f, 0.44f, 0.82f)
        addBox(0.66f, 0.84f, -0.78f, 0.08f, 0.44f, 0.82f)
    }.build()

    /** Hinged auto-rickshaw driver side gate/door swinging open from the front pillar. */
    fun autoSideDoor(side: Float): SimpleMesh = SimpleMeshBuilder().apply {
        addBox(side * 0.02f, 0.0f, -0.34f, 0.07f, 0.42f, 0.68f)
        // Upper safety bar
        addBox(side * 0.025f, 0.28f, -0.34f, 0.045f, 0.045f, 0.68f)
    }.build()

    fun autoCanopyYellow(): SimpleMesh = SimpleMeshBuilder().apply {
        // Rounded domed canopy roof (signature green & yellow auto-rickshaw!)
        addTaperedBox(0f, 1.88f, -0.18f, 1.38f, 2.38f, 1.18f, 2.02f, 0.26f, -0.05f)
        // Front trim bumper & yellow racing stripe
        addBox(0f, 0.34f, 1.30f, 1.06f, 0.12f, 0.14f)
        addBox(0f, 0.52f, -0.12f, 1.36f, 0.14f, 2.47f)
        // Rear bumper
        addBox(0f, 0.36f, -1.38f, 1.34f, 0.12f, 0.12f)
    }.build()

    fun autoFrameMetal(): SimpleMesh = SimpleMeshBuilder().apply {
        // 4 canopy support pillars
        addCylinderY(-0.56f, 1.44f, 0.82f, 0.035f, 0.035f, 0.88f, 8)
        addCylinderY(0.56f, 1.44f, 0.82f, 0.035f, 0.035f, 0.88f, 8)
        addCylinderY(-0.60f, 1.44f, -1.16f, 0.035f, 0.035f, 0.88f, 8)
        addCylinderY(0.60f, 1.44f, -1.16f, 0.035f, 0.035f, 0.88f, 8)
        // Handlebar & passenger grab rail
        addBox(0f, 1.12f, 0.62f, 0.62f, 0.05f, 0.05f)
        addBox(-0.62f, 1.16f, -0.40f, 0.04f, 0.04f, 1.25f)
        addBox(0.62f, 1.16f, -0.40f, 0.04f, 0.04f, 1.25f)
    }.build()

    fun autoGlass(): SimpleMesh = SimpleMeshBuilder().apply {
        addBox(0f, 1.44f, 0.86f, 1.04f, 0.54f, 0.05f, -0.18f)
    }.build()

    fun autoSeatOnly(): SimpleMesh = SimpleMeshBuilder().apply {
        // Rear passenger bench + driver saddle seat (driver rendered dynamically so ejection removes them!)
        addBox(0f, 0.84f, -0.82f, 1.12f, 0.24f, 0.52f)
        addBox(0f, 0.82f, 0.14f, 0.44f, 0.16f, 0.40f)
    }.build()

    fun autoInteriorAndDriver(): SimpleMesh = SimpleMeshBuilder().apply {
        // Rear passenger bench
        addBox(0f, 0.84f, -0.82f, 1.12f, 0.24f, 0.52f)
        // Seated driver torso + head silhouette
        addBox(0f, 1.12f, 0.14f, 0.38f, 0.52f, 0.24f)
        addSphere(0f, 1.50f, 0.14f, 0.14f, 0.16f, 0.14f, 8, 10)
    }.build()

    fun autoHeadlight(): SimpleMesh = SimpleMeshBuilder().apply {
        addSphere(0f, 0.86f, 1.33f, 0.15f, 0.14f, 0.08f, 8, 10)
    }.build()

    fun autoTaillights(): SimpleMesh = SimpleMeshBuilder().apply {
        addBox(-0.46f, 0.62f, -1.38f, 0.20f, 0.12f, 0.06f)
        addBox(0.46f, 0.62f, -1.38f, 0.20f, 0.12f, 0.06f)
    }.build()

    // ── ARTICULATED HUMANOID (Player & NPCs) ───────────────────────────────
    fun humanHead(): SimpleMesh = SimpleMeshBuilder().apply {
        addSphere(0f, 0f, 0f, 0.155f, 0.175f, 0.16f, 10, 12)
    }.build()

    fun humanCap(): SimpleMesh = SimpleMeshBuilder().apply {
        addSphere(0f, 0.06f, -0.01f, 0.168f, 0.12f, 0.175f, 8, 12)
        // Forward visor brim
        addBox(0f, 0.04f, 0.17f, 0.22f, 0.025f, 0.14f, 0.10f)
    }.build()

    fun humanTorso(): SimpleMesh = SimpleMeshBuilder().apply {
        // Tapered athletic torso jacket
        addTaperedBox(0f, 0f, 0f, 0.36f, 0.22f, 0.44f, 0.25f, 0.56f)
        // Collar ring
        addCylinderY(0f, 0.30f, 0f, 0.11f, 0.10f, 0.08f, 10)
    }.build()

    fun humanBackpack(): SimpleMesh = SimpleMeshBuilder().apply {
        addBox(0f, 0.03f, -0.17f, 0.30f, 0.40f, 0.13f)
    }.build()

    fun humanArm(): SimpleMesh = SimpleMeshBuilder().apply {
        // Pivot at shoulder (0, 0, 0), hanging down -Y
        addCylinderY(0f, -0.24f, 0f, 0.055f, 0.072f, 0.48f, 8)
        // Hand sphere
        addSphere(0f, -0.50f, 0f, 0.055f, 0.065f, 0.055f, 6, 8)
    }.build()

    fun humanLeg(): SimpleMesh = SimpleMeshBuilder().apply {
        // Pivot at hip (0, 0, 0), extending down -Y
        addCylinderY(0f, -0.34f, 0f, 0.070f, 0.092f, 0.68f, 8)
    }.build()

    fun humanShoe(): SimpleMesh = SimpleMeshBuilder().apply {
        addBox(0f, -0.71f, 0.05f, 0.13f, 0.09f, 0.25f)
    }.build()

    // ── BOIDS BIRD (Flapping Wings via vertex shader x-distance!) ──────────
    fun boidBird(): SimpleMesh = SimpleMeshBuilder().apply {
        // Streamlined body along +Z
        addTaperedBox(0f, 0f, 0f, 0.12f, 0.62f, 0.06f, 0.35f, 0.11f)
        // Swept left wing (X < -0.06 flaps!)
        addBox(-0.46f, 0.02f, -0.04f, 0.80f, 0.03f, 0.24f)
        // Swept right wing (X > +0.06 flaps!)
        addBox(0.46f, 0.02f, -0.04f, 0.80f, 0.03f, 0.24f)
        // Tail fan
        addBox(0f, 0.02f, -0.38f, 0.22f, 0.025f, 0.18f)
    }.build()

    // ── INSTANCED ROADSIDE BOLLARD ─────────────────────────────────────────
    fun streetBollard(): SimpleMesh = SimpleMeshBuilder().apply {
        addCylinderY(0f, 0.42f, 0f, 0.12f, 0.10f, 0.84f, 10)
        addCylinderY(0f, 0.88f, 0f, 0.13f, 0.11f, 0.12f, 10)
    }.build()

    // ── VOLUMETRIC LIGHT CONE ──────────────────────────────────────────────
    fun volumetricCone(radiusTop: Float = 0.25f, radiusBottom: Float = 3.6f, height: Float = 6.2f, segs: Int = 18): SimpleMesh {
        val pos = ArrayList<Float>()
        val norm = ArrayList<Float>()
        val idx = ArrayList<Int>()
        for (i in 0..segs) {
            val a = (i.toFloat() / segs) * 2.0 * PI
            val sx = cos(a).toFloat()
            val sz = sin(a).toFloat()
            // Top vertex (bright apex, encoded via norm.y = 1.0)
            pos.add(sx * radiusTop); pos.add(0f); pos.add(sz * radiusTop)
            norm.add(sx); norm.add(1.0f); norm.add(sz)
            // Bottom vertex (faded skirt, encoded via norm.y = 0.0)
            pos.add(sx * radiusBottom); pos.add(-height); pos.add(sz * radiusBottom)
            norm.add(sx); norm.add(0.0f); norm.add(sz)
        }
        for (i in 0 until segs) {
            val v = i * 2
            idx.add(v); idx.add(v + 1); idx.add(v + 2)
            idx.add(v + 1); idx.add(v + 3); idx.add(v + 2)
        }
        return SimpleMesh(pos.toFloatArray(), norm.toFloatArray(), idx.toIntArray())
    }
}
