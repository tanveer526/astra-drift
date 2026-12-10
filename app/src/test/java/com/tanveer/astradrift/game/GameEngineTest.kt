package com.tanveer.astradrift.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineTest {

    private fun newEngine(): GameEngine =
        GameEngine().apply {
            resize(1080f, 2400f)
            startRun()
        }

    @Test
    fun startRunBeginsScoring() {
        val engine = newEngine()
        assertEquals(RunState.RUNNING, engine.state)
        assertEquals(0, engine.score)
        // a second of distance produces score
        repeat(60) { engine.update(1f / 60f) }
        assertTrue(engine.score > 0)
    }

    @Test
    fun jumpLiftsTheComet() {
        val engine = newEngine()
        val startY = engine.playerY
        engine.jump()
        engine.update(0.08f)
        assertTrue("player should rise after jump", engine.playerY < startY)
    }

    @Test
    fun doubleJumpIsCappedAtTwo() {
        val engine = newEngine()
        engine.jump()
        engine.update(0.05f)
        engine.jump()
        val vyAfterSecond = engine.playerVY
        engine.update(0.01f)
        engine.jump()
        // third jump must not reset upward velocity
        assertTrue("third tap should be ignored", engine.playerVY > vyAfterSecond)
    }

    @Test
    fun hittingASpireEndsTheRun() {
        val engine = newEngine()
        engine.obstacles.add(
            Obstacle(
                x = engine.playerX,
                kind = Obstacle.Kind.SPIRE,
                width = 90f,
                height = 420f,
                spawnY = engine.groundY,
                phase = 0f
            )
        )
        engine.update(1f / 60f)
        assertEquals(RunState.OVER, engine.state)
    }

    @Test
    fun collectingAStarAddsScore() {
        val engine = newEngine()
        engine.stars.add(StarPickup(engine.playerX, engine.playerY, 0f))
        engine.update(1f / 60f)
        assertEquals(1, engine.starsTaken)
        assertTrue(engine.score >= 10)
    }

    @Test
    fun pauseFreezesTheWorld() {
        val engine = newEngine()
        engine.pause()
        val travel = engine.travel
        engine.update(0.25f)
        assertEquals(travel, engine.travel, 0.0001f)
        assertEquals(RunState.PAUSED, engine.state)
    }

    @Test
    fun resumeContinuesTheRun() {
        val engine = newEngine()
        engine.pause()
        engine.resume()
        engine.update(0.1f)
        assertEquals(RunState.RUNNING, engine.state)
        assertTrue(engine.travel > 0f)
    }
}
