package app.simplifymy.gallery.feature.about

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val SPRITE_SIZE = 128
private const val NEBULA_WIDTH = 720
private const val NEBULA_HEIGHT = 405
private const val PLANET_MAX_PIXELS = 512
private const val HELMET_RADIUS = 0.66f
private const val HEAD_X = 0f
private const val HEAD_Y = 0.22f
private const val HEAD_Z = 0.04f
private const val NEAR = 0.25f
private const val CONTROLS_RESERVE = 100f
private const val FOG_RED = 22f
private const val FOG_GREEN = 10f
private const val FOG_BLUE = 26f
private const val SPACE = 0xFF0B0610.toInt()
private const val PINK = 0xFFFF4FD8.toInt()
private const val YELLOW = 0xFFFFD640.toInt()
private const val PERIWINKLE = 0xFF6E8BFF.toInt()

private val Light = floatArrayOf(-0.35f, 0.65f, -0.68f).also {
    val length = sqrt(it[0] * it[0] + it[1] * it[1] + it[2] * it[2])
    it[0] /= length
    it[1] /= length
    it[2] /= length
}

private val BandBars = arrayOf(
    floatArrayOf(255f, 214f, 64f, 1.3f, 0f),
    floatArrayOf(255f, 79f, 216f, 1.7f, 2.1f),
    floatArrayOf(90f, 200f, 230f, 1.1f, 4.2f),
    floatArrayOf(255f, 140f, 60f, 2.1f, 1.1f),
)
private val BandText = intArrayOf(Color.WHITE, 0xFFFFE27A.toInt(), 0xFFFFB13D.toInt(), PINK)

private fun rgba(red: Int, green: Int, blue: Int, alpha: Float) =
    Color.argb((alpha.coerceIn(0f, 1f) * 255).toInt(), red, green, blue)

private fun withAlpha(color: Int, alpha: Float) =
    (color and 0xFFFFFF) or ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24)

private class PaintedFace {
    val points = FloatArray(8)
    var corners = 0
    var depth = 0f
    var color = 0
    var glass = false
    var x = 0f
    var y = 0f
    var radius = 0f
    var fade = 0f
}

internal class SpaceDuckPainter(
    private val game: SpaceDuck,
    private val sound: EggSound,
    private val texts: EggTexts,
) {
    private val additive = PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = 0.75f
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glow = Paint().apply { xfermode = additive }
    private val glowStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        xfermode = additive
    }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint()
    private val scrollPaint = Paint()
    private val barPaint = Paint().apply { xfermode = additive }
    private val vignettePaint = Paint()
    private val scanlinePaint = Paint().apply {
        shader = BitmapShader(
            Bitmap.createBitmap(1, 3, Bitmap.Config.ARGB_8888).apply { setPixel(0, 2, rgba(0, 0, 0, 0.16f)) },
            Shader.TileMode.REPEAT,
            Shader.TileMode.REPEAT,
        )
    }
    private val path = Path()
    private val box = RectF()

    private val bubbleSprite = sprite { canvas, c, r ->
        disc(canvas, c, c, r, intArrayOf(rgba(150, 220, 255, 0.12f), rgba(150, 220, 255, 0.12f), rgba(255, 150, 230, 0.45f), rgba(255, 255, 255, 0.75f)), floatArrayOf(0f, 0.6f, 0.9f, 1f))
        disc(canvas, c - r * 0.3f, c - r * 0.3f, r * 0.6f, intArrayOf(rgba(255, 255, 255, 0.5f), rgba(255, 255, 255, 0f)), floatArrayOf(0f, 1f))
    }
    private val glassSprite = sprite { canvas, c, r ->
        disc(canvas, c, c, r, intArrayOf(rgba(150, 220, 255, 0.06f), rgba(150, 220, 255, 0.06f), rgba(150, 220, 255, 0.18f), rgba(255, 255, 255, 0.5f)), floatArrayOf(0f, 0.55f, 0.9f, 1f))
        disc(canvas, c - r * 0.35f, c - r * 0.4f, r * 0.7f, intArrayOf(rgba(255, 255, 255, 0.24f), rgba(255, 255, 255, 0f)), floatArrayOf(0f, 1f))
        val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = r * 0.06f
            color = rgba(255, 255, 255, 0.6f)
        }
        canvas.drawArc(c - r * 0.78f, c - r * 0.78f, c + r * 0.78f, c + r * 0.78f, 194.4f, 54f, false, shine)
    }
    private val jetSprite = sprite { canvas, c, r ->
        disc(canvas, c, c, r, intArrayOf(rgba(255, 255, 255, 0.95f), rgba(255, 220, 140, 0.9f), rgba(255, 130, 60, 0.5f), rgba(255, 79, 216, 0f)), floatArrayOf(0f, 0.18f, 0.45f, 1f))
    }
    private val muzzleSprite = sprite { canvas, c, r ->
        disc(canvas, c, c, r, intArrayOf(rgba(255, 255, 255, 1f), rgba(90, 200, 230, 0.7f), rgba(255, 79, 216, 0f)), floatArrayOf(0f, 0.35f, 1f))
    }
    private val holeSprite = sprite { canvas, c, r ->
        disc(canvas, c, c, r, intArrayOf(rgba(255, 140, 60, 0.5f), rgba(255, 140, 60, 0.5f), rgba(255, 79, 216, 0.22f), rgba(255, 79, 216, 0f)), floatArrayOf(0f, 0.19f, 0.474f, 1f))
    }
    private val pickupSprite = sprite { canvas, c, r ->
        disc(canvas, c, c, r, intArrayOf(rgba(90, 200, 230, 0.45f), rgba(255, 79, 216, 0.18f), rgba(255, 79, 216, 0f)), floatArrayOf(0f, 0.6f, 1f))
    }
    private val barShaders = BandBars.map { bar ->
        val color = rgba(bar[0].toInt(), bar[1].toInt(), bar[2].toInt(), 1f)
        LinearGradient(0f, 0f, 0f, 1f, intArrayOf(withAlpha(color, 0f), color, withAlpha(color, 0f)), null, Shader.TileMode.CLAMP)
    }
    private val nebula = paintNebula()
    private var planet: Bitmap? = null
    private var planetSize = 1f

    private val pool = ArrayList<PaintedFace>()
    private val painted = ArrayList<PaintedFace>()
    private var poolUsed = 0
    private val byDepth = Comparator<PaintedFace> { a, b -> b.depth.compareTo(a.depth) }

    private var cameraPoints = FloatArray(0)
    private var screenPoints = FloatArray(0)
    private val matrix = FloatArray(9)
    private val combined = FloatArray(9)
    private val shift = FloatArray(3)
    private val point = FloatArray(3)

    private var width = 1f
    private var height = 1f
    private var compact = true
    private var rollCos = 1f
    private var rollSin = 0f
    private var projection = 1f
    private var viewX = 0f
    private var viewY = 0f
    private var viewZ = 0f
    private var screenX = 0f
    private var screenY = 0f

    private var readout = ""
    private var readoutKey = -1

    fun resize() {
        width = game.width
        height = game.height
        compact = width < 600
        paintPlanet()
        vignettePaint.shader = RadialGradient(
            width / 2, height / 2, hypot(width, height) * 0.6f,
            intArrayOf(0, 0, rgba(0, 0, 0, 0.6f)),
            floatArrayOf(0f, (height * 0.35f / (hypot(width, height) * 0.6f)).coerceIn(0f, 0.99f), 1f),
            Shader.TileMode.CLAMP,
        )
        val top = bandTop()
        scrollPaint.shader = LinearGradient(0f, top, 0f, top + bandHeight(), BandText, null, Shader.TileMode.CLAMP)
    }

    fun draw(canvas: Canvas) {
        rollCos = cos(game.camera.roll)
        rollSin = sin(game.camera.roll)
        projection = game.focal * (1 + sound.beat * 0.02f)

        drawBackground(canvas)
        drawStars(canvas)
        drawHoles(canvas)
        drawPickups(canvas)
        drawSolids(canvas)
        drawChain(canvas)
        drawBubbles(canvas)
        drawJets(canvas)
        drawParticles(canvas)
        if (game.flash > 0) {
            glow.color = rgba(255, 200, 150, game.flash * 0.24f)
            canvas.drawRect(0f, 0f, width, height, glow)
        }
        drawBand(canvas)
        drawHud(canvas)
        canvas.drawRect(0f, 0f, width, height, scanlinePaint)
        canvas.drawRect(0f, 0f, width, height, vignettePaint)
    }

    private fun bandHeight() = if (compact) 66f else 84f

    private fun bandTop() = height - game.bottomInset - bandHeight()

    private fun sprite(paint: (Canvas, Float, Float) -> Unit): Bitmap {
        val bitmap = Bitmap.createBitmap(SPRITE_SIZE, SPRITE_SIZE, Bitmap.Config.ARGB_8888)
        paint(Canvas(bitmap), SPRITE_SIZE / 2f, SPRITE_SIZE / 2f)
        return bitmap
    }

    private fun disc(canvas: Canvas, x: Float, y: Float, radius: Float, colors: IntArray, stops: FloatArray) {
        val gradient = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(x, y, radius, colors, stops, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(x, y, radius, gradient)
    }

    private fun paintNebula(): Bitmap {
        val bitmap = Bitmap.createBitmap(NEBULA_WIDTH, NEBULA_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(SPACE)
        val blobs = arrayOf(
            floatArrayOf(0.22f, 0.3f, 0.42f, 150f, 40f, 110f, 0.3f),
            floatArrayOf(0.66f, 0.2f, 0.34f, 255f, 150f, 40f, 0.14f),
            floatArrayOf(0.5f, 0.64f, 0.5f, 120f, 30f, 120f, 0.24f),
            floatArrayOf(0.86f, 0.66f, 0.34f, 255f, 79f, 216f, 0.16f),
            floatArrayOf(0.08f, 0.8f, 0.3f, 255f, 190f, 60f, 0.12f),
            floatArrayOf(0.4f, 0.12f, 0.22f, 90f, 200f, 230f, 0.08f),
            floatArrayOf(0.76f, 0.42f, 0.22f, 255f, 214f, 64f, 0.1f),
        )
        val blobPaint = Paint().apply { xfermode = additive }
        for (blob in blobs) {
            val color = rgba(blob[3].toInt(), blob[4].toInt(), blob[5].toInt(), blob[6])
            blobPaint.shader = RadialGradient(
                blob[0] * NEBULA_WIDTH, blob[1] * NEBULA_HEIGHT, blob[2] * NEBULA_WIDTH,
                color, withAlpha(color, 0f), Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, NEBULA_WIDTH.toFloat(), NEBULA_HEIGHT.toFloat(), blobPaint)
        }
        val speck = Paint().apply { xfermode = additive }
        repeat(900) {
            val a = Random.nextFloat()
            speck.color = rgba(255, (210 + a * 45).toInt(), (200 + a * 55).toInt(), 0.08f + a * a * 0.6f)
            val x = Random.nextFloat() * NEBULA_WIDTH
            val y = Random.nextFloat() * NEBULA_HEIGHT
            val size = if (a > 0.92f) 2f else 1f
            canvas.drawRect(x, y, x + size, y + size, speck)
        }
        return bitmap
    }

    private fun paintPlanet() {
        val radius = height * 0.4f
        planetSize = ceil(radius * 2.3f)
        val pixels = min(PLANET_MAX_PIXELS, ceil(planetSize * 2).toInt()).coerceAtLeast(2)
        planet?.recycle()
        val bitmap = Bitmap.createBitmap(pixels, pixels, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(pixels / planetSize, pixels / planetSize)
        val center = planetSize / 2
        disc(
            canvas, center, center, radius,
            intArrayOf(rgba(30, 14, 40, 0.5f), rgba(30, 14, 40, 0.5f), rgba(90, 200, 230, 0.12f), rgba(255, 79, 216, 0.3f), rgba(255, 214, 64, 0.45f), rgba(255, 255, 255, 0.6f)),
            floatArrayOf(0f, 0.55f, 0.865f, 0.9325f, 0.9775f, 1f),
        )
        val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = additive
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = radius * 0.05f
            color = rgba(255, 255, 255, 0.55f)
        }
        val arc = radius * 0.8f
        canvas.drawArc(center - arc, center - arc, center + arc, center + arc, 198f, 45f, false, shine)
        shine.style = Paint.Style.FILL
        shine.color = rgba(255, 255, 255, 0.5f)
        canvas.drawCircle(center - radius * 0.42f, center - radius * 0.62f, radius * 0.05f, shine)
        planet = bitmap
    }

    private fun toCamera(x: Float, y: Float, z: Float) {
        val dx = x - game.camera.x - game.camera.shakeX
        val dy = y - game.camera.y - game.camera.shakeY
        viewX = dx * rollCos - dy * rollSin
        viewY = dx * rollSin + dy * rollCos
        viewZ = z
    }

    private fun toScreen(x: Float, y: Float, z: Float): Boolean {
        toCamera(x, y, z)
        if (viewZ < NEAR) return false
        screenX = width / 2 + viewX / viewZ * projection
        screenY = height / 2 - viewY / viewZ * projection
        return true
    }

    private fun toScreen(p: FloatArray) = toScreen(p[0], p[1], p[2])

    private fun drawSprite(canvas: Canvas, sprite: Bitmap, x: Float, y: Float, radius: Float, alpha: Float, lighter: Boolean) {
        bitmapPaint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        bitmapPaint.xfermode = if (lighter) additive else null
        box.set(x - radius, y - radius, x + radius, y + radius)
        canvas.drawBitmap(sprite, null, box, bitmapPaint)
    }

    private fun drawBackground(canvas: Canvas) {
        canvas.drawColor(SPACE)
        val camera = game.camera
        val scale = max(width / NEBULA_WIDTH, height / NEBULA_HEIGHT) * 1.12f
        val w = NEBULA_WIDTH * scale
        val h = NEBULA_HEIGHT * scale
        val left = (width - w) / 2 - camera.x * 6 - camera.shakeX * 10
        val top = (height - h) / 2 + (camera.y - 0.9f) * 6 + camera.shakeY * 10
        bitmapPaint.xfermode = null
        bitmapPaint.alpha = ((0.85f + sound.beat * 0.15f).coerceIn(0f, 1f) * 255).toInt()
        box.set(left, top, left + w, top + h)
        canvas.drawBitmap(nebula, null, box, bitmapPaint)

        val planet = planet ?: return
        val wobble = sin(game.time * 0.7f) * 0.012f
        val x = width * 0.14f - camera.x * 4
        val y = height * 0.98f + (camera.y - 0.9f) * 4
        val halfWidth = planetSize * (1 + wobble) / 2
        val halfHeight = planetSize * (1 - wobble) / 2
        bitmapPaint.alpha = ((0.75f + sound.energy * 0.25f).coerceIn(0f, 1f) * 255).toInt()
        box.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight)
        canvas.drawBitmap(planet, null, box, bitmapPaint)
    }

    private fun drawStars(canvas: Canvas) {
        for (star in game.stars) {
            if (!toScreen(star.x, star.y, star.pz)) continue
            val fromX = screenX
            val fromY = screenY
            if (!toScreen(star.x, star.y, star.z)) continue
            val depth = 1 - star.z / FAR
            val alpha = depth * depth * 0.9f + 0.05f
            glowStroke.color = when {
                star.hue < 0.2f -> rgba(255, 170, 220, alpha)
                star.hue < 0.35f -> rgba(160, 230, 255, alpha)
                else -> rgba(255, 244, 230, alpha)
            }
            glowStroke.strokeWidth = 0.6f + depth * 1.6f
            canvas.drawLine(fromX, fromY, screenX, screenY, glowStroke)
        }
    }

    private fun drawHoles(canvas: Canvas) {
        for (thing in game.things) {
            if (thing.kind != Kind.Hole || !toScreen(thing.p)) continue
            val x = screenX
            val y = screenY
            val fade = 1 - fogAt(thing.p[2])
            val r = thing.r * game.focal / viewZ
            drawSprite(canvas, holeSprite, x, y, r * 4.2f, fade, lighter = false)

            stroke.strokeWidth = max(1f, r * 0.12f)
            for (arm in 0 until 4) {
                stroke.color = if (arm % 2 == 1) rgba(255, 214, 64, 0.55f * fade) else rgba(240, 240, 255, 0.6f * fade)
                path.rewind()
                for (i in 0..24) {
                    val k = i / 24f
                    val reach = r * (3.4f - k * 2.4f)
                    val angle = arm * PI.toFloat() / 2 + k * PI.toFloat() * 2.2f + game.time * 3
                    val px = x + cos(angle) * reach
                    val py = y + sin(angle) * reach * 0.55f
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                canvas.drawPath(path, stroke)
            }
            fill.color = 0xFF050208.toInt()
            canvas.drawCircle(x, y, r, fill)
            stroke.color = rgba(255, 220, 180, 0.8f * fade)
            stroke.strokeWidth = max(1f, r * 0.08f)
            canvas.drawCircle(x, y, r, stroke)
        }
    }

    private fun drawPickups(canvas: Canvas) {
        for (thing in game.things) {
            if (thing.kind != Kind.Blaster || !toScreen(thing.p)) continue
            val fade = 1 - fogAt(thing.p[2])
            val pulse = 1 + sin(game.time * 6) * 0.12f
            val r = thing.r * 2.4f * pulse * game.focal / viewZ
            drawSprite(canvas, pickupSprite, screenX, screenY, r, fade, lighter = true)
            glowStroke.color = rgba(255, 255, 255, 0.55f * fade)
            glowStroke.strokeWidth = max(1f, r * 0.04f)
            val ring = r * 0.62f
            val startDegrees = Math.toDegrees((game.time * 3).toDouble()).toFloat() % 360f
            canvas.drawArc(screenX - ring, screenY - ring, screenX + ring, screenY + ring, startDegrees, 234f, false, glowStroke)
        }
    }

    private fun drawSolids(canvas: Canvas) {
        painted.clear()
        poolUsed = 0
        for (thing in game.things) {
            val mesh = thing.mesh ?: continue
            rotation(thing.rot[0], thing.rot[1], thing.rot[2], matrix)
            val tint = (1 - (game.time - thing.hitAt) * 6).coerceIn(0f, 1f) * 0.6f
            paintMesh(mesh, matrix, thing.p, thing.p[2], thing.kind != Kind.Rock, tint)
        }
        paintDuck()
        paintHelmets()
        painted.sortWith(byDepth)
        for (face in painted) {
            if (face.glass) {
                drawSprite(canvas, glassSprite, face.x, face.y, face.radius, face.fade, lighter = false)
                continue
            }
            facePaint.color = face.color
            path.rewind()
            path.moveTo(face.points[0], face.points[1])
            for (i in 1 until face.corners) path.lineTo(face.points[i * 2], face.points[i * 2 + 1])
            path.close()
            canvas.drawPath(path, facePaint)
        }
    }

    private fun nextFace(): PaintedFace {
        if (poolUsed == pool.size) pool.add(PaintedFace())
        return pool[poolUsed++].also { painted.add(it) }
    }

    private fun paintDuck() {
        val d = game.duck
        val duckMatrix = game.duckMatrix()
        val origin = game.duckOrigin()
        val squashY = 1 - d.squish * 0.16f
        val squashXZ = 1 + d.squish * 0.08f
        paintMesh(game.body, duckMatrix, origin, DUCK_Z, true, 0f, scaleX = squashXZ, scaleY = squashY, scaleZ = squashXZ)
        paintMesh(game.jetpack, duckMatrix, origin, DUCK_Z, true, 0f, scaleX = squashXZ, scaleY = squashY, scaleZ = squashXZ)
        for (gun in 0 until if (game.dual) 2 else 1) {
            val kick = game.recoil[gun] * 0.1f
            paintMesh(
                game.blasters[gun], duckMatrix, origin, DUCK_Z, true, 0f,
                offsetY = kick * 0.6f, offsetZ = -kick,
                scaleX = squashXZ, scaleY = squashY, scaleZ = squashXZ,
            )
        }
        multiply(duckMatrix, game.headMatrix(), combined)
        transform(duckMatrix, DuckNeck[0], DuckNeck[1] * squashY, DuckNeck[2], origin, shift)
        paintMesh(game.head, combined, shift, DUCK_Z, true, 0f)
    }

    private fun paintMesh(
        mesh: Mesh,
        m: FloatArray,
        t: FloatArray,
        z: Float,
        glossy: Boolean,
        tint: Float,
        offsetY: Float = 0f,
        offsetZ: Float = 0f,
        scaleX: Float = 1f,
        scaleY: Float = 1f,
        scaleZ: Float = 1f,
    ) {
        val count = mesh.vertexCount
        if (cameraPoints.size < count * 3) {
            cameraPoints = FloatArray(count * 3)
            screenPoints = FloatArray(count * 2)
        }
        val vertices = mesh.vertices
        val view = cameraPoints
        val screen = screenPoints
        for (i in 0 until count) {
            val x = vertices[i * 3] * scaleX
            val y = (vertices[i * 3 + 1] + offsetY) * scaleY
            val zz = (vertices[i * 3 + 2] + offsetZ) * scaleZ
            val visible = toScreen(
                m[0] * x + m[1] * y + m[2] * zz + t[0],
                m[3] * x + m[4] * y + m[5] * zz + t[1],
                m[6] * x + m[7] * y + m[8] * zz + t[2],
            )
            view[i * 3] = viewX
            view[i * 3 + 1] = viewY
            view[i * 3 + 2] = viewZ
            screen[i * 2] = if (visible) screenX else Float.NaN
            screen[i * 2 + 1] = screenY
        }
        val fog = fogAt(z)
        val palette = mesh.palette
        for (f in mesh.faces.indices) {
            val corners = mesh.faces[f]
            val a = corners[0] * 3
            val b = corners[1] * 3
            val c = corners[2] * 3
            val ux = view[c] - view[a]
            val uy = view[c + 1] - view[a + 1]
            val uz = view[c + 2] - view[a + 2]
            val vx = view[b] - view[a]
            val vy = view[b + 1] - view[a + 1]
            val vz = view[b + 2] - view[a + 2]
            val nx = uy * vz - uz * vy
            val ny = uz * vx - ux * vz
            val nz = ux * vy - uy * vx
            val cx = (view[a] + view[b] + view[c]) / 3
            val cy = (view[a + 1] + view[b + 1] + view[c + 1]) / 3
            val cz = (view[a + 2] + view[b + 2] + view[c + 2]) / 3
            if (nx * cx + ny * cy + nz * cz >= 0) continue
            var hidden = false
            var depth = 0f
            for (corner in corners) {
                if (screen[corner * 2].isNaN()) {
                    hidden = true
                    break
                }
                depth += view[corner * 3 + 2]
            }
            if (hidden) continue

            val length = sqrt(nx * nx + ny * ny + nz * nz).takeIf { it > 0f } ?: 1f
            val diffuse = max(0f, (nx * Light[0] + ny * Light[1] + nz * Light[2]) / length)
            var shade = 0.28f + diffuse * 0.72f
            if (glossy) shade += diffuse.pow(14) * 0.45f
            val material = mesh.materials[f] * 3
            val ambient = (1 - shade) * 0.6f
            var red = palette[material] * shade + 50 * ambient
            var green = palette[material + 1] * shade + 16 * ambient
            var blue = palette[material + 2] * shade + 60 * ambient
            if (tint > 0) {
                red += (255 - red) * tint
                green += (255 - green) * tint
                blue += (255 - blue) * tint
            }
            red += (FOG_RED - red) * fog
            green += (FOG_GREEN - green) * fog
            blue += (FOG_BLUE - blue) * fog

            val face = nextFace()
            face.glass = false
            face.corners = corners.size
            face.depth = depth / corners.size
            face.color = Color.rgb(
                red.toInt().coerceIn(0, 255),
                green.toInt().coerceIn(0, 255),
                blue.toInt().coerceIn(0, 255),
            )
            for (i in corners.indices) {
                face.points[i * 2] = screen[corners[i] * 2]
                face.points[i * 2 + 1] = screen[corners[i] * 2 + 1]
            }
        }
    }

    private fun paintHelmet(center: FloatArray, radius: Float, fade: Float) {
        if (!toScreen(center)) return
        val face = nextFace()
        face.glass = true
        face.depth = viewZ - radius * 0.9f
        face.x = screenX
        face.y = screenY
        face.radius = radius * game.focal / viewZ
        face.fade = fade
    }

    private fun paintHelmets() {
        paintHelmet(game.headPoint(HEAD_X, HEAD_Y, HEAD_Z, point), HELMET_RADIUS, 1f)
        for (thing in game.things) {
            if (thing.kind != Kind.Duckling) continue
            rotation(thing.rot[0], thing.rot[1], thing.rot[2], matrix)
            transform(
                matrix,
                (DuckNeck[0] + HEAD_X) * DUCKLING_SCALE,
                (DuckNeck[1] + HEAD_Y) * DUCKLING_SCALE,
                (DuckNeck[2] + HEAD_Z) * DUCKLING_SCALE,
                thing.p,
                point,
            )
            paintHelmet(point, HELMET_RADIUS * DUCKLING_SCALE, 1 - fogAt(thing.p[2]))
        }
    }

    private fun drawChain(canvas: Canvas) {
        val plug = game.plug ?: return
        val fade = 1 - fogAt(plug.p[2])
        val z = plug.p[2] - 1.1f
        stroke.color = rgba(220, 215, 235, 0.85f * fade)
        stroke.strokeWidth = max(1f, 0.06f * game.focal / z)
        val r = 0.16f * game.focal / z
        for (i in 0 until 22) {
            val sway = sin(game.time * 1.4f + i * 0.3f) * i * 0.04f
            if (!toScreen(plug.p[0] + sway, plug.p[1] + 0.6f + i * 0.5f, z)) continue
            val rx = r * if (i % 2 == 1) 0.35f else 0.7f
            canvas.drawOval(screenX - rx, screenY - r, screenX + rx, screenY + r, stroke)
        }
    }

    private fun drawBubbles(canvas: Canvas) {
        for (bubble in game.bubbles) {
            if (!toScreen(bubble.p)) continue
            val r = max(2f, 0.22f * game.focal / viewZ) * (1 + sin(game.time * 20 + bubble.life * 9) * 0.06f)
            drawSprite(canvas, bubbleSprite, screenX, screenY, r, 1f, lighter = false)
        }
    }

    private fun drawJets(canvas: Canvas) {
        val duckMatrix = game.duckMatrix()
        val origin = game.duckOrigin()
        val flicker = 0.85f + Random.nextFloat() * 0.15f
        for (nozzle in JetNozzles) {
            transform(duckMatrix, nozzle[0], nozzle[1], nozzle[2], origin, point)
            if (!toScreen(point)) continue
            val radius = (0.09f + sound.energy * 0.1f) * game.focal * flicker / viewZ
            drawSprite(canvas, jetSprite, screenX, screenY, radius * 2.6f, 1f, lighter = true)
        }
        for (gun in 0 until if (game.dual) 2 else 1) {
            val kick = game.recoil[gun]
            if (kick <= 0) continue
            blasterMuzzle(if (gun == 0) 1 else -1, point)
            transform(duckMatrix, point[0], point[1], point[2], origin, point)
            if (!toScreen(point)) continue
            val radius = (0.05f + kick * 0.2f) * game.focal / viewZ
            drawSprite(canvas, muzzleSprite, screenX, screenY, radius * 2, kick, lighter = true)
        }
    }

    private fun drawParticles(canvas: Canvas) {
        glowStroke.strokeWidth = 1f
        for (particle in game.particles) {
            if (!toScreen(particle.p)) continue
            val k = particle.life / particle.max
            val size = max(1f, particle.size * game.focal / viewZ)
            if (particle.ring) {
                glowStroke.color = withAlpha(particle.color, k * 0.85f)
                canvas.drawCircle(screenX, screenY, size / 2, glowStroke)
            } else {
                glow.color = withAlpha(particle.color, k * 0.9f)
                canvas.drawRect(screenX - size / 2, screenY - size / 2, screenX + size / 2, screenY + size / 2, glow)
            }
        }
    }

    private fun drawBand(canvas: Canvas) {
        val bandHeight = bandHeight()
        val top = bandTop()
        val energy = sound.energy
        fill.color = rgba(7, 6, 11, 0.55f)
        canvas.drawRect(0f, top, width, height, fill)

        BandBars.forEachIndexed { i, bar ->
            val y = top + bandHeight / 2 + sin(game.time * bar[3] + bar[4]) * bandHeight * 0.36f
            val half = 10 + energy * 10
            barPaint.shader = barShaders[i]
            barPaint.alpha = ((0.22f + energy * 0.4f).coerceIn(0f, 1f) * 255).toInt()
            canvas.save()
            canvas.translate(0f, y - half)
            canvas.scale(1f, half * 2)
            canvas.drawRect(0f, 0f, width, 1f, barPaint)
            canvas.restore()
        }

        val text = texts.scroll
        if (text.isEmpty()) return
        val px = if (compact) 3f else 4f
        val advance = PixelFont.advance(px)
        val offset = game.scrollX % (text.length * advance)
        val first = floor(offset / advance).toInt()
        val visible = ceil(width / advance).toInt() + 2
        canvas.save()
        canvas.clipRect(0f, top, width, top + bandHeight)
        for (i in 0 until visible) {
            val x = i * advance - offset % advance
            val y = top + bandHeight / 2 - 3.5f * px + sin((x + game.time * 240) / 70) * bandHeight * 0.16f
            PixelFont.glyph(canvas, text[(first + i) % text.length], x, y, px, scrollPaint)
        }
        canvas.restore()
    }

    private fun label(canvas: Canvas, text: String, x: Float, y: Float, px: Float, color: Int) {
        textPaint.color = color
        PixelFont.text(canvas, text, x, y, px, textPaint)
    }

    private fun drawPanel(canvas: Canvas, margin: Float): Float {
        val px = 2f
        val top = game.topInset + margin
        label(canvas, texts.song, margin, top, px, rgba(183, 156, 255, 0.9f))

        val gap = 8f
        val widest = if (compact) 64f else 92f
        val scopeWidth = min(widest, (width - margin - CONTROLS_RESERVE - gap * (SCOPE_CHANNELS - 1)) / SCOPE_CHANNELS)
        val scopeHeight = if (compact) 22f else 28f
        val scopeTop = top + 9 * px + 10
        val scopes = sound.scopes
        val live = sound.energy > 0.001f && !sound.muted
        stroke.strokeWidth = 1f
        for (channel in 0 until SCOPE_CHANNELS) {
            val x = margin + channel * (scopeWidth + gap)
            val flash = sound.flashes[channel]
            stroke.color = rgba(110, 139, 255, 0.28f)
            canvas.drawRect(x + 0.5f, scopeTop + 0.5f, x + 0.5f + scopeWidth, scopeTop + 0.5f + scopeHeight, stroke)
            stroke.color = rgba(190, 210, 255, 0.5f + flash * 0.5f)
            val middle = scopeTop + scopeHeight / 2
            if (live) {
                path.rewind()
                for (i in 0 until SCOPE_WIDTH) {
                    val sx = x + i / (SCOPE_WIDTH - 1f) * scopeWidth
                    val sy = middle - scopes[channel * SCOPE_WIDTH + i].coerceIn(-1f, 1f) * (scopeHeight / 2 - 2)
                    if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                }
                canvas.drawPath(path, stroke)
            } else {
                canvas.drawLine(x, middle + 0.5f, x + scopeWidth, middle + 0.5f, stroke)
            }
            val meterTop = scopeTop + scopeHeight + 4
            fill.color = rgba(110, 139, 255, 0.25f)
            canvas.drawRect(x, meterTop, x + scopeWidth, meterTop + 3, fill)
            fill.color = if (flash > 0.5f) PINK else PERIWINKLE
            canvas.drawRect(x, meterTop, x + sound.levels[channel].coerceIn(0f, 1f) * scopeWidth, meterTop + 3, fill)
            label(canvas, "0${channel + 1}", x, scopeTop + scopeHeight + 11, px, if (flash > 0.3f) Color.WHITE else rgba(138, 138, 146, 0.9f))
        }

        val readoutY = scopeTop + scopeHeight + 11 + 7 * px + 8
        val key = (sound.order shl 20) or (sound.pattern shl 10) or sound.row
        if (key != readoutKey) {
            readoutKey = key
            val position = "POS %02X/%02X PAT %02X ROW %02X".format(sound.order, sound.orderCount, sound.pattern, sound.row)
            readout = if (compact) position else "$position  BPM ${sound.bpm}"
        }
        label(canvas, if (sound.muted) texts.muted else readout, margin, readoutY, px, rgba(138, 138, 146, 0.95f))
        return readoutY
    }

    private fun drawHud(canvas: Canvas) {
        val px = 2f
        val margin = if (compact) 12f else 18f
        val readoutY = drawPanel(canvas, margin)

        val scorePx = if (compact) 3f else 4f
        val scoreY = readoutY + 7 * px + 10
        label(canvas, "${texts.popped} ${game.popped.toString().padStart(3, '0')}", margin, scoreY, scorePx, if (game.flash > 0.05f) Color.WHITE else YELLOW)
        label(canvas, "${texts.ducklings} ${game.ducklings.toString().padStart(2, '0')}", margin, scoreY + 7 * scorePx + 8, px, PINK)

        val hudBottom = scoreY + 7 * scorePx + 8 + 7 * px
        val bannerPx = if (compact) 3f else 4f
        val bannerY = max(height * 0.2f, hudBottom + 18)
        val plug = game.plug
        if (plug != null && plug.p[2] < BOSS_Z + 30) drawBossBar(canvas, plug, bannerY + 7 * bannerPx + 18)

        if (!game.started) return
        val since = game.time - game.startedAt
        val line: String
        var color = Color.WHITE
        val alpha: Float
        if (game.time < game.bannerUntil) {
            line = game.bannerText
            color = game.bannerColor
            alpha = ((game.bannerUntil - game.time) * 3).coerceIn(0f, 1f)
        } else if (since > 0.8f && since < HINT_SECONDS) {
            line = texts.tapToSqueak
            alpha = min(since - 0.8f, HINT_SECONDS - since).coerceIn(0f, 1f) * 0.85f
        } else {
            return
        }
        var linePx = bannerPx
        while (linePx > 1f && PixelFont.width(line, linePx) > width - 16) linePx -= 1f
        label(canvas, line, (width - PixelFont.width(line, linePx)) / 2, bannerY, linePx, withAlpha(color, alpha))
    }

    private fun drawBossBar(canvas: Canvas, plug: Thing, below: Float) {
        val barWidth = min(if (compact) 180f else 260f, width - 40)
        val x = (width - barWidth) / 2
        val y = max(height * 0.28f, below)
        label(canvas, texts.bathPlug, (width - PixelFont.width(texts.bathPlug, 2f)) / 2, y, 2f, PINK)
        stroke.strokeWidth = 1f
        stroke.color = rgba(255, 79, 216, 0.6f)
        canvas.drawRect(x + 0.5f, y + 20.5f, x + 0.5f + barWidth, y + 28.5f, stroke)
        fill.color = if (game.time - plug.hitAt < 0.1f) Color.WHITE else PINK
        canvas.drawRect(x + 2, y + 22, x + 2 + (barWidth - 3) * plug.hp / BOSS_HP, y + 27, fill)
    }
}
