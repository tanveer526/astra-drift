package com.tanveer.astradrift.runner

import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class RunState { READY, RUNNING, PAUSED, OVER }

enum class RunEvent { START, JUMP, DOUBLE_JUMP, SLIDE, SHARD, HIT, LAND }

enum class Command { START, LEFT, RIGHT, JUMP, SLIDE, PAUSE, RESUME, HOME }

class RunnerObstacle(var z: Float, val lane: Int, val kind: Kind) {
    enum class Kind { PYLON, LOW_GATE, HIGH_ARCH }
    var passed: Boolean = false
}

class RunnerShard(var z: Float, val lane: Int, val y: Float, val phase: Float) {
    var taken: Boolean = false
}

class RunnerParticle(
    var x: Float, var y: Float, var z: Float,
    var vx: Float, var vy: Float, var vz: Float,
    var life: Float, val maxLife: Float, val size: Float, val color: Long
)

/**
 * Simulation for the 3D lane runner. Pure Kotlin (no Android / GL types) so it
 * can be unit tested. The renderer owns the GL thread and calls [tick]; the UI
 * thread only enqueues [Command]s and reads the volatile HUD fields.
 */
class RunnerEngine {

    companion object {
        const val LANE_WIDTH = 2.2f
        const val SPAWN_Z = -74f
        const val DESPAWN_Z = 12f
        const val BASE_SPEED = 17f
        const val MAX_EXTRA_SPEED = 20f
        const val PLAYER_HALF_WIDTH = 0.30f
        const val PLAYER_HEIGHT = 1.78f
        const val SLIDE_HEIGHT = 0.82f

        fun laneX(lane: Int): Float = (lane - 1) * LANE_WIDTH
    }

    @Volatile
    var state: RunState = RunState.READY
        private set

    @Volatile
    var score: Int = 0
        private set

    @Volatile
    var shardCount: Int = 0
        private set

    @Volatile
    var best: Int = 0

    @Volatile
    var newBest: Boolean = false
        private set

    @Volatile
    var speed: Float = BASE_SPEED
        private set

    var time: Float = 0f
        private set
    var distance: Float = 0f
        private set

    var lane: Int = 1
        private set
    var playerX: Float = 0f
        private set
    var playerY: Float = 0f
        private set
    var playerVY: Float = 0f
        private set
    var jumpCount: Int = 0
        private set
    var slideTimer: Float = 0f
        private set
    var runPhase: Float = 0f
        private set
    var laneLean: Float = 0f
        private set
    var shake: Float = 0f
        private set
    var overTime: Float = 0f
        private set
    var flash: Float = 0f
        private set

    val obstacles = ArrayList<RunnerObstacle>()
    val shardList = ArrayList<RunnerShard>()
    val particles = ArrayList<RunnerParticle>()

    var onEvent: ((RunEvent) -> Unit)? = null

    private val commands = ConcurrentLinkedQueue<Command>()
    private var rng = Random.Default
    private var nextSpawn = 0f
    private var thrusterTimer = 0f

    val isSliding: Boolean get() = slideTimer > 0f
    val playerHeight: Float get() = if (isSliding) SLIDE_HEIGHT else PLAYER_HEIGHT

    fun request(command: Command) {
        commands.add(command)
    }

    fun tick(dt: Float) {
        drainCommands()
        update(dt)
    }

    private fun drainCommands() {
        while (true) {
            when (commands.poll() ?: return) {
                Command.START -> if (state == RunState.READY || state == RunState.OVER) startRun()
                Command.LEFT -> moveLane(-1)
                Command.RIGHT -> moveLane(1)
                Command.JUMP -> jump()
                Command.SLIDE -> slide()
                Command.PAUSE -> pause()
                Command.RESUME -> resume()
                Command.HOME -> goHome()
            }
        }
    }

    fun startRun() {
        obstacles.clear()
        shardList.clear()
        particles.clear()
        distance = 0f
        speed = BASE_SPEED
        score = 0
        shardCount = 0
        lane = 1
        playerX = 0f
        playerY = 0f
        playerVY = 0f
        jumpCount = 0
        slideTimer = 0f
        laneLean = 0f
        shake = 0f
        flash = 0f
        overTime = 0f
        nextSpawn = 34f
        thrusterTimer = 0f
        newBest = false
        state = RunState.RUNNING
        onEvent?.invoke(RunEvent.START)
    }

    fun goHome() {
        state = RunState.READY
        obstacles.clear()
        shardList.clear()
        particles.clear()
        distance = 0f
        score = 0
        shardCount = 0
        lane = 1
        playerX = 0f
        playerY = 0f
        playerVY = 0f
        jumpCount = 0
        slideTimer = 0f
        laneLean = 0f
        shake = 0f
        flash = 0f
        newBest = false
    }

    fun pause() {
        if (state == RunState.RUNNING) state = RunState.PAUSED
    }

    fun resume() {
        if (state == RunState.PAUSED) state = RunState.RUNNING
    }

    fun moveLane(dir: Int) {
        if (state != RunState.RUNNING) return
        lane = (lane + dir).coerceIn(0, 2)
    }

    fun jump() {
        if (state != RunState.RUNNING) return
        slideTimer = 0f
        if (jumpCount >= 2) return
        playerVY = if (jumpCount == 0) 8.9f else 7.9f
        jumpCount++
        burst(playerX, playerY + 0.1f, 0.2f, 6, 0xFFB18CFFL, 0.55f)
        onEvent?.invoke(if (jumpCount == 1) RunEvent.JUMP else RunEvent.DOUBLE_JUMP)
    }

    fun slide() {
        if (state != RunState.RUNNING) return
        if (playerY > 0.06f) {
            // dive out of the air
            playerVY = min(playerVY, -17f)
            slideTimer = 0.45f
            return
        }
        slideTimer = 0.62f
        burst(playerX, 0.08f, 0.2f, 5, 0xFF6FE6FFL, 0.4f)
        onEvent?.invoke(RunEvent.SLIDE)
    }

    private fun update(dt: Float) {
        if (dt <= 0f) return
        time += dt
        shake = max(0f, shake - dt * 3.2f)
        flash = max(0f, flash - dt * 2.4f)
        updateParticles(dt)

        when (state) {
            RunState.READY -> {
                runPhase += dt * 7f
                playerY = 0f
                playerVY = 0f
            }

            RunState.PAUSED -> Unit

            RunState.OVER -> {
                overTime += dt
                if (particles.isEmpty() && overTime > 0.8f) {
                    // keep the scene calm after the burst
                }
            }

            RunState.RUNNING -> updateRunning(dt)
        }
        score = distance.toInt() + shardCount * 25
    }

    private fun updateRunning(dt: Float) {
        speed = BASE_SPEED + min(MAX_EXTRA_SPEED, distance * 0.022f)
        val dz = speed * dt
        distance += dz

        for (o in obstacles) o.z += dz
        for (s in shardList) s.z += dz

        runPhase += dt * (5.4f + speed * 0.27f)

        // lateral movement
        val targetX = laneX(lane)
        val k = min(1f, dt * 14f)
        playerX += (targetX - playerX) * k
        laneLean = ((targetX - playerX) / LANE_WIDTH).coerceIn(-1f, 1f)

        // vertical movement
        if (playerY > 0f || playerVY > 0f) {
            playerVY -= 27.5f * dt
            playerY += playerVY * dt
            if (playerY <= 0f) {
                playerY = 0f
                playerVY = 0f
                jumpCount = 0
                onEvent?.invoke(RunEvent.LAND)
            }
        }

        if (slideTimer > 0f) slideTimer = max(0f, slideTimer - dt)

        emitThruster(dt)

        if (distance >= nextSpawn) {
            spawnPattern()
            nextSpawn = distance + 25f + rng.nextFloat() * 9f
        }

        obstacles.removeAll { it.z > DESPAWN_Z + 2f }
        shardList.removeAll { it.z > DESPAWN_Z + 2f || it.taken }

        checkCollisions()
    }

    private fun emitThruster(dt: Float) {
        thrusterTimer += dt
        val interval = 0.035f
        while (thrusterTimer > interval) {
            thrusterTimer -= interval
            for (side in floatArrayOf(-0.20f, 0.20f)) {
                particles.add(
                    RunnerParticle(
                        x = playerX + side,
                        y = playerY + 1.12f,
                        z = 0.30f,
                        vx = (rng.nextFloat() - 0.5f) * 0.6f,
                        vy = (rng.nextFloat() - 0.5f) * 0.4f,
                        vz = 2.4f + rng.nextFloat() * 1.6f,
                        life = 0.34f,
                        maxLife = 0.34f,
                        size = 0.45f + rng.nextFloat() * 0.25f,
                        color = if (rng.nextBoolean()) 0xFF6FE6FFL else 0xFFB18CFFL
                    )
                )
            }
        }
    }

    private fun checkCollisions() {
        val slide = isSliding
        for (o in obstacles) {
            if (abs(o.z) > 1.0f) continue
            val laneDist = abs(playerX - laneX(o.lane))
            val hit = when (o.kind) {
                RunnerObstacle.Kind.PYLON ->
                    laneDist < 0.78f && playerY < 1.85f

                RunnerObstacle.Kind.LOW_GATE ->
                    laneDist < 1.32f && playerY < 0.92f

                RunnerObstacle.Kind.HIGH_ARCH ->
                    laneDist < 1.32f && (playerY + if (slide) SLIDE_HEIGHT else PLAYER_HEIGHT) > 1.40f
            }
            if (hit) {
                crash()
                return
            }
        }

        for (s in shardList) {
            if (s.taken) continue
            if (abs(s.z) > 0.85f) continue
            if (abs(playerX - laneX(s.lane)) > 0.95f) continue
            val centerY = playerY + if (slide) 0.42f else 0.92f
            if (abs(centerY - s.y) > 1.05f) continue

            s.taken = true
            shardCount++
            burst(s.xPos(), s.y, 0f, 10, 0xFFFFC96BL, 1.2f)
            onEvent?.invoke(RunEvent.SHARD)
        }
    }

    private fun RunnerShard.xPos(): Float = laneX(lane)

    private fun crash() {
        state = RunState.OVER
        overTime = 0f
        shake = 1.4f
        flash = 1f
        score = distance.toInt() + shardCount * 25
        if (score > best) {
            best = score
            newBest = true
        } else {
            newBest = false
        }
        burst(playerX, playerY + 0.9f, 0f, 34, 0xFFFF5F7EL, 3.4f)
        burst(playerX, playerY + 0.9f, 0f, 16, 0xFFFFC96BL, 2.6f)
        onEvent?.invoke(RunEvent.HIT)
    }

    private fun spawnPattern() {
        val count = obstacles.count { abs(it.z - SPAWN_Z) < 0.1f }
        if (count > 0) return
        when (rng.nextInt(5)) {
            0 -> {
                val blocked = rng.nextInt(3)
                obstacles.add(RunnerObstacle(SPAWN_Z, blocked, RunnerObstacle.Kind.PYLON))
                val open = (0..2).filter { it != blocked }.random(rng)
                shardRow(open, SPAWN_Z - 7f, 1.0f)
            }

            1 -> {
                val open = rng.nextInt(3)
                for (l in 0..2) {
                    if (l != open) {
                        obstacles.add(RunnerObstacle(SPAWN_Z, l, RunnerObstacle.Kind.PYLON))
                    }
                }
            }

            2 -> {
                val wide = rng.nextFloat() < 0.45f
                val lanes = if (wide) intArrayOf(0, 1, 2) else intArrayOf(rng.nextInt(3))
                for (l in lanes) {
                    obstacles.add(RunnerObstacle(SPAWN_Z, l, RunnerObstacle.Kind.LOW_GATE))
                }
                val lane = lanes[rng.nextInt(lanes.size)]
                shardArc(lane, SPAWN_Z - 1.5f, 1.05f, 2.10f)
            }

            3 -> {
                val blocked = if (rng.nextBoolean()) intArrayOf(0, 1) else intArrayOf(1, 2)
                for (l in blocked) {
                    obstacles.add(RunnerObstacle(SPAWN_Z, l, RunnerObstacle.Kind.HIGH_ARCH))
                }
                val open = if (blocked[0] == 0) 2 else 0
                shardRow(open, SPAWN_Z - 1f, 1.0f)
            }

            else -> {
                // slalom: two staggered pylons
                val first = rng.nextInt(3)
                obstacles.add(RunnerObstacle(SPAWN_Z, first, RunnerObstacle.Kind.PYLON))
                val second = (0..2).filter { it != first }.random(rng)
                obstacles.add(RunnerObstacle(SPAWN_Z - 6f, second, RunnerObstacle.Kind.PYLON))
                val open = (0..2).first { it != first && it != second }
                shardRow(open, SPAWN_Z - 3f, 1.0f)
            }
        }
    }

    private fun shardRow(lane: Int, z: Float, y: Float) {
        for (i in 0 until 3) {
            shardList.add(RunnerShard(z - i * 1.7f, lane, y, rng.nextFloat() * 6.283f))
        }
    }

    private fun shardArc(lane: Int, z: Float, baseY: Float, peakY: Float) {
        val ys = floatArrayOf(baseY, peakY, baseY)
        for (i in 0 until 3) {
            shardList.add(RunnerShard(z - i * 1.8f, lane, ys[i], rng.nextFloat() * 6.283f))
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
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z += p.vz * dt
            p.vy -= 2.2f * dt
            p.vx *= 0.98f
            p.vz *= 0.98f
        }
        while (particles.size > 220) particles.removeAt(0)
    }

    private fun burst(x: Float, y: Float, z: Float, count: Int, color: Long, power: Float) {
        repeat(count) {
            val a = rng.nextFloat() * 6.283f
            val up = rng.nextFloat()
            val sp = power * (0.3f + rng.nextFloat() * 0.9f)
            particles.add(
                RunnerParticle(
                    x = x,
                    y = y,
                    z = z,
                    vx = kotlin.math.cos(a) * sp,
                    vy = up * sp * 0.9f,
                    vz = kotlin.math.sin(a) * sp * 0.5f,
                    life = 0.4f + rng.nextFloat() * 0.5f,
                    maxLife = 0.9f,
                    size = 0.25f + rng.nextFloat() * 0.45f,
                    color = color
                )
            )
        }
    }
}
