package com.tanveer.astradrift.runner

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time OpenGL ES 2.0 renderer for Astra Drift.
 *
 * Everything in the scene is generated at runtime: the nebula sky, the neon
 * track, the runner, the pylon/gate/arch obstacles and the collectible shards.
 * No textures, no network, no external assets — which keeps the APK tiny and
 * the game fully offline.
 */
class RunnerRenderer(private val engine: RunnerEngine) : GLSurfaceView.Renderer {

    // ---------------------------------------------------------------------
    // Programs
    // ---------------------------------------------------------------------
    private var basicProgram = 0
    private var skyProgram = 0
    private var trackProgram = 0
    private var glowProgram = 0

    // basic
    private var bVP = 0
    private var bModel = 0
    private var bCam = 0
    private var bFog = 0
    private var bLight = 0

    // sky
    private var sTime = 0
    private var sAspect = 0
    private var sShift = 0

    // track
    private var tVP = 0
    private var tScroll = 0
    private var tTime = 0
    private var tCam = 0
    private var tFog = 0

    // glow
    private var gVP = 0
    private var gScale = 0

    // ---------------------------------------------------------------------
    // Geometry
    // ---------------------------------------------------------------------
    private lateinit var skyMesh: SimpleMesh
    private lateinit var trackMesh: SimpleMesh
    private lateinit var floorRailLeft: Mesh
    private lateinit var floorRailRight: Mesh
    private lateinit var pylonMesh: Mesh
    private lateinit var lowGateMesh: Mesh
    private lateinit var highArchMesh: Mesh
    private lateinit var shardMesh: Mesh
    private lateinit var monolithMesh: Mesh

    private lateinit var playerTorso: Mesh
    private lateinit var playerHead: Mesh
    private lateinit var playerShoulder: Mesh
    private lateinit var playerArm: Mesh
    private lateinit var playerLeg: Mesh
    private lateinit var playerJet: Mesh

    // ---------------------------------------------------------------------
    // Matrices / buffers
    // ---------------------------------------------------------------------
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val vp = FloatArray(16)
    private val model = FloatArray(16)
    private val root = FloatArray(16)
    private val part = FloatArray(16)

    private var aspect = 1f
    private var viewportHeight = 1
    private var pixelScale = 1f

    private var lastNanos = 0L

    private val particleFloat = FloatArray(MAX_POINTS * 7)
    private var particleBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(MAX_POINTS * 7 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    // Scratch colour constants (unpacked)
    private val fogColor = floatArrayOf(0.030f, 0.020f, 0.070f)

    // ---------------------------------------------------------------------
    // GLSurfaceView.Renderer
    // ---------------------------------------------------------------------
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.012f, 0.008f, 0.030f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        GLES20.glLineWidth(1f)

        basicProgram = buildProgram(BASIC_VS, BASIC_FS, mapOf(0 to "aPos", 1 to "aNormal", 2 to "aColor", 3 to "aEmit"))
        bVP = GLES20.glGetUniformLocation(basicProgram, "uVP")
        bModel = GLES20.glGetUniformLocation(basicProgram, "uModel")
        bCam = GLES20.glGetUniformLocation(basicProgram, "uCam")
        bFog = GLES20.glGetUniformLocation(basicProgram, "uFog")
        bLight = GLES20.glGetUniformLocation(basicProgram, "uLight")

        skyProgram = buildProgram(SKY_VS, SKY_FS, mapOf(0 to "aPos"))
        sTime = GLES20.glGetUniformLocation(skyProgram, "uTime")
        sAspect = GLES20.glGetUniformLocation(skyProgram, "uAspect")
        sShift = GLES20.glGetUniformLocation(skyProgram, "uShift")

        trackProgram = buildProgram(TRACK_VS, TRACK_FS, mapOf(0 to "aPos"))
        tVP = GLES20.glGetUniformLocation(trackProgram, "uVP")
        tScroll = GLES20.glGetUniformLocation(trackProgram, "uScroll")
        tTime = GLES20.glGetUniformLocation(trackProgram, "uTime")
        tCam = GLES20.glGetUniformLocation(trackProgram, "uCam")
        tFog = GLES20.glGetUniformLocation(trackProgram, "uFog")

        glowProgram = buildProgram(GLOW_VS, GLOW_FS, mapOf(0 to "aPos", 1 to "aColor", 2 to "aSize"))
        gVP = GLES20.glGetUniformLocation(glowProgram, "uVP")
        gScale = GLES20.glGetUniformLocation(glowProgram, "uScale")

        buildGeometry()
        lastNanos = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        viewportHeight = max(1, height)
        aspect = width.toFloat() / max(1, height).toFloat()
        Matrix.perspectiveM(projection, 0, 78f, aspect, 0.1f, 220f)
        pixelScale = viewportHeight * projection[5] * 0.5f
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (lastNanos == 0L) 0f else ((now - lastNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
        lastNanos = now
        engine.tick(dt)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        drawSky()
        updateCamera()
        drawTrack()
        drawRails()
        drawMonoliths()
        drawObstacles()
        drawShards()
        drawPlayer()
        drawGlowPoints()
    }

    // ---------------------------------------------------------------------
    // Camera
    // ---------------------------------------------------------------------
    private fun updateCamera() {
        val shake = engine.shake
        val sx = sin(engine.time * 71f) * shake * 0.16f
        val sy = cos(engine.time * 57f) * shake * 0.11f

        var eyeX = engine.playerX * 0.30f + sx
        val eyeY = 4.15f + engine.playerY * 0.20f + sy
        val eyeZ = 8.7f
        var lookX = engine.playerX * 0.22f
        val lookY = 1.20f + engine.playerY * 0.12f
        val lookZ = -9.5f

        if (engine.state == RunState.READY) {
            val sway = sin(engine.time * 0.42f)
            eyeX += sway * 1.15f
            lookX += sway * 0.35f
        }

        Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, projection, 0, view, 0)
    }

    // ---------------------------------------------------------------------
    // Sky
    // ---------------------------------------------------------------------
    private fun drawSky() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)

        GLES20.glUseProgram(skyProgram)
        GLES20.glUniform1f(sTime, engine.time)
        GLES20.glUniform1f(sAspect, aspect)
        GLES20.glUniform2f(sShift, engine.playerX * 0.012f, engine.distance * 0.00035f)

        GLES20.glDisableVertexAttribArray(1)
        GLES20.glDisableVertexAttribArray(2)
        GLES20.glDisableVertexAttribArray(3)
        GLES20.glEnableVertexAttribArray(0)
        skyMesh.bind(0, 2)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, skyMesh.vertexCount)

        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    // ---------------------------------------------------------------------
    // Track / floor
    // ---------------------------------------------------------------------
    private fun drawTrack() {
        GLES20.glUseProgram(trackProgram)
        GLES20.glUniformMatrix4fv(tVP, 1, false, vp, 0)
        GLES20.glUniform1f(tScroll, engine.distance)
        GLES20.glUniform1f(tTime, engine.time)
        GLES20.glUniform3f(tCam, engine.playerX * 0.30f, 4.15f, 8.7f)
        GLES20.glUniform3fv(tFog, 1, fogColor, 0)

        GLES20.glDisableVertexAttribArray(1)
        GLES20.glDisableVertexAttribArray(2)
        GLES20.glDisableVertexAttribArray(3)
        GLES20.glEnableVertexAttribArray(0)
        trackMesh.bind(0, 3)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, trackMesh.vertexCount)
    }

    private fun drawRails() {
        GLES20.glUseProgram(basicProgram)
        GLES20.glUniformMatrix4fv(bVP, 1, false, vp, 0)
        GLES20.glUniform3f(bCam, engine.playerX * 0.30f, 4.15f, 8.7f)
        GLES20.glUniform3fv(bFog, 1, fogColor, 0)
        GLES20.glUniform3f(bLight, -0.35f, 0.82f, -0.45f)
        enableBasicAttribs()

        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, -3.58f, 0.12f, -62f)
        drawBasic(floorRailLeft, model)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, 3.58f, 0.12f, -62f)
        drawBasic(floorRailRight, model)
    }

    // ---------------------------------------------------------------------
    // Decorative monoliths (parallax depth)
    // ---------------------------------------------------------------------
    private fun drawMonoliths() {
        GLES20.glUseProgram(basicProgram)
        GLES20.glUniformMatrix4fv(bVP, 1, false, vp, 0)
        GLES20.glUniform3f(bCam, engine.playerX * 0.30f, 4.15f, 8.7f)
        GLES20.glUniform3fv(bFog, 1, fogColor, 0)
        GLES20.glUniform3f(bLight, -0.35f, 0.82f, -0.45f)
        enableBasicAttribs()

        val span = 160f
        val traveled = engine.distance % span
        for (i in 0 until 10) {
            var z = -i * 16f + traveled
            if (z > 22f) z -= span
            if (z < -152f) continue
            val side = if (i % 2 == 0) -1f else 1f
            val dist = 7.4f + (i % 3) * 1.7f
            val h = 9f + (i % 4) * 2.4f

            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, side * dist, -0.4f, z)
            Matrix.rotateM(model, 0, (i * 23f) % 360f, 0f, 1f, 0f)
            Matrix.scaleM(model, 0, 1f, h / 9f, 1f)
            drawBasic(monolithMesh, model)
        }
    }

    // ---------------------------------------------------------------------
    // Obstacles
    // ---------------------------------------------------------------------
    private fun drawObstacles() {
        val list = engine.obstacles
        if (list.isEmpty()) return

        GLES20.glUseProgram(basicProgram)
        GLES20.glUniformMatrix4fv(bVP, 1, false, vp, 0)
        GLES20.glUniform3f(bCam, engine.playerX * 0.30f, 4.15f, 8.7f)
        GLES20.glUniform3fv(bFog, 1, fogColor, 0)
        GLES20.glUniform3f(bLight, -0.35f, 0.82f, -0.45f)
        enableBasicAttribs()

        for (o in list) {
            if (o.z < -150f || o.z > 18f) continue
            val mesh = when (o.kind) {
                RunnerObstacle.Kind.PYLON -> pylonMesh
                RunnerObstacle.Kind.LOW_GATE -> lowGateMesh
                RunnerObstacle.Kind.HIGH_ARCH -> highArchMesh
            }
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, RunnerEngine.laneX(o.lane), 0f, o.z)
            drawBasic(mesh, model)
        }
    }

    private fun drawShards() {
        val list = engine.shardList
        if (list.isEmpty()) return

        GLES20.glUseProgram(basicProgram)
        GLES20.glUniformMatrix4fv(bVP, 1, false, vp, 0)
        GLES20.glUniform3f(bCam, engine.playerX * 0.30f, 4.15f, 8.7f)
        GLES20.glUniform3fv(bFog, 1, fogColor, 0)
        GLES20.glUniform3f(bLight, -0.35f, 0.82f, -0.45f)
        enableBasicAttribs()

        for (s in list) {
            if (s.taken || s.z < -150f || s.z > 18f) continue
            val spin = engine.time * 2.4f + s.phase
            val bob = sin(engine.time * 2.1f + s.phase) * 0.08f
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, RunnerEngine.laneX(s.lane), s.y + bob, s.z)
            Matrix.rotateM(model, 0, spin * 57.29578f, 0f, 1f, 0f)
            Matrix.rotateM(model, 0, 24f, 1f, 0f, 0f)
            drawBasic(shardMesh, model)
        }
    }

    // ---------------------------------------------------------------------
    // Player
    // ---------------------------------------------------------------------
    private fun drawPlayer() {
        val running = engine.state == RunState.RUNNING || engine.state == RunState.READY
        val sliding = engine.isSliding
        val airborne = engine.playerY > 0.08f
        val bob = if (running && !sliding && !airborne) abs(sin(engine.runPhase)) * 0.045f else 0f
        val swing = if (running && !sliding) sin(engine.runPhase) * (if (airborne) 0.22f else 0.78f) else 0f

        Matrix.setIdentityM(root, 0)
        Matrix.translateM(root, 0, engine.playerX, engine.playerY + bob - 0.08f, 0f)

        if (sliding) {
            Matrix.translateM(root, 0, 0f, 0.30f, 0f)
            Matrix.rotateM(root, 0, -76f, 1f, 0f, 0f)
        } else {
            Matrix.rotateM(root, 0, engine.laneLean * -13f, 0f, 1f, 0f)
            val tilt = if (airborne) -11f else -5f
            Matrix.rotateM(root, 0, tilt, 1f, 0f, 0f)
        }

        GLES20.glUseProgram(basicProgram)
        GLES20.glUniformMatrix4fv(bVP, 1, false, vp, 0)
        GLES20.glUniform3f(bCam, engine.playerX * 0.30f, 4.15f, 8.7f)
        GLES20.glUniform3fv(bFog, 1, fogColor, 0)
        GLES20.glUniform3f(bLight, -0.35f, 0.82f, -0.45f)
        enableBasicAttribs()

        // torso
        drawPart(playerTorso, 0f, 1.28f, 0f, 0f, 0f, 0f)
        // chest core glow already in mesh
        // head
        drawPart(playerHead, 0f, 1.84f, 0f, 0f, sin(engine.time * 1.7f) * 2f, 0f)
        // shoulders
        drawPart(playerShoulder, -0.42f, 1.47f, 0f, 0f, 0f, swing * 6f)
        drawPart(playerShoulder, 0.42f, 1.47f, 0f, 0f, 0f, -swing * 6f)
        // arms
        drawPart(playerArm, -0.44f, 1.45f, 0f, -swing * 46f, 0f, 0f)
        drawPart(playerArm, 0.44f, 1.45f, 0f, swing * 46f, 0f, 0f)
        // legs
        drawPart(playerLeg, -0.17f, 0.98f, 0f, swing * 44f, 0f, 0f)
        drawPart(playerLeg, 0.17f, 0.98f, 0f, -swing * 44f, 0f, 0f)
        // jetpack
        drawPart(playerJet, 0f, 1.24f, 0.24f, 0f, 0f, 0f)
    }

    private fun drawPart(mesh: Mesh, tx: Float, ty: Float, tz: Float, rx: Float, ry: Float, rz: Float) {
        Matrix.setIdentityM(part, 0)
        Matrix.translateM(part, 0, tx, ty, tz)
        if (ry != 0f) Matrix.rotateM(part, 0, ry, 0f, 1f, 0f)
        if (rz != 0f) Matrix.rotateM(part, 0, rz, 0f, 0f, 1f)
        if (rx != 0f) Matrix.rotateM(part, 0, rx, 1f, 0f, 0f)
        Matrix.multiplyMM(model, 0, root, 0, part, 0)
        drawBasic(mesh, model)
    }

    // ---------------------------------------------------------------------
    // Glow points: particles + shard halos
    // ---------------------------------------------------------------------
    private fun drawGlowPoints() {
        var count = 0
        val data = particleFloat

        fun push(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, size: Float) {
            if (count >= MAX_POINTS) return
            val i = count * 7
            data[i] = x; data[i + 1] = y; data[i + 2] = z
            data[i + 3] = r; data[i + 4] = g; data[i + 5] = b
            data[i + 6] = size
            count++
        }

        for (p in engine.particles) {
            val t = (p.life / p.maxLife).coerceIn(0f, 1f)
            val r = ((p.color shr 16) and 0xFF) / 255f
            val g = ((p.color shr 8) and 0xFF) / 255f
            val b = (p.color and 0xFF) / 255f
            push(p.x, p.y, p.z, r * t, g * t, b * t, p.size * (0.55f + t * 0.8f))
        }

        for (s in engine.shardList) {
            if (s.taken || s.z < -150f || s.z > 18f) continue
            val pulse = 0.75f + 0.25f * sin(engine.time * 3.4f + s.phase)
            push(RunnerEngine.laneX(s.lane), s.y, s.z, 1.0f * pulse, 0.78f * pulse, 0.38f * pulse, 1.15f)
        }

        for (o in engine.obstacles) {
            if (o.z < -150f || o.z > 18f) continue
            val x = RunnerEngine.laneX(o.lane)
            when (o.kind) {
                RunnerObstacle.Kind.PYLON ->
                    push(x, 2.62f, o.z + 0.30f, 1.0f, 0.24f, 0.48f, 1.15f)

                RunnerObstacle.Kind.LOW_GATE ->
                    push(x, 0.55f, o.z + 0.30f, 1.0f, 0.46f, 0.24f, 0.95f)

                RunnerObstacle.Kind.HIGH_ARCH ->
                    push(x, 1.98f, o.z + 0.30f, 0.48f, 0.36f, 1.0f, 1.15f)
            }
        }

        if (engine.state == RunState.RUNNING || engine.state == RunState.READY) {
            push(engine.playerX, engine.playerY + 1.08f, 0.36f, 0.42f, 0.62f, 1.0f, 0.55f)
            push(engine.playerX, engine.playerY + 1.26f, 0.02f, 0.30f, 0.70f, 1.0f, 0.42f)
        }

        if (count == 0) return

        particleBuffer.clear()
        particleBuffer.put(data, 0, count * 7)
        particleBuffer.position(0)

        GLES20.glUseProgram(glowProgram)
        GLES20.glUniformMatrix4fv(gVP, 1, false, vp, 0)
        GLES20.glUniform1f(gScale, pixelScale)

        GLES20.glEnableVertexAttribArray(0)
        GLES20.glEnableVertexAttribArray(1)
        GLES20.glEnableVertexAttribArray(2)
        GLES20.glDisableVertexAttribArray(3)

        particleBuffer.position(0)
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 7 * 4, particleBuffer)
        particleBuffer.position(3)
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, 7 * 4, particleBuffer)
        particleBuffer.position(6)
        GLES20.glVertexAttribPointer(2, 1, GLES20.GL_FLOAT, false, 7 * 4, particleBuffer)

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        GLES20.glDepthMask(false)
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, count)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    // ---------------------------------------------------------------------
    // Draw helpers
    // ---------------------------------------------------------------------
    private fun enableBasicAttribs() {
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glEnableVertexAttribArray(1)
        GLES20.glEnableVertexAttribArray(2)
        GLES20.glEnableVertexAttribArray(3)
    }

    private fun drawBasic(mesh: Mesh, matrix: FloatArray) {
        GLES20.glUniformMatrix4fv(bVP, 1, false, vp, 0)
        GLES20.glUniformMatrix4fv(bModel, 1, false, matrix, 0)

        val buf = mesh.buffer
        buf.position(0)
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, STRIDE, buf)
        buf.position(3)
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, STRIDE, buf)
        buf.position(6)
        GLES20.glVertexAttribPointer(2, 3, GLES20.GL_FLOAT, false, STRIDE, buf)
        buf.position(9)
        GLES20.glVertexAttribPointer(3, 1, GLES20.GL_FLOAT, false, STRIDE, buf)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount)
    }

    // ---------------------------------------------------------------------
    // Geometry construction
    // ---------------------------------------------------------------------
    private fun buildGeometry() {
        // Fullscreen triangle for the sky.
        skyMesh = SimpleMesh(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f), 2)

        // Track + surrounding void floor: one large quad.
        trackMesh = SimpleMesh(
            floatArrayOf(
                -90f, 0f, 18f, 90f, 0f, 18f, 90f, 0f, -160f,
                -90f, 0f, 18f, 90f, 0f, -160f, -90f, 0f, -160f
            ), 3
        )

        // Glowing rails.
        floorRailLeft = MeshBuilder().apply {
            box(0f, 0f, 0f, 0.075f, 0.075f, 156f, 0xFF6FE6FF, 1.15f)
            box(0f, 0.02f, 0f, 0.22f, 0.02f, 156f, 0xFF6FE6FF, 0.28f)
        }.build()
        floorRailRight = floorRailLeft

        // Pylon: a dark obelisk with glowing corners and a luminous cap.
        pylonMesh = MeshBuilder().apply {
            box(0f, 1.30f, 0f, 0.78f, 2.60f, 0.78f, 0xFF170F2E, 0.05f)
            box(0f, 2.62f, 0f, 0.66f, 0.16f, 0.66f, 0xFFFF3D7A, 1.05f)
            for (sx in floatArrayOf(-1f, 1f)) {
                for (sz in floatArrayOf(-1f, 1f)) {
                    box(sx * 0.39f, 1.30f, sz * 0.39f, 0.07f, 2.62f, 0.07f, 0xFFFF4F8B, 1.25f)
                }
            }
            box(0f, 0.06f, 0f, 1.02f, 0.12f, 1.02f, 0xFF5A2A78, 0.55f)
        }.build()

        // Low gate: leap over the burning bar.
        lowGateMesh = MeshBuilder().apply {
            box(0f, 0.52f, 0f, 2.05f, 0.20f, 0.24f, 0xFFFF7048, 1.15f)
            box(0f, 0.52f, 0f, 2.15f, 0.06f, 0.10f, 0xFFFFC96B, 1.4f)
            box(-1.00f, 0.30f, 0f, 0.14f, 0.60f, 0.30f, 0xFF43152A, 0.1f)
            box(1.00f, 0.30f, 0f, 0.14f, 0.60f, 0.30f, 0xFF43152A, 0.1f)
        }.build()

        // High arch: duck underneath the beam.
        highArchMesh = MeshBuilder().apply {
            box(-1.08f, 1.02f, 0f, 0.18f, 2.04f, 0.30f, 0xFF241A46, 0.08f)
            box(1.08f, 1.02f, 0f, 0.18f, 2.04f, 0.30f, 0xFF241A46, 0.08f)
            box(0f, 1.98f, 0f, 2.32f, 0.28f, 0.34f, 0xFF7A5CFF, 0.95f)
            box(0f, 1.98f, -0.19f, 2.10f, 0.09f, 0.05f, 0xFF6FE6FF, 1.5f)
            box(0f, 2.14f, 0f, 2.42f, 0.06f, 0.40f, 0xFFFF3D7A, 0.9f)
        }.build()

        // Shard: golden octahedron.
        shardMesh = MeshBuilder().apply {
            octahedron(0f, 0f, 0f, 0.26f, 0xFFFFC96B, 1.55f)
        }.build()

        // Distant monolith.
        monolithMesh = MeshBuilder().apply {
            box(0f, 4.5f, 0f, 1.5f, 9f, 1.5f, 0xFF0D0820, 0.02f)
            box(0f, 4.5f, -0.79f, 0.10f, 8.2f, 0.06f, 0xFF6A4BFF, 0.85f)
            box(0.62f, 4.5f, 0f, 0.06f, 7.4f, 1.2f, 0xFF2A8FB8, 0.45f)
            box(0f, 9.05f, 0f, 1.9f, 0.22f, 1.9f, 0xFF6FE6FF, 0.75f)
        }.build()

        // Runner.
        playerTorso = MeshBuilder().apply {
            box(0f, 0f, 0f, 0.60f, 0.70f, 0.36f, 0xFF2A2158, 0.02f)
            box(0f, -0.02f, -0.19f, 0.34f, 0.34f, 0.05f, 0xFF4A3A8C, 0.05f)
            box(0f, 0.02f, -0.225f, 0.11f, 0.11f, 0.03f, 0xFF6FE6FF, 1.5f)
            box(0f, -0.30f, -0.20f, 0.46f, 0.06f, 0.04f, 0xFFFFC96B, 0.75f)
        }.build()

        playerHead = MeshBuilder().apply {
            box(0f, 0f, 0f, 0.40f, 0.34f, 0.38f, 0xFF342A6A, 0.02f)
            box(0f, 0.02f, -0.195f, 0.30f, 0.10f, 0.04f, 0xFF6FE6FF, 1.6f)
            box(0.15f, 0.20f, 0f, 0.04f, 0.16f, 0.04f, 0xFFFFC96B, 0.9f)
        }.build()

        playerShoulder = MeshBuilder().apply {
            box(0f, 0f, 0f, 0.20f, 0.16f, 0.30f, 0xFF3B2E74, 0.05f)
            box(0f, 0.07f, 0f, 0.16f, 0.03f, 0.26f, 0xFFB18CFF, 1.0f)
        }.build()

        playerArm = MeshBuilder().apply {
            box(0f, -0.20f, 0f, 0.14f, 0.40f, 0.16f, 0xFF2A2158, 0.02f)
            box(0f, -0.44f, 0f, 0.17f, 0.16f, 0.19f, 0xFF6FE6FF, 0.9f)
        }.build()

        playerLeg = MeshBuilder().apply {
            box(0f, -0.40f, 0f, 0.19f, 0.80f, 0.22f, 0xFF241C4C, 0.02f)
            box(0f, -0.80f, -0.05f, 0.23f, 0.14f, 0.34f, 0xFF4A3A8C, 0.08f)
            box(0f, -0.80f, -0.23f, 0.18f, 0.06f, 0.04f, 0xFF6FE6FF, 1.0f)
        }.build()

        playerJet = MeshBuilder().apply {
            box(-0.17f, 0f, 0f, 0.15f, 0.34f, 0.14f, 0xFF3B2E74, 0.05f)
            box(0.17f, 0f, 0f, 0.15f, 0.34f, 0.14f, 0xFF3B2E74, 0.05f)
            box(-0.17f, -0.20f, 0f, 0.11f, 0.10f, 0.10f, 0xFFB18CFF, 1.5f)
            box(0.17f, -0.20f, 0f, 0.11f, 0.10f, 0.10f, 0xFFB18CFF, 1.5f)
        }.build()
    }

    // ---------------------------------------------------------------------
    // Shader / mesh plumbing
    // ---------------------------------------------------------------------
    private fun buildProgram(vs: String, fs: String, bindings: Map<Int, String>): Int {
        val v = compileShader(GLES20.GL_VERTEX_SHADER, vs)
        val f = compileShader(GLES20.GL_FRAGMENT_SHADER, fs)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, v)
        GLES20.glAttachShader(program, f)
        for ((index, name) in bindings) GLES20.glBindAttribLocation(program, index, name)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            throw RuntimeException("Program link failed: $log")
        }
        GLES20.glDeleteShader(v)
        GLES20.glDeleteShader(f)
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("Shader compile failed: $log\n$source")
        }
        return shader
    }

    private class SimpleMesh(vertices: FloatArray, val strideFloats: Int) {
        val buffer: FloatBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(vertices); position(0) }
        val vertexCount: Int = vertices.size / strideFloats

        fun bind(attrib: Int, size: Int) {
            buffer.position(0)
            GLES20.glVertexAttribPointer(attrib, size, GLES20.GL_FLOAT, false, strideFloats * 4, buffer)
        }
    }

    private class Mesh(val buffer: FloatBuffer, val vertexCount: Int)

    private class MeshBuilder {
        private val data = ArrayList<Float>(4096)

        fun box(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, color: Long, emit: Float = 0f) {
            val r = ((color shr 16) and 0xFF) / 255f
            val g = ((color shr 8) and 0xFF) / 255f
            val b = (color and 0xFF) / 255f
            val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
            val x0 = cx - hx; val x1 = cx + hx
            val y0 = cy - hy; val y1 = cy + hy
            val z0 = cz - hz; val z1 = cz + hz

            quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0f, 0f, 1f, r, g, b, emit)
            quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0f, 0f, -1f, r, g, b, emit)
            quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1f, 0f, 0f, r, g, b, emit)
            quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1f, 0f, 0f, r, g, b, emit)
            quad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0f, 1f, 0f, r, g, b, emit)
            quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0f, -1f, 0f, r, g, b, emit)
        }

        fun octahedron(cx: Float, cy: Float, cz: Float, radius: Float, color: Long, emit: Float) {
            val r = ((color shr 16) and 0xFF) / 255f
            val g = ((color shr 8) and 0xFF) / 255f
            val b = (color and 0xFF) / 255f
            val top = floatArrayOf(cx, cy + radius, cz)
            val bottom = floatArrayOf(cx, cy - radius, cz)
            val east = floatArrayOf(cx + radius, cy, cz)
            val west = floatArrayOf(cx - radius, cy, cz)
            val north = floatArrayOf(cx, cy, cz - radius)
            val south = floatArrayOf(cx, cy, cz + radius)

            tri(top, east, north, r, g, b, emit)
            tri(top, north, west, r, g, b, emit)
            tri(top, west, south, r, g, b, emit)
            tri(top, south, east, r, g, b, emit)
            tri(bottom, north, east, r, g, b, emit)
            tri(bottom, west, north, r, g, b, emit)
            tri(bottom, south, west, r, g, b, emit)
            tri(bottom, east, south, r, g, b, emit)
        }

        private fun quad(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float,
            dx: Float, dy: Float, dz: Float,
            nx: Float, ny: Float, nz: Float,
            r: Float, g: Float, b: Float, emit: Float
        ) {
            vert(ax, ay, az, nx, ny, nz, r, g, b, emit)
            vert(bx, by, bz, nx, ny, nz, r, g, b, emit)
            vert(cx, cy, cz, nx, ny, nz, r, g, b, emit)
            vert(ax, ay, az, nx, ny, nz, r, g, b, emit)
            vert(cx, cy, cz, nx, ny, nz, r, g, b, emit)
            vert(dx, dy, dz, nx, ny, nz, r, g, b, emit)
        }

        private fun tri(a: FloatArray, b: FloatArray, c: FloatArray, r: Float, g: Float, bcol: Float, emit: Float) {
            // Smooth normals for the crystal: normal points away from the
            // octahedron centre (already centred at origin of the vertex).
            val n1 = normalize(a)
            val n2 = normalize(b)
            val n3 = normalize(c)
            vert(a[0], a[1], a[2], n1[0], n1[1], n1[2], r, g, bcol, emit)
            vert(b[0], b[1], b[2], n2[0], n2[1], n2[2], r, g, bcol, emit)
            vert(c[0], c[1], c[2], n3[0], n3[1], n3[2], r, g, bcol, emit)
        }

        private fun normalize(v: FloatArray): FloatArray {
            val len = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).coerceAtLeast(0.0001f)
            return floatArrayOf(v[0] / len, v[1] / len, v[2] / len)
        }

        private fun vert(
            x: Float, y: Float, z: Float,
            nx: Float, ny: Float, nz: Float,
            r: Float, g: Float, b: Float, emit: Float
        ) {
            data.add(x); data.add(y); data.add(z)
            data.add(nx); data.add(ny); data.add(nz)
            data.add(r); data.add(g); data.add(b)
            data.add(emit)
        }

        fun build(): Mesh {
            val verts = FloatArray(data.size)
            for (i in data.indices) verts[i] = data[i]
            val buffer = ByteBuffer.allocateDirect(verts.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply { put(verts); position(0) }
            return Mesh(buffer, verts.size / FLOATS_PER_VERTEX)
        }
    }

    private companion object {
        const val FLOATS_PER_VERTEX = 10
        const val STRIDE = FLOATS_PER_VERTEX * 4
        const val MAX_POINTS = 512

        const val BASIC_VS = """
            uniform mat4 uVP;
            uniform mat4 uModel;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            attribute float aEmit;
            varying vec3 vColor;
            varying float vEmit;
            varying vec3 vN;
            varying vec3 vW;
            void main() {
                vec4 wp = uModel * vec4(aPos, 1.0);
                vW = wp.xyz;
                vN = mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNormal;
                vColor = aColor;
                vEmit = aEmit;
                gl_Position = uVP * wp;
            }
        """

        const val BASIC_FS = """
            precision mediump float;
            varying vec3 vColor;
            varying float vEmit;
            varying vec3 vN;
            varying vec3 vW;
            uniform vec3 uCam;
            uniform vec3 uFog;
            uniform vec3 uLight;
            void main() {
                vec3 n = normalize(vN);
                vec3 v = normalize(uCam - vW);
                vec3 l = normalize(uLight);
                float diff = max(dot(n, l), 0.0);
                float fill = 0.55 + 0.45 * max(n.y, 0.0);
                float rim = pow(1.0 - max(dot(n, v), 0.0), 2.4);
                float spec = pow(max(dot(reflect(-l, n), v), 0.0), 26.0);
                vec3 c = vColor * (0.26 + 0.68 * diff);
                c += vColor * fill * 0.16;
                c += vColor * rim * 0.55;
                c += vec3(0.35, 0.55, 0.9) * spec * 0.35;
                c += vColor * vEmit;
                float d = length(uCam - vW);
                float fog = smoothstep(26.0, 118.0, d);
                c = mix(c, uFog, fog);
                gl_FragColor = vec4(c, 1.0);
            }
        """

        const val SKY_VS = """
            attribute vec2 aPos;
            varying vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.999, 1.0);
            }
        """

        const val SKY_FS = """
            precision highp float;
            varying vec2 vUv;
            uniform float uTime;
            uniform float uAspect;
            uniform vec2 uShift;

            float hash21(vec2 p) {
                p = fract(p * vec2(123.34, 345.45));
                p += dot(p, p + 34.345);
                return fract(p.x * p.y);
            }
            float noise(vec2 p) {
                vec2 i = floor(p);
                vec2 f = fract(p);
                f = f * f * (3.0 - 2.0 * f);
                float a = hash21(i);
                float b = hash21(i + vec2(1.0, 0.0));
                float c = hash21(i + vec2(0.0, 1.0));
                float d = hash21(i + vec2(1.0, 1.0));
                return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
            }
            float fbm(vec2 p) {
                float v = 0.0;
                float a = 0.5;
                for (int i = 0; i < 5; i++) {
                    v += a * noise(p);
                    p *= 2.03;
                    a *= 0.5;
                }
                return v;
            }

            void main() {
                vec2 uv = vUv;
                vec2 p = vec2((uv.x - 0.5) * uAspect, uv.y - 0.5);

                vec3 col = mix(vec3(0.010, 0.006, 0.030), vec3(0.045, 0.012, 0.090), uv.y);

                float n = fbm(p * 2.2 + vec2(uTime * 0.010, 0.0) + uShift * 0.6);
                float n2 = fbm(p * 3.7 - vec2(uTime * 0.008, 0.0) + 9.0);
                vec3 neb = mix(vec3(0.11, 0.02, 0.24), vec3(0.02, 0.16, 0.26), n2);
                col += neb * smoothstep(0.42, 0.92, n) * 0.62;

                float horizon = exp(-abs(uv.y - 0.61) * 7.0);
                col += vec3(0.05, 0.15, 0.26) * horizon * 0.55;

                // Star field
                vec2 sp = (p + uShift * 0.15) * 46.0;
                vec2 cell = floor(sp);
                vec2 f = fract(sp) - 0.5;
                float h = hash21(cell);
                float tw = 0.55 + 0.45 * sin(uTime * 2.0 + h * 30.0);
                float star = (1.0 - smoothstep(0.0, 0.16, length(f))) * step(0.935, h) * tw;
                col += vec3(0.78, 0.85, 1.0) * star * 0.95;

                // Planet
                vec2 pc = vec2(0.735, 0.685);
                float pd = length((uv - pc) * vec2(uAspect, 1.0));
                float disk = 1.0 - smoothstep(0.135, 0.142, pd);
                float halo = 1.0 - smoothstep(0.142, 0.200, pd);
                vec3 planet = mix(vec3(0.17, 0.07, 0.31), vec3(0.04, 0.19, 0.33),
                                  smoothstep(-0.14, 0.14, uv.x - pc.x));
                planet *= 0.82 + 0.18 * noise((uv - pc) * 42.0);
                col = mix(col, planet, disk * 0.88);
                col += vec3(0.34, 0.52, 0.92) * halo * 0.10 * (1.0 - disk);

                // Small moon
                vec2 mc = vec2(0.34, 0.80);
                float md = length((uv - mc) * vec2(uAspect, 1.0));
                float mdisk = 1.0 - smoothstep(0.032, 0.037, md);
                col = mix(col, vec3(0.36, 0.30, 0.52), mdisk * 0.85);
                col += vec3(0.6, 0.5, 0.9) * (1.0 - smoothstep(0.037, 0.055, md)) * 0.06;

                float vig = 1.0 - smoothstep(0.30, 1.20, length((uv - 0.5) * vec2(uAspect, 1.0)));
                col *= 0.58 + 0.42 * vig;

                gl_FragColor = vec4(col, 1.0);
            }
        """

        const val TRACK_VS = """
            uniform mat4 uVP;
            attribute vec3 aPos;
            varying vec3 vW;
            void main() {
                vW = aPos;
                gl_Position = uVP * vec4(aPos, 1.0);
            }
        """

        const val TRACK_FS = """
            precision highp float;
            varying vec3 vW;
            uniform float uScroll;
            uniform float uTime;
            uniform vec3 uCam;
            uniform vec3 uFog;
            void main() {
                float x = vW.x;
                float zc = vW.z - uScroll;
                float ax = abs(x);
                float inside = 1.0 - smoothstep(3.78, 3.90, ax);

                vec3 c = mix(vec3(0.010, 0.006, 0.024), vec3(0.022, 0.013, 0.048), inside);

                // glossy centre sheen
                c += vec3(0.030, 0.016, 0.062) * (1.0 - smoothstep(0.0, 3.8, ax)) * inside;

                // lane dividers
                float lane = 1.0 - smoothstep(0.020, 0.070, abs(ax - 1.10));
                // outer edge
                float edge = 1.0 - smoothstep(0.030, 0.120, abs(ax - 3.44));
                // scrolling cross grid
                float gz = abs(mod(zc, 6.0) - 3.0);
                float grid = (1.0 - smoothstep(0.020, 0.075, gz)) * (1.0 - smoothstep(1.2, 3.9, ax));
                // long streak highlights
                float streak = (1.0 - smoothstep(0.6, 3.9, ax)) * (0.5 + 0.5 * sin(zc * 0.20 + uTime * 1.4));

                c += vec3(0.08, 0.52, 0.82) * lane * 0.85 * inside;
                c += vec3(0.46, 0.24, 0.98) * edge * 1.05 * inside;
                c += vec3(0.10, 0.06, 0.24) * grid * 0.9;
                c += vec3(0.020, 0.030, 0.070) * streak * inside;

                // void floor sparkle far out
                float far = smoothstep(60.0, 150.0, abs(vW.z));
                c += vec3(0.02, 0.03, 0.06) * far * (1.0 - inside);

                float d = length(vW.xz - uCam.xz);
                float fog = smoothstep(20.0, 105.0, d);
                c = mix(c, uFog, fog);

                gl_FragColor = vec4(c, 1.0);
            }
        """

        const val GLOW_VS = """
            uniform mat4 uVP;
            uniform float uScale;
            attribute vec3 aPos;
            attribute vec3 aColor;
            attribute float aSize;
            varying vec3 vColor;
            void main() {
                vColor = aColor;
                vec4 p = uVP * vec4(aPos, 1.0);
                gl_Position = p;
                gl_PointSize = clamp(aSize * uScale / max(p.w, 0.001), 1.0, 220.0);
            }
        """

        const val GLOW_FS = """
            precision mediump float;
            varying vec3 vColor;
            void main() {
                vec2 d = gl_PointCoord - 0.5;
                float r = length(d) * 2.0;
                float a = 1.0 - smoothstep(0.0, 1.0, r);
                a = pow(a, 1.7);
                gl_FragColor = vec4(vColor * a, a);
            }
        """
    }
}
