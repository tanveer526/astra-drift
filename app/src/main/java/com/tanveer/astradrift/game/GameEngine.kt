package com.tanveer.astradrift.game

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class RunState { READY, RUNNING, PAUSED, OVER }

enum class GameEvent { START, JUMP, DOUBLE_JUMP, LAND, STAR, HIT }

class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    var size: Float,
    val color: Long,
    val gravity: Float = 0f,
    val drag: Float = 1.6f
)

class Obstacle(
    var x: Float,
    val kind: Kind,
    val width: Float,
    val height: Float,
    val spawnY: Float,
    val phase: Float
) {
    enum class Kind { SPIRE, VOIDLING }

    /** Current centre Y for floating obstacles (also used for collision). */
    var centerY: Float = spawnY
}

class StarPickup(var x: Float, var y: Float, val phase: Float) {
    var taken: Boolean = false
}

class Popup(var x: Float, var y: Float, val text: String, var life: Float, val color: Long)

class Meteor(
    var x: Float,
    var y: Float,
    val vx: Float,
    val vy: Float,
    var life: Float,
    val maxLife: Float
)

/**
 * Pure game simulation. Units are pixels; every size/speed is derived from
 * [unit] (the viewport width) so the game feels identical on any screen.
 */
class GameEngine {

    var width = 0f
        private set
    var height = 0f
        private set

    private var unit = 1f

    var state = RunState.READY
        private set

    /** Ambient clock, always running (used for twinkle / float animation). */
    var time = 0f
        private set

    var travel = 0f
        private set
    var score = 0
        private set
    var starsTaken = 0
        private set

    var playerX = 0f
        private set
    var playerY = 0f
        private set
    var playerVY = 0f
        private set
    var radius = 0f
        private set
    var groundY = 0f
        private set

    var speed = 0f
        private set
    var speedFactor = 1f
        private set

    var shake = 0f
        private set
    var flash = 0f
        private set
    var overTime = 0f
        private set

    val obstacles = ArrayList<Obstacle>()
    val stars = ArrayList<StarPickup>()
    val particles = ArrayList<Particle>()
    val popups = ArrayList<Popup>()
    val meteors = ArrayList<Meteor>()

    var onEvent: ((GameEvent) -> Unit)? = null

    // tuning (relative to viewport width "unit")
    private val g = 3.6f
    private val jumpImpulse = 1.18f
    private val baseSpeed = 0.55f
    private val playerRadius = 0.031f
    private val starRadius = 0.013f

    private var spawnTimer = 0f
    private var trailAcc = 0f
    private var meteorTimer = 3f
    private var idleSparkle = 0f
    private var onGround = true
    private var jumps = 0
    private var rng = Random.Default

    private val standY: Float
        get() = groundY - radius

    val particleBudget: Int get() = 240

    fun resize(w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        width = w
        height = h
        unit = w
        radius = unit * playerRadius
        groundY = h * 0.80f
        playerX = w * 0.25f
        if (state == RunState.READY) {
            playerY = standY
        }
        playerY = playerY.coerceAtMost(standY)
    }

    fun onTap() {
        when (state) {
            RunState.READY -> startRun()
            RunState.RUNNING -> jump()
            else -> Unit
        }
    }

    fun startRun() {
        state = RunState.RUNNING
        travel = 0f
        score = 0
        starsTaken = 0
        speedFactor = 1f
        speed = unit * baseSpeed
        obstacles.clear()
        stars.clear()
        popups.clear()
        flash = 0f
        shake = 0f
        playerY = standY
        playerVY = 0f
        onGround = true
        jumps = 0
        spawnTimer = 0.95f
        trailAcc = 0f
        emitBurst(playerX, playerY, 18, LONG_LIGHT, 0.45f)
        onEvent?.invoke(GameEvent.START)
    }

    fun jump() {
        if (state != RunState.RUNNING) return
        if (onGround) {
            playerVY = -unit * jumpImpulse
            onGround = false
            jumps = 1
            emitBurst(playerX - radius * 0.4f, playerY + radius * 0.6f, 8, LONG_LIGHT, 0.22f)
            onEvent?.invoke(GameEvent.JUMP)
        } else if (jumps < 2) {
            playerVY = -unit * jumpImpulse * 0.92f
            jumps = 2
            emitBurst(playerX, playerY, 12, LONG_CYAN, 0.3f)
            onEvent?.invoke(GameEvent.DOUBLE_JUMP)
        }
    }

    fun pause() {
        if (state == RunState.RUNNING) state = RunState.PAUSED
    }

    fun resume() {
        if (state == RunState.PAUSED) state = RunState.RUNNING
    }

    fun quitToReady() {
        state = RunState.READY
        obstacles.clear()
        stars.clear()
        popups.clear()
        particles.clear()
        travel = 0f
        score = 0
        starsTaken = 0
        playerY = standY
        playerVY = 0f
        shake = 0f
        flash = 0f
    }

    fun update(dt: Float) {
        if (dt <= 0f) return
        time += dt
        updateAmbient(dt)
        when (state) {
            RunState.READY -> {
                playerY = standY
                playerVY = 0f
                idleSparkle -= dt
                if (idleSparkle <= 0f) {
                    idleSparkle = 0.12f
                    val a = rng.nextFloat() * 6.283f
                    particles.add(
                        Particle(
                            x = playerX + cos(a) * radius * 1.6f,
                            y = playerY + sin(a) * radius * 1.6f,
                            vx = cos(a) * unit * 0.03f,
                            vy = -unit * 0.05f - rng.nextFloat() * unit * 0.03f,
                            life = 0.9f,
                            maxLife = 0.9f,
                            size = unit * (0.002f + rng.nextFloat() * 0.002f),
                            color = if (rng.nextBoolean()) C_LIGHT else C_CYAN,
                            drag = 0.6f
                        )
                    )
                }
            }

            RunState.RUNNING -> updateRunning(dt)
            RunState.PAUSED -> Unit
            RunState.OVER -> {
                overTime += dt
                playerVY += unit * g * dt
                playerY += playerVY * dt
            }
        }
        updateParticles(dt)
        updatePopups(dt)
        shake = max(0f, shake - dt * 3.4f)
        flash = max(0f, flash - dt * 2.2f)
        trimParticles()
    }

    private fun updateRunning(dt: Float) {
        // difficulty ramps up for roughly the first minute
        speedFactor = 1f + min(travel / unit / 30f, 1.15f)
        speed = unit * baseSpeed * speedFactor
        val dx = speed * dt
        travel += dx

        for (o in obstacles) o.x -= dx
        for (s in stars) s.x -= dx

        // spawn
        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            spawnPattern()
            val pace = 1.55f - min(travel / unit / 240f, 0.35f)
            spawnTimer = pace * (0.62f + rng.nextFloat() * 0.38f)
        }

        // player physics
        playerVY += unit * g * dt
        playerY += playerVY * dt
        if (playerY >= standY) {
            if (!onGround && playerVY > 0f) {
                onEvent?.invoke(GameEvent.LAND)
                emitBurst(playerX, standY + radius * 0.7f, 7, LONG_LIGHT, 0.16f)
            }
            playerY = standY
            playerVY = 0f
            onGround = true
            jumps = 0
        }

        // comet trail
        trailAcc += dt * 68f
        while (trailAcc >= 1f) {
            trailAcc -= 1f
            particles.add(
                Particle(
                    x = playerX - radius * (0.7f + rng.nextFloat() * 0.5f),
                    y = playerY + (rng.nextFloat() - 0.5f) * radius * 0.9f,
                    vx = -speed * (0.25f + rng.nextFloat() * 0.25f),
                    vy = (rng.nextFloat() - 0.5f) * unit * 0.12f,
                    life = 0.38f + rng.nextFloat() * 0.24f,
                    maxLife = 0.62f,
                    size = radius * (0.16f + rng.nextFloat() * 0.22f),
                    color = if (rng.nextFloat() < 0.3f) C_CYAN else C_VIOLET,
                    drag = 0.8f
                )
            )
        }

        // floating obstacles bob
        for (o in obstacles) {
            if (o.kind == Obstacle.Kind.VOIDLING) {
                o.centerY = o.spawnY + sin(time * 2.3f + o.phase) * unit * 0.018f
            }
        }

        // collisions
        for (o in obstacles) {
            if (o.x > playerX + radius * 2f) continue
            if (o.x + o.width < playerX - radius * 2f) continue
            val hit = if (o.kind == Obstacle.Kind.SPIRE) {
                circleHitsRect(
                    playerX, playerY, radius * 0.74f,
                    o.x + o.width * 0.16f, groundY - o.height,
                    o.x + o.width * 0.84f, groundY
                )
            } else {
                val cx = o.x + o.width * 0.5f
                dist2(playerX, playerY, cx, o.centerY) <
                    (radius * 0.74f + o.width * 0.42f) * (radius * 0.74f + o.width * 0.42f)
            }
            if (hit) {
                crash()
                return
            }
        }

        // collect stardust
        for (s in stars) {
            if (s.taken) continue
            val pick = radius * 0.95f + unit * starRadius
            if (dist2(playerX, playerY, s.x, s.y) < pick * pick) {
                s.taken = true
                starsTaken++
                popups.add(Popup(s.x, s.y - unit * 0.02f, "+10", 0.7f, C_GOLD))
                emitBurst(s.x, s.y, 9, LONG_GOLD, 0.34f)
                onEvent?.invoke(GameEvent.STAR)
            }
        }

        obstacles.removeAll { it.x + it.width < -unit * 0.25f }
        stars.removeAll { it.x < -unit * 0.2f || it.taken }

        score = floor(travel / unit * 10f).toInt() + starsTaken * 10

        if (shake > 0f) {
            shake = max(0f, shake - dt * 3.4f)
        }
    }

    private fun crash() {
        state = RunState.OVER
        overTime = 0f
        shake = 1f
        flash = 1f
        emitBurst(playerX, playerY, 40, LONG_HIT, 0.9f)
        emitBurst(playerX, playerY, 18, LONG_GOLD, 0.6f)
        onEvent?.invoke(GameEvent.HIT)
    }

    private fun spawnPattern() {
        val roll = rng.nextFloat()
        val startX = width + unit * 0.12f
        if (roll < 0.26f) {
            // floating voidling, slightly higher risk / reward
            val r = unit * (0.03f + rng.nextFloat() * 0.006f)
            val y = groundY - unit * (0.075f + rng.nextFloat() * 0.065f)
            obstacles.add(
                Obstacle(
                    x = startX, kind = Obstacle.Kind.VOIDLING, width = r * 2f,
                    height = r * 2f, spawnY = y, phase = rng.nextFloat() * 6.283f
                )
            )
            starArc(startX + r * 2f + unit * 0.28f, groundY - unit * 0.17f)
        } else {
            val w = unit * (0.05f + rng.nextFloat() * 0.03f)
            val h = unit * (0.07f + rng.nextFloat() * 0.075f)
            obstacles.add(
                Obstacle(
                    x = startX, kind = Obstacle.Kind.SPIRE, width = w,
                    height = h, spawnY = groundY, phase = 0f
                )
            )
            if (rng.nextFloat() < 0.72f) {
                starArc(startX + w + unit * (0.24f + rng.nextFloat() * 0.16f), groundY - unit * (0.1f + rng.nextFloat() * 0.05f))
            }
        }

        // occasional twin spire
        if (rng.nextFloat() < 0.22f) {
            val w = unit * (0.045f + rng.nextFloat() * 0.02f)
            val h = unit * (0.06f + rng.nextFloat() * 0.05f)
            obstacles.add(
                Obstacle(
                    x = startX + unit * (0.22f + rng.nextFloat() * 0.12f),
                    kind = Obstacle.Kind.SPIRE, width = w, height = h,
                    spawnY = groundY, phase = 0f
                )
            )
        }
    }

    private fun starArc(x0: Float, y0: Float) {
        val count = 4 + rng.nextInt(2)
        val step = unit * 0.062f
        val lift = unit * 0.075f
        for (i in 0 until count) {
            val t = i / (count - 1f)
            val y = y0 - sin(t * Math.PI).toFloat() * lift
            stars.add(StarPickup(x0 + step * i, y, rng.nextFloat() * 6.283f))
        }
    }

    private fun updateAmbient(dt: Float) {
        meteorTimer -= dt
        if (meteorTimer <= 0f) {
            meteorTimer = 3.5f + rng.nextFloat() * 5.5f
            val dir = if (rng.nextBoolean()) 1f else -1f
            val sx = if (dir > 0) -width * 0.1f else width * 1.1f
            meteors.add(
                Meteor(
                    x = sx,
                    y = height * (0.05f + rng.nextFloat() * 0.2f),
                    vx = dir * unit * (0.9f + rng.nextFloat() * 0.5f),
                    vy = unit * (0.35f + rng.nextFloat() * 0.3f),
                    life = 1.1f,
                    maxLife = 1.1f
                )
            )
        }
        val it = meteors.iterator()
        while (it.hasNext()) {
            val m = it.next()
            m.x += m.vx * dt
            m.y += m.vy * dt
            m.life -= dt
            if (m.life <= 0f || m.x < -width * 0.2f || m.x > width * 1.2f || m.y > height) it.remove()
        }
    }

    private fun updateParticles(dt: Float) {
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life -= dt
            if (p.life <= 0f) {
                it.remove()
                continue
            }
            val d = exp(-p.drag * dt)
            p.vx *= d
            p.vy = p.vy * d + p.gravity * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
        }
    }

    private fun updatePopups(dt: Float) {
        val it = popups.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life -= dt
            p.y -= unit * 0.07f * dt
            if (p.life <= 0f) it.remove()
        }
    }

    private fun trimParticles() {
        while (particles.size > particleBudget) {
            particles.removeAt(0)
        }
    }

    private fun emitBurst(x: Float, y: Float, count: Int, colors: LongArray, power: Float) {
        repeat(count) {
            val a = rng.nextFloat() * 6.283f
            val sp = unit * power * (0.25f + rng.nextFloat() * 0.9f)
            particles.add(
                Particle(
                    x = x,
                    y = y,
                    vx = cos(a) * sp,
                    vy = sin(a) * sp - unit * 0.08f,
                    life = 0.35f + rng.nextFloat() * 0.5f,
                    maxLife = 0.85f,
                    size = radius * (0.12f + rng.nextFloat() * 0.26f),
                    color = colors[rng.nextInt(colors.size)],
                    gravity = unit * 0.55f,
                    drag = 1.1f
                )
            )
        }
    }

    private fun circleHitsRect(
        cx: Float, cy: Float, r: Float,
        left: Float, top: Float, right: Float, bottom: Float
    ): Boolean {
        val nx = cx.coerceIn(left, right)
        val ny = cy.coerceIn(top, bottom)
        return dist2(cx, cy, nx, ny) < r * r
    }

    private fun dist2(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2
        val dy = y1 - y2
        return dx * dx + dy * dy
    }

}

private const val C_LIGHT = 0xFFFFF1D6L
private const val C_CYAN = 0xFF6FE6FFL
private const val C_GOLD = 0xFFFFC96BL
private const val C_VIOLET = 0xFF9C7BFFL

private val LONG_LIGHT = longArrayOf(C_LIGHT, 0xFFFFFFFFL)
private val LONG_CYAN = longArrayOf(C_CYAN, 0xFFB8F6FFL)
private val LONG_GOLD = longArrayOf(C_GOLD, 0xFFFFE9B8L)
private val LONG_HIT = longArrayOf(0xFFFF5F7EL, 0xFFB36BFFL, 0xFFFFFFFFL)
