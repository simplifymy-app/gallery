package app.simplifymy.gallery.feature.about

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal class Mesh(
    val vertices: FloatArray,
    val faces: Array<IntArray>,
    val materials: IntArray,
    val palette: FloatArray,
) {
    val vertexCount: Int get() = vertices.size / 3
}

internal val DuckNeck = floatArrayOf(0f, 0.78f, 0.34f)

internal val JetNozzles = arrayOf(
    floatArrayOf(-0.2f, 0.3f, -1.02f),
    floatArrayOf(0.2f, 0.3f, -1.02f),
)

private const val TAU = (PI * 2).toFloat()
private const val HAND_X = 0.65f
private const val HAND_Y = 0.36f
private const val HAND_Z = 0.1f
private const val GUN_SCALE = 0.7f
private const val LOOSE_GUN_SCALE = 2.4f

internal fun rotation(pitch: Float, yaw: Float, roll: Float, out: FloatArray = FloatArray(9)): FloatArray {
    val cp = cos(pitch)
    val sp = sin(pitch)
    val cy = cos(yaw)
    val sy = sin(yaw)
    val cr = cos(roll)
    val sr = sin(roll)
    out[0] = cr * cy + sr * sp * sy
    out[1] = -sr * cp
    out[2] = cr * sy - sr * sp * cy
    out[3] = sr * cy - cr * sp * sy
    out[4] = cr * cp
    out[5] = sr * sy + cr * sp * cy
    out[6] = -cp * sy
    out[7] = -sp
    out[8] = cp * cy
    return out
}

internal fun multiply(a: FloatArray, b: FloatArray, out: FloatArray): FloatArray {
    for (row in 0 until 3) {
        for (column in 0 until 3) {
            out[row * 3 + column] =
                a[row * 3] * b[column] + a[row * 3 + 1] * b[3 + column] + a[row * 3 + 2] * b[6 + column]
        }
    }
    return out
}

internal fun transform(m: FloatArray, x: Float, y: Float, z: Float, shift: FloatArray, out: FloatArray): FloatArray {
    out[0] = m[0] * x + m[1] * y + m[2] * z + shift[0]
    out[1] = m[3] * x + m[4] * y + m[5] * z + shift[1]
    out[2] = m[6] * x + m[7] * y + m[8] * z + shift[2]
    return out
}

internal fun blasterMuzzle(side: Int, out: FloatArray): FloatArray {
    out[0] = side * HAND_X
    out[1] = HAND_Y + 0.17f * GUN_SCALE
    out[2] = HAND_Z + 0.66f * GUN_SCALE
    return out
}

private fun palette(vararg rgb: Int): FloatArray {
    val channels = FloatArray(rgb.size * 3)
    rgb.forEachIndexed { i, color ->
        channels[i * 3] = (color shr 16 and 0xFF).toFloat()
        channels[i * 3 + 1] = (color shr 8 and 0xFF).toFloat()
        channels[i * 3 + 2] = (color and 0xFF).toFloat()
    }
    return channels
}

private class MeshBuilder {
    private val points = ArrayList<Float>()
    private val faces = ArrayList<IntArray>()
    private val materials = ArrayList<Int>()

    val pointCount: Int get() = points.size / 3

    fun point(x: Float, y: Float, z: Float): Int {
        points.add(x)
        points.add(y)
        points.add(z)
        return pointCount - 1
    }

    fun face(material: Int, cx: Float, cy: Float, cz: Float, vararg indices: Int) {
        val a = indices[0] * 3
        val b = indices[1] * 3
        val c = indices[2] * 3
        val ux = points[c] - points[a]
        val uy = points[c + 1] - points[a + 1]
        val uz = points[c + 2] - points[a + 2]
        val vx = points[b] - points[a]
        val vy = points[b + 1] - points[a + 1]
        val vz = points[b + 2] - points[a + 2]
        val nx = uy * vz - uz * vy
        val ny = uz * vx - ux * vz
        val nz = ux * vy - uy * vx
        val mx = (points[a] + points[b] + points[c]) / 3 - cx
        val my = (points[a + 1] + points[b + 1] + points[c + 1]) / 3 - cy
        val mz = (points[a + 2] + points[b + 2] + points[c + 2]) / 3 - cz
        if (nx * mx + ny * my + nz * mz < 0) indices.reverse()
        faces.add(indices)
        materials.add(material)
    }

    fun build(palette: FloatArray): Mesh =
        Mesh(points.toFloatArray(), faces.toTypedArray(), materials.toIntArray(), palette)
}

private inline fun Mesh.reshaped(move: (FloatArray, Int) -> Unit): Mesh {
    for (i in vertices.indices step 3) move(vertices, i)
    return this
}

private fun MeshBuilder.ellipsoid(
    cx: Float, cy: Float, cz: Float,
    rx: Float, ry: Float, rz: Float,
    material: Int, rings: Int, segments: Int,
    radius: () -> Float = { 1f },
    jitter: () -> Float = { 0f },
    pickMaterial: () -> Int = { material },
) {
    val top = point(cx, cy + ry * radius(), cz)
    val first = pointCount
    for (ring in 1..rings) {
        val phi = PI.toFloat() * ring / (rings + 1)
        for (s in 0 until segments) {
            val theta = TAU * s / segments + jitter()
            val k = radius()
            point(cx + rx * k * sin(phi) * cos(theta), cy + ry * k * cos(phi), cz + rz * k * sin(phi) * sin(theta))
        }
    }
    val bottom = point(cx, cy - ry * radius(), cz)
    val at = { ring: Int, s: Int -> first + (ring - 1) * segments + s % segments }
    for (s in 0 until segments) face(pickMaterial(), cx, cy, cz, top, at(1, s + 1), at(1, s))
    for (ring in 1 until rings) {
        for (s in 0 until segments) {
            face(pickMaterial(), cx, cy, cz, at(ring, s), at(ring, s + 1), at(ring + 1, s + 1), at(ring + 1, s))
        }
    }
    for (s in 0 until segments) face(pickMaterial(), cx, cy, cz, bottom, at(rings, s), at(rings, s + 1))
}

private fun MeshBuilder.box(
    w: Float, h: Float, d: Float,
    top: Int, side: Int,
    cx: Float = 0f, cy: Float = 0f, cz: Float = 0f,
) {
    val base = pointCount
    for (y in floatArrayOf(-h, h)) for (z in floatArrayOf(-d, d)) for (x in floatArrayOf(-w, w)) point(cx + x, cy + y, cz + z)
    face(top, cx, cy, cz, base + 4, base + 5, base + 7, base + 6)
    face(side, cx, cy, cz, base, base + 2, base + 3, base + 1)
    face(side, cx, cy, cz, base, base + 1, base + 5, base + 4)
    face(side, cx, cy, cz, base + 2, base + 6, base + 7, base + 3)
    face(side, cx, cy, cz, base, base + 4, base + 6, base + 2)
    face(side, cx, cy, cz, base + 1, base + 3, base + 7, base + 5)
}

private fun MeshBuilder.lathe(segments: Int, vararg profile: Float) {
    val steps = profile.size / 3
    val rings = ArrayList<IntArray>()
    var lowest = Float.MAX_VALUE
    var highest = -Float.MAX_VALUE
    for (k in 0 until steps) {
        val r = profile[k * 3]
        val y = profile[k * 3 + 1]
        lowest = minOf(lowest, y)
        highest = maxOf(highest, y)
        rings.add(
            if (r == 0f) intArrayOf(point(0f, y, 0f))
            else IntArray(segments) { s -> point(cos(TAU * s / segments) * r, y, sin(TAU * s / segments) * r) },
        )
    }
    val middle = (lowest + highest) / 2
    for (k in 0 until steps - 1) {
        val a = rings[k]
        val b = rings[k + 1]
        val material = profile[k * 3 + 2].toInt()
        for (s in 0 until segments) {
            val n = (s + 1) % segments
            when {
                a.size == 1 -> face(material, 0f, middle, 0f, a[0], b[s], b[n])
                b.size == 1 -> face(material, 0f, middle, 0f, a[s], a[n], b[0])
                else -> face(material, 0f, middle, 0f, a[s], a[n], b[n], b[s])
            }
        }
    }
}

private val RockPalette = palette(0x766880, 0xA090A0)

internal fun buildRock(radius: Float, rings: Int = 5, segments: Int = 9): Mesh = MeshBuilder().apply {
    ellipsoid(
        0f, 0f, 0f, radius, radius, radius, 0, rings, segments,
        radius = { 0.72f + Random.nextFloat() * 0.42f },
        jitter = { (Random.nextFloat() - 0.5f) * 0.25f },
        pickMaterial = { if (Random.nextFloat() < 0.3f) 1 else 0 },
    )
}.build(RockPalette)

private val DuckBodyPalette = palette(0xFFD640, 0xECB224)
private val DuckHeadPalette = palette(0xFFD640, 0xFF7C24, 0x16121E, 0xFFF6C8)

private fun MeshBuilder.duckBody() {
    ellipsoid(0f, 0.34f, 0f, 0.62f, 0.42f, 0.78f, 0, 5, 12)
    ellipsoid(0f, 0.6f, -0.62f, 0.26f, 0.22f, 0.28f, 0, 3, 8)
    ellipsoid(-0.52f, 0.44f, -0.08f, 0.14f, 0.2f, 0.46f, 1, 3, 8)
    ellipsoid(0.52f, 0.44f, -0.08f, 0.14f, 0.2f, 0.46f, 1, 3, 8)
}

private fun MeshBuilder.duckHead(x: Float, y: Float, z: Float, firstMaterial: Int) {
    ellipsoid(x, y + 0.22f, z + 0.04f, 0.36f, 0.34f, 0.34f, firstMaterial, 5, 12)
    ellipsoid(x, y + 0.16f, z + 0.42f, 0.2f, 0.07f, 0.22f, firstMaterial + 1, 3, 8)
    ellipsoid(x - 0.19f, y + 0.3f, z + 0.3f, 0.07f, 0.08f, 0.05f, firstMaterial + 2, 2, 6)
    ellipsoid(x + 0.19f, y + 0.3f, z + 0.3f, 0.07f, 0.08f, 0.05f, firstMaterial + 2, 2, 6)
    ellipsoid(x - 0.21f, y + 0.33f, z + 0.33f, 0.025f, 0.025f, 0.02f, firstMaterial + 3, 1, 4)
    ellipsoid(x + 0.17f, y + 0.33f, z + 0.33f, 0.025f, 0.025f, 0.02f, firstMaterial + 3, 1, 4)
}

internal fun buildDuckBody(): Mesh = MeshBuilder().apply { duckBody() }.build(DuckBodyPalette)

internal fun buildDuckHead(): Mesh = MeshBuilder().apply { duckHead(0f, 0f, 0f, 0) }.build(DuckHeadPalette)

internal fun buildDuckling(scale: Float): Mesh = MeshBuilder().apply {
    duckBody()
    duckHead(DuckNeck[0], DuckNeck[1], DuckNeck[2], 2)
}.build(DuckBodyPalette + DuckHeadPalette).reshaped { v, i ->
    v[i] *= scale
    v[i + 1] *= scale
    v[i + 2] *= scale
}

private val JetpackPalette = palette(0xB2B8D6, 0x686C92, 0xFF4FD8)

internal fun buildJetpack(): Mesh = MeshBuilder().apply {
    box(0.32f, 0.26f, 0.12f, 0, 1, 0f, 0.5f, -0.8f)
    box(0.1f, 0.22f, 0.1f, 2, 1, -0.2f, 0.42f, -0.94f)
    box(0.1f, 0.22f, 0.1f, 2, 1, 0.2f, 0.42f, -0.94f)
}.build(JetpackPalette)

private val BlasterPalette = palette(0xD6DAF0, 0x606492, 0xFF4FD8, 0x5AC8E6)

internal fun buildBlaster(side: Int, inHand: Boolean = true): Mesh = MeshBuilder().apply {
    box(0.05f, 0.15f, 0.07f, 1, 1, 0f, -0.02f, 0f)
    box(0.07f, 0.08f, 0.26f, 0, 1, 0f, 0.17f, 0.2f)
    box(0.035f, 0.05f, 0.06f, 1, 1, 0f, 0.03f, 0.14f)
    box(0.045f, 0.045f, 0.1f, 0, 1, 0f, 0.17f, 0.52f)
    ellipsoid(0f, 0.3f, 0.16f, 0.06f, 0.06f, 0.12f, 3, 2, 8)
    ellipsoid(0f, 0.17f, 0.63f, 0.065f, 0.065f, 0.035f, 2, 2, 8)
}.build(BlasterPalette).reshaped { v, i ->
    if (inHand) {
        v[i] = side * HAND_X + v[i] * GUN_SCALE
        v[i + 1] = HAND_Y + v[i + 1] * GUN_SCALE
        v[i + 2] = HAND_Z + v[i + 2] * GUN_SCALE
    } else {
        v[i] *= LOOSE_GUN_SCALE
        v[i + 1] = (v[i + 1] - 0.12f) * LOOSE_GUN_SCALE
        v[i + 2] = (v[i + 2] - 0.3f) * LOOSE_GUN_SCALE
    }
}

private val SoapPalettes = arrayOf(
    palette(0xFF96C8, 0xD6609E),
    palette(0x96E6D6, 0x50AAA0),
    palette(0xC8AAFF, 0x8C6ED6),
)

internal fun buildSoap(): Mesh = MeshBuilder().apply {
    box(0.72f, 0.24f, 0.46f, 0, 1)
}.build(SoapPalettes.random())

private val BottlePalettes = arrayOf(
    palette(0x5AC8E6, 0xF0ECFA, 0x3C3850),
    palette(0xFF6EAA, 0xF0ECFA, 0x3C3850),
    palette(0x786EFF, 0xF0ECFA, 0x3C3850),
)

internal fun buildBottle(): Mesh = MeshBuilder().apply {
    lathe(
        8,
        0f, 0f, 0f,
        0.48f, 0f, 0f,
        0.5f, 0.5f, 1f,
        0.5f, 1.2f, 0f,
        0.46f, 1.55f, 0f,
        0.2f, 1.8f, 2f,
        0.2f, 2.1f, 2f,
        0f, 2.1f, 2f,
    )
}.build(BottlePalettes.random()).reshaped { v, i -> v[i + 1] -= 1.05f }

private val PlugPalette = palette(0xD64696, 0xFA82C8, 0xE2E2F0)
private const val PLUG_SCALE = 1.6f

internal fun buildPlug(): Mesh {
    val tilt = rotation(PI.toFloat() / 2, 0f, 0f)
    val origin = FloatArray(3)
    val moved = FloatArray(3)
    return MeshBuilder().apply {
        lathe(
            14,
            0f, -0.35f, 1f,
            2.1f, -0.35f, 1f,
            2.4f, 0f, 0f,
            2.1f, 0.35f, 1f,
            0.5f, 0.35f, 2f,
            0.5f, 0.6f, 2f,
            0f, 0.6f, 2f,
        )
    }.build(PlugPalette).reshaped { v, i ->
        transform(tilt, v[i] * PLUG_SCALE, v[i + 1] * PLUG_SCALE, v[i + 2] * PLUG_SCALE, origin, moved)
        v[i] = moved[0]
        v[i + 1] = moved[1]
        v[i + 2] = moved[2]
    }
}
