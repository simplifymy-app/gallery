package app.simplifymy.gallery.feature.about

import android.graphics.Canvas
import android.util.Log
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

internal const val WORLD_SPEED = 22f
internal const val DUCK_Z = 6f
internal const val FAR = 110f
internal const val BOSS_HP = 20
internal const val BOSS_Z = 34f
internal const val HINT_SECONDS = 4.5f
internal const val DUCKLING_SCALE = 0.42f

private const val BUBBLE_SPEED = 70f
private const val FIRE_COOLDOWN = 0.2f
private const val MAX_THINGS = 9
private const val Y_MIN = -2.3f
private const val Y_MAX = 3.6f
private const val BOSS_EVERY = 24
private const val UPGRADE_AFTER = 10
private const val BODY_OFFSET = 0.55f
private const val COMPACT_WIDTH = 700f
private const val TAU = (PI * 2).toFloat()

private const val WHITE = 0xFFFFFF
private const val CYAN = 0x5AC8E6
private const val PINK = 0xFF4FD8
private const val YELLOW = 0xFFD640
private const val OPAQUE = 0xFF000000.toInt()

internal enum class Kind(val collectible: Boolean = false) {
    Soap, Bottle, Rock, Duckling(true), Hole, Plug, Blaster(true)
}

internal class Thing(
    val kind: Kind,
    val mesh: Mesh?,
    val p: FloatArray,
    val v: FloatArray,
    val r: Float,
    var hp: Int,
    val rot: FloatArray,
    val spin: FloatArray,
) {
    var hitAt = -10f
    var touched = false
}

internal class Bubble(val p: FloatArray, val v: FloatArray) {
    val prev: FloatArray = p.copyOf()
    var life = 1.3f
}

internal class Particle(
    val p: FloatArray,
    val v: FloatArray,
    var life: Float,
    val max: Float,
    val color: Int,
    val size: Float,
    val ring: Boolean,
)

internal class Star(var x: Float, var y: Float, var z: Float, var pz: Float, var hue: Float)

internal class DuckPose {
    var x = 0f
    var y = -7f
    var vx = 0f
    var vy = 0f
    var roll = 0f
    var yaw = 0f
    var pitch = 0f
    var spin = 0f
    var spinV = 0f
    var squish = 0f
    var headYaw = 0f
    var lookAt = 8f
    var lookUntil = 0f

    fun reset() {
        x = 0f
        y = -7f
        vx = 0f
        vy = 0f
        roll = 0f
        yaw = 0f
        pitch = 0f
        spin = 0f
        spinV = 0f
        squish = 0f
        headYaw = 0f
    }
}

internal class Camera {
    var x = 0f
    var y = 0.9f
    var roll = 0f
    var shakeX = 0f
    var shakeY = 0f

    fun reset() {
        x = 0f
        y = 0.9f
        roll = 0f
        shakeX = 0f
        shakeY = 0f
    }
}

private fun rand(from: Float, to: Float) = from + Random.nextFloat() * (to - from)

internal fun fogAt(z: Float) = ((z - 30f) / 80f).coerceIn(0f, 1f) * 0.8f

internal class SpaceDuck(private val sound: EggSound, private val texts: EggTexts) {
    var width = 1f
        private set
    var height = 1f
        private set
    var topInset = 0f
        private set
    var bottomInset = 0f
        private set
    var focal = 1f
        private set
    var started = false
        private set
    var startedAt = 0f
        private set
    var time = 0f
        private set
    var holdFire = false

    val duck = DuckPose()
    val camera = Camera()
    val stars = ArrayList<Star>()
    val things = ArrayList<Thing>()
    val bubbles = ArrayList<Bubble>()
    val particles = ArrayList<Particle>()
    val recoil = FloatArray(2)
    val body = buildDuckBody()
    val head = buildDuckHead()
    val jetpack = buildJetpack()
    val blasters = arrayOf(buildBlaster(1), buildBlaster(-1))
    var dual = false
        private set
    var flash = 0f
        private set
    var popped = 0
        private set
    var ducklings = 0
        private set
    var plug: Thing? = null
        private set
    var bannerText = ""
        private set
    var bannerColor = OPAQUE or WHITE
        private set
    var bannerUntil = 0f
        private set
    var scrollX = 0f
        private set

    private val duckling = buildDuckling(DUCKLING_SCALE)
    private val painter = SpaceDuckPainter(this, sound, texts)
    private val duckMatrix = FloatArray(9)
    private val headMatrix = FloatArray(9)
    private val origin = FloatArray(3)
    private val muzzle = FloatArray(3)
    private val scratch = FloatArray(3)
    private val aim = FloatArray(3)

    private var xBound = 6.5f
    private var particleScale = 1f
    private var shake = 0f
    private var nextSpawn = 0.8f
    private var firstThing = true
    private var lastHole = 0f
    private var fireAt = 0f
    private var nextBossAt = BOSS_EVERY
    private var nextUpgradeAt = 0f
    private var throwAt = 0f
    private var pace = 1f
    private var steering = false
    private var steerX = 0f
    private var steerY = 0f
    private var tapFire = false
    private var manualUntil = 0f
    private var lastFireInput = -100f
    private var autoFireAt = 0f
    private var forceX = 0f
    private var forceY = 0f

    fun resize(width: Float, height: Float, topInset: Float, bottomInset: Float) {
        this.width = max(1f, width)
        this.height = max(1f, height)
        this.topInset = topInset
        this.bottomInset = bottomInset
        val compact = this.width < COMPACT_WIDTH
        particleScale = if (compact) 0.55f else 1f
        val starCount = if (compact) 240 else 420
        while (stars.size < starCount) stars.add(Star(0f, 0f, 0f, 0f, 0f).also { respawn(it, true) })
        while (stars.size > starCount) stars.removeAt(stars.lastIndex)
        focal = min(this.height, this.width * 1.45f) * 0.95f
        val half = 0.9f * focal / DUCK_Z
        xBound = ((this.width / 2 - half - 12) / (0.4f * focal / DUCK_Z)).coerceIn(1.2f, 6.5f)
        painter.resize()
    }

    fun steer(x: Float, y: Float) {
        steering = true
        steerX = x.coerceIn(-1f, 1f)
        steerY = y.coerceIn(-1f, 1f)
    }

    fun releaseSteer() {
        steering = false
    }

    fun tapFire() {
        tapFire = true
    }

    fun start() {
        if (started) return
        started = true
        startedAt = time
    }

    fun update(dt: Float) {
        time += dt
        try {
            step(dt)
            check((duck.x + duck.y + camera.x + camera.y + sound.energy).isFinite()) { "non-finite world state" }
        } catch (failure: RuntimeException) {
            Log.e("SpaceDuck", "frame failed, resetting the scene", failure)
            resetScene()
        }
    }

    fun draw(canvas: Canvas) {
        try {
            painter.draw(canvas)
        } catch (failure: RuntimeException) {
            Log.e("SpaceDuck", "draw failed, resetting the scene", failure)
            resetScene()
        }
    }

    fun duckMatrix(): FloatArray = rotation(duck.pitch, duck.yaw + duck.spin, duck.roll, duckMatrix)

    fun duckOrigin(): FloatArray {
        origin[0] = duck.x
        origin[1] = duck.y - BODY_OFFSET + sin(time * 2.2f) * 0.07f
        origin[2] = DUCK_Z
        return origin
    }

    fun headMatrix(): FloatArray = rotation(-duck.squish * 0.25f, duck.headYaw, 0f, headMatrix)

    fun headPoint(x: Float, y: Float, z: Float, out: FloatArray): FloatArray {
        transform(headMatrix(), x, y, z, DuckNeck, scratch)
        return transform(duckMatrix(), scratch[0], scratch[1], scratch[2], duckOrigin(), out)
    }

    private fun respawn(star: Star, anyDepth: Boolean) {
        star.z = if (anyDepth) rand(1f, FAR) else FAR
        star.pz = star.z
        star.x = rand(-45f, 45f)
        star.y = rand(-26f, 26f)
        star.hue = Random.nextFloat()
    }

    private fun resetScene() {
        duck.reset()
        camera.reset()
        things.clear()
        bubbles.clear()
        particles.clear()
        plug = null
        shake = 0f
        flash = 0f
        nextSpawn = time + 0.8f
        for (star in stars) respawn(star, true)
    }

    private fun step(dt: Float) {
        val speed = WORLD_SPEED * pace * (1 + sound.energy * 1.1f)

        for (star in stars) {
            star.pz = star.z
            star.z -= speed * dt * 1.4f
            if (star.z < 0.6f) respawn(star, false)
        }

        steerStep(dt)
        fireStep()
        thingsStep(dt, speed)
        bubblesStep(dt)

        for (particle in particles) {
            particle.life -= dt
            particle.p[0] += particle.v[0] * dt
            particle.p[1] += particle.v[1] * dt
            particle.p[2] += (particle.v[2] - speed) * dt
            particle.v[0] *= 0.985f
            particle.v[1] *= 0.985f
        }
        particles.removeAll { it.life <= 0 || it.p[2] <= 0.5f }

        spawn()

        recoil[0] = max(0f, recoil[0] - dt * 7)
        recoil[1] = max(0f, recoil[1] - dt * 7)
        shake = max(0f, shake - dt * 2.2f)
        flash = max(0f, flash - dt * 3)
        val follow = min(1f, dt * 3.2f)
        camera.x += (duck.x * 0.6f - camera.x) * follow
        camera.y += (duck.y * 0.7f + 0.9f - camera.y) * follow
        camera.roll += (duck.roll * 0.22f - camera.roll) * follow
        val amplitude = shake * shake * 0.35f
        camera.shakeX = (Random.nextFloat() - 0.5f) * amplitude
        camera.shakeY = (Random.nextFloat() - 0.5f) * amplitude
        scrollX += dt * if (width < 600) 70 else 96
    }

    private fun steerStep(dt: Float) {
        val d = duck
        if (steering && (steerX != 0f || steerY != 0f)) manualUntil = time + 1.2f

        if (time < manualUntil) {
            forceX = if (steering) steerX * 34 else 0f
            forceY = if (steering) steerY * 30 else 0f
        } else {
            autopilot()
        }
        for (thing in things) {
            if (thing.kind != Kind.Hole) continue
            val dz = thing.p[2] - DUCK_Z
            if (abs(dz) > 9) continue
            val dx = thing.p[0] - d.x
            val dy = thing.p[1] - d.y
            val distance = hypot(dx, dy)
            if (distance > 5 || distance < 0.01f) continue
            val pull = (1 - abs(dz) / 9) * (1 - distance / 5) * 70
            forceX += dx / distance * pull
            forceY += dy / distance * pull
        }
        if (d.x > xBound) forceX -= (d.x - xBound) * 40
        if (d.x < -xBound) forceX -= (d.x + xBound) * 40
        if (d.y > Y_MAX) forceY -= (d.y - Y_MAX) * 40
        if (d.y < Y_MIN) forceY -= (d.y - Y_MIN) * 40

        d.vx += (forceX - d.vx * 2.6f) * dt
        d.vy += (forceY - d.vy * 2.6f) * dt
        d.vx = d.vx.coerceIn(-16f, 16f)
        d.vy = d.vy.coerceIn(-12f, 12f)
        d.x += d.vx * dt
        d.y += d.vy * dt

        d.spinV *= exp(-dt * 2.2f)
        d.spin += d.spinV * dt
        if (abs(d.spinV) < 0.4f) d.spin += (round(d.spin / TAU) * TAU - d.spin) * min(1f, dt * 4)
        d.squish = max(0f, d.squish - dt * 5)

        if (time > d.lookAt) {
            d.lookUntil = time + 1.3f
            d.lookAt = time + rand(7f, 13f)
        }
        val lookTarget = if (time < d.lookUntil) PI.toFloat() * 0.8f * sign(sin(d.lookAt)) else 0f
        d.headYaw += (lookTarget - d.headYaw) * min(1f, dt * 7)

        val ease = min(1f, dt * 6)
        d.roll += (-d.vx * 0.06f - d.roll) * ease
        d.yaw += (d.vx * 0.03f - d.yaw) * ease
        d.pitch += (d.vy * 0.035f - d.pitch) * ease
    }

    private fun autopilot() {
        val d = duck
        forceX = -d.x * 3
        forceY = -d.y * 3.4f
        for (thing in things) {
            val dz = thing.p[2] - DUCK_Z
            if (dz < 0 || dz > 60 || thing.kind == Kind.Plug) continue
            val eta = dz / (WORLD_SPEED * pace - thing.v[2])
            val dx = d.x - (thing.p[0] + thing.v[0] * eta)
            val dy = d.y - (thing.p[1] + thing.v[1] * eta)
            val distance = hypot(dx, dy)
            val closeness = 1 - dz / 60
            val urgency = closeness * closeness * 60
            if (thing.kind.collectible) {
                val blaster = thing.kind == Kind.Blaster
                if (distance < (if (blaster) 8 else 5) && distance > 0.05f) {
                    val k = min(distance, 1.5f) * urgency * if (blaster) 0.6f else 0.35f
                    forceX -= dx / distance * k
                    forceY -= dy / distance * k
                }
                continue
            }
            val need = thing.r + if (thing.kind == Kind.Hole) 3.2f else 1.9f
            if (distance >= need) continue
            val ux = if (distance > 0.05f) dx / distance else 0.9f
            val uy = if (distance > 0.05f) dy / distance else 0.45f
            forceX += ux * (need - distance) * urgency
            forceY += uy * (need - distance) * urgency
        }
    }

    private fun fireStep() {
        val wants = holdFire || tapFire
        if (wants) lastFireInput = time
        var shoot = wants && (time >= fireAt || tapFire)
        tapFire = false
        if (!shoot && time - lastFireInput > 9 && time >= autoFireAt) {
            val target = pickTarget()
            if (target != null && target.p[2] < 55) {
                shoot = true
                autoFireAt = time + rand(0.5f, 1.4f)
            }
        }
        if (!shoot) return
        fireAt = time + FIRE_COOLDOWN

        val d = duck
        d.squish = 1f
        d.lookUntil = 0f
        d.headYaw *= 0.3f
        val target = pickTarget()
        if (target != null) {
            val eta = (target.p[2] - DUCK_Z) / BUBBLE_SPEED
            val closing = WORLD_SPEED * pace - target.v[2]
            aim[0] = target.p[0] + target.v[0] * eta
            aim[1] = target.p[1] + target.v[1] * eta
            aim[2] = target.p[2] - closing * eta
        } else {
            aim[0] = d.x + d.yaw * 40
            aim[1] = d.y + d.pitch * 40
            aim[2] = DUCK_Z + 60
        }
        val matrix = duckMatrix()
        val from = duckOrigin()
        for (gun in 0 until if (dual) 2 else 1) {
            val side = if (gun == 0) 1 else -1
            blasterMuzzle(side, muzzle)
            val start = transform(matrix, muzzle[0], muzzle[1], muzzle[2], from, FloatArray(3))
            val dx = aim[0] - start[0]
            val dy = aim[1] - start[1]
            val dz = aim[2] - start[2]
            val length = sqrt(dx * dx + dy * dy + dz * dz).takeIf { it > 0f } ?: 1f
            val k = BUBBLE_SPEED / length
            bubbles.add(Bubble(start, floatArrayOf(dx * k, dy * k, dz * k)))
            recoil[gun] = 1f
        }
        squeak()
    }

    private fun pickTarget(): Thing? {
        var best: Thing? = null
        var bestScore = Float.MAX_VALUE
        for (thing in things) {
            if (thing.kind.collectible || thing.kind == Kind.Hole || thing.hp <= 0) continue
            val dz = thing.p[2] - DUCK_Z
            if (dz < 3) continue
            val lateral = hypot(thing.p[0] - duck.x, thing.p[1] - duck.y)
            if (lateral > thing.r + 3.5f + dz * 0.08f) continue
            val score = lateral / (thing.r + 2) + dz * 0.02f
            if (score < bestScore) {
                bestScore = score
                best = thing
            }
        }
        return best
    }

    private fun spawn() {
        if (plug != null) {
            if (time > nextSpawn) {
                if (Random.nextFloat() < 0.4f) spawnThing(Kind.Duckling)
                nextSpawn = time + rand(2.5f, 4f)
            }
            return
        }
        if (popped >= nextBossAt) {
            spawnPlug()
            return
        }
        if (upgradeDue()) {
            spawnThing(Kind.Blaster)
            nextUpgradeAt = time + 14
            say(texts.blasterIncoming, CYAN, 2f)
            return
        }
        if (time < nextSpawn || things.count { !it.kind.collectible } >= MAX_THINGS) return
        val roll = Random.nextFloat()
        val holeReady = time - lastHole > 9 && !firstThing
        val kind = when {
            firstThing -> Kind.Rock
            roll < 0.28f -> Kind.Soap
            roll < 0.5f -> Kind.Bottle
            roll < 0.68f -> Kind.Rock
            roll < 0.9f || !holeReady -> Kind.Duckling
            else -> Kind.Hole
        }
        spawnThing(kind)
        nextSpawn = time + rand(0.8f, 1.7f) / pace
    }

    private fun upgradeDue() =
        !dual && popped >= UPGRADE_AFTER && time > nextUpgradeAt && things.none { it.kind == Kind.Blaster }

    private fun spawnThing(kind: Kind, at: FloatArray? = null, velocity: FloatArray? = null) {
        val first = firstThing
        firstThing = false
        val aimed = first || Random.nextFloat() < 0.5f
        val spread = xBound * 1.4f
        val x = if (first) duck.x else duck.x + if (aimed) rand(-1.4f, 1.4f) else rand(-spread, spread)
        val y = if (first) duck.y else duck.y + if (aimed) rand(-0.9f, 0.9f) else rand(-4f, 4f)
        val tumble = when {
            kind.collectible -> 0.5f
            kind == Kind.Hole -> 0f
            else -> 1.4f
        }
        val p = at?.copyOf() ?: floatArrayOf(x, y, FAR - 4)
        val v = velocity ?: floatArrayOf(rand(-0.5f, 0.5f), rand(-0.4f, 0.4f), -WORLD_SPEED * rand(-0.1f, 0.15f))
        val rot = floatArrayOf(rand(0f, 6f), rand(0f, 6f), rand(0f, 6f))
        val spin = floatArrayOf(rand(-tumble, tumble), rand(-tumble, tumble), rand(-tumble, tumble) * 0.6f)
        things.add(
            when (kind) {
                Kind.Soap -> Thing(kind, buildSoap(), p, v, 0.85f, 1, rot, spin)
                Kind.Bottle -> Thing(kind, buildBottle(), p, v, 1.1f, 2, rot, spin)
                Kind.Duckling -> Thing(kind, duckling, p, v, 0.55f, 1, floatArrayOf(0f, rand(0f, 6f), 0f), spin)
                Kind.Blaster ->
                    Thing(kind, buildBlaster(1, inHand = false), p, v, 0.8f, 1, FloatArray(3), floatArrayOf(0f, 2.4f, 0f))
                Kind.Rock -> {
                    val r = if (first) 2.6f else rand(1.3f, 2.8f)
                    val mesh = if (width < COMPACT_WIDTH) buildRock(r, 4, 8) else buildRock(r)
                    Thing(kind, mesh, p, v, r, if (r > 2) 2 else 1, rot, spin)
                }
                Kind.Hole -> {
                    lastHole = time
                    Thing(kind, null, p, FloatArray(3), 1.2f, 1, rot, spin)
                }
                Kind.Plug -> Thing(kind, buildPlug(), p, FloatArray(3), 3.8f, BOSS_HP, FloatArray(3), FloatArray(3))
            },
        )
    }

    private fun spawnPlug() {
        spawnThing(Kind.Plug, floatArrayOf(0f, 1f, FAR + 10))
        plug = things.last()
        throwAt = time + 3
        say(texts.plugAwakens, PINK, 2.6f)
    }

    private fun thingsStep(dt: Float, speed: Float) {
        val d = duck
        var index = 0
        while (index < things.size) {
            val thing = things[index++]
            if (thing.kind == Kind.Plug) {
                plugStep(thing, dt)
                continue
            }
            val wasAhead = thing.p[2] >= DUCK_Z
            thing.p[0] += thing.v[0] * dt
            thing.p[1] += thing.v[1] * dt
            thing.p[2] += (thing.v[2] - speed) * dt
            thing.rot[0] += thing.spin[0] * dt
            thing.rot[1] += thing.spin[1] * dt
            thing.rot[2] += thing.spin[2] * dt
            if (!wasAhead || thing.p[2] >= DUCK_Z || thing.touched) continue

            val dx = thing.p[0] - d.x
            val dy = thing.p[1] - d.y
            val distance = hypot(dx, dy)
            when (thing.kind) {
                Kind.Hole -> if (distance < thing.r + 0.4f) {
                    thing.touched = true
                    d.spinV += 16
                    shake = max(shake, 0.6f)
                    whoosh()
                    say(texts.spaghettified, CYAN, 1.1f)
                }
                Kind.Blaster -> if (distance <= thing.r + 1.1f) {
                    thing.touched = true
                    thing.hp = 0
                    dual = true
                    flash = 1f
                    sound.quack(1.1f, 3)
                    suds(thing.p, 40, 6f, CYAN)
                    suds(thing.p, 24, 4f, PINK)
                    say(texts.doubleBlaster, CYAN, 2.2f)
                }
                Kind.Duckling -> if (distance <= thing.r + 0.9f) {
                    thing.touched = true
                    thing.hp = 0
                    ducklings += 1
                    sound.quack(1.35f, 2)
                    suds(thing.p, 18, 4f, YELLOW)
                    say(texts.quacks.random(), YELLOW, 0.9f)
                }
                else -> if (distance < thing.r + 0.8f) {
                    thing.touched = true
                    val ux = if (distance > 0.05f) dx / distance else 1f
                    val uy = if (distance > 0.05f) dy / distance else 0f
                    thing.v[0] += ux * 5
                    thing.v[1] += uy * 5
                    thing.spin[1] += rand(3f, 6f)
                    d.vx -= ux * 9
                    d.vy -= uy * 7
                    d.spinV += rand(9f, 13f) * if (ux > 0) 1 else -1
                    shake = max(shake, 1f)
                    bonk()
                    scratch[0] = d.x
                    scratch[1] = d.y
                    scratch[2] = DUCK_Z
                    suds(scratch, 16, 5f, 0xFFC878)
                    say(texts.bonks.random(), WHITE, 0.9f)
                } else if (distance < thing.r + 3.2f) {
                    shake = max(shake, 0.4f)
                }
            }
        }
        things.removeAll { it.hp <= 0 || it.p[2] <= -3 || abs(it.p[0]) >= 60 || abs(it.p[1]) >= 40 }
    }

    private fun plugStep(thing: Thing, dt: Float) {
        thing.p[2] += (BOSS_Z - thing.p[2]) * min(1f, dt * 0.9f)
        thing.p[0] = sin(time * 0.55f) * xBound * 0.7f
        thing.p[1] = 2.6f + sin(time * 0.8f) * 1.4f
        thing.rot[2] = sin(time * 0.9f) * 0.2f
        thing.rot[1] = sin(time * 0.6f) * 0.25f
        if (thing.p[2] < BOSS_Z + 6 && time > throwAt) {
            val eta = 1.4f
            val targetX = duck.x + duck.vx * 0.5f
            val targetY = duck.y + duck.vy * 0.3f
            val from = floatArrayOf(thing.p[0], thing.p[1], thing.p[2] - 4)
            val closing = (from[2] - DUCK_Z) / eta
            val velocity = floatArrayOf(
                (targetX - from[0]) / eta + rand(-0.8f, 0.8f),
                (targetY - from[1]) / eta + rand(-0.6f, 0.6f),
                WORLD_SPEED * pace - closing,
            )
            spawnThing(Kind.Soap, from, velocity)
            throwAt = time + rand(0.9f, 1.6f)
        }
    }

    private fun bubblesStep(dt: Float) {
        for (bubble in bubbles) {
            bubble.p.copyInto(bubble.prev)
            bubble.p[0] += bubble.v[0] * dt
            bubble.p[1] += bubble.v[1] * dt
            bubble.p[2] += bubble.v[2] * dt
            bubble.life -= dt
            for (thing in things) {
                if (thing.hp <= 0 || thing.kind.collectible || thing.kind == Kind.Hole) continue
                if (!segmentHitsSphere(bubble.prev, bubble.p, thing.p, thing.r)) continue
                bubble.life = 0f
                thing.hp -= 1
                thing.hitAt = time
                suds(bubble.p, 8, 4f, WHITE)
                if (thing.hp <= 0) {
                    popThing(thing)
                } else {
                    pop(0f)
                    thing.spin[1] += rand(-2f, 2f)
                    shake = max(shake, 0.15f)
                }
                break
            }
        }
        bubbles.removeAll { it.life <= 0 || it.p[2] >= FAR + 20 }
    }

    private fun popThing(thing: Thing) {
        if (thing.kind == Kind.Plug) {
            plug = null
            popped += 5
            nextBossAt = popped + BOSS_EVERY
            pace = min(1.6f, pace + 0.1f)
            suds(thing.p, 90, 11f, WHITE)
            suds(thing.p, 50, 8f, PINK)
            flash = 1f
            shake = 1.4f
            boom(3f)
            pop(3f)
            say(texts.drainCleared, YELLOW, 2.4f)
            nextSpawn = time + 2
            return
        }
        popped += 1
        flash = min(1f, flash + 0.18f + thing.r * 0.05f)
        shake = max(shake, 0.3f + thing.r * 0.1f)
        if (thing.kind == Kind.Rock) {
            suds(thing.p, (18 + thing.r * 14).roundToInt(), 5 + thing.r * 3, 0xFFAA5A)
            suds(thing.p, (10 + thing.r * 8).roundToInt(), 3 + thing.r * 2, PINK)
            boom(thing.r)
            return
        }
        val bottle = thing.kind == Kind.Bottle
        suds(thing.p, if (bottle) 34 else 22, if (bottle) 7f else 5f, WHITE)
        suds(thing.p, 14, 5f, if (bottle) CYAN else 0xFF96C8)
        pop(if (bottle) 1.5f else 0.8f)
    }

    private fun suds(at: FloatArray, count: Int, power: Float, color: Int) {
        repeat((count * particleScale).roundToInt()) {
            val dx = rand(-1f, 1f)
            val dy = rand(-1f, 1f)
            val dz = rand(-1f, 1f)
            val length = sqrt(dx * dx + dy * dy + dz * dz).takeIf { it > 0f } ?: 1f
            val k = rand(0.3f, 1f) * power / length
            val life = rand(0.45f, 1f)
            particles.add(
                Particle(
                    p = at.copyOf(),
                    v = floatArrayOf(dx * k, dy * k, dz * k),
                    life = life,
                    max = life,
                    color = color,
                    size = rand(0.08f, 0.24f),
                    ring = Random.nextFloat() < 0.6f,
                ),
            )
        }
    }

    private fun say(text: String, color: Int, seconds: Float) {
        bannerText = text
        bannerColor = OPAQUE or color
        bannerUntil = time + seconds
    }

    private fun squeak() {
        val f = rand(0.9f, 1.15f)
        sound.tone(Wave.Triangle, 0.5f, 0f, 620 * f, 0.05f, 1500 * f, 0.17f, 880 * f)
        sound.tone(Wave.Square, 0.06f, 0f, 1240 * f, 0.05f, 2900 * f, 0.12f, 1700 * f)
    }

    private fun pop(size: Float) {
        sound.noise(NoiseFilter.HighPass, 2600f, 7000f, 0.08f, 0.45f + size * 0.1f)
        sound.tone(Wave.Sine, 0.35f, 0f, 900 - size * 150, 0.07f, 260f)
    }

    private fun boom(size: Float) {
        sound.noise(NoiseFilter.LowPass, 900 + size * 200, 80f, 0.4f, 0.5f + size * 0.2f)
    }

    private fun bonk() {
        sound.tone(Wave.Sine, 0.7f, 0f, 240f, 0.18f, 80f)
        sound.noise(NoiseFilter.LowPass, 1400f, 160f, 0.35f, 0.45f)
    }

    private fun whoosh() {
        sound.tone(Wave.Sawtooth, 0.18f, 0f, 900f, 0.6f, 60f)
        sound.noise(NoiseFilter.BandPass, 2400f, 200f, 0.6f, 0.4f)
    }
}

private fun segmentHitsSphere(from: FloatArray, to: FloatArray, center: FloatArray, radius: Float): Boolean {
    val dx = to[0] - from[0]
    val dy = to[1] - from[1]
    val dz = to[2] - from[2]
    val lengthSquared = (dx * dx + dy * dy + dz * dz).takeIf { it > 0f } ?: 1e-6f
    val t = (((center[0] - from[0]) * dx + (center[1] - from[1]) * dy + (center[2] - from[2]) * dz) / lengthSquared)
        .coerceIn(0f, 1f)
    val qx = from[0] + dx * t - center[0]
    val qy = from[1] + dy * t - center[1]
    val qz = from[2] + dz * t - center[2]
    return qx * qx + qy * qy + qz * qz <= radius * radius
}
