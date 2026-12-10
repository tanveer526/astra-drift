package com.tanveer.astradrift.runner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunnerEngineTest {

    private fun running(): RunnerEngine = RunnerEngine().apply {
        engineStart()
    }

    private fun RunnerEngine.engineStart() {
        request(Command.START)
        tick(1f / 60f)
    }

    @Test
    fun startRunBeginsScoring() {
        val engine = running()
        assertEquals(RunState.RUNNING, engine.state)
        repeat(60) { engine.tick(1f / 60f) }
        assertTrue("distance should produce score", engine.score > 0)
    }

    @Test
    fun jumpLiftsTheRunner() {
        val engine = running()
        engine.jump()
        engine.tick(0.08f)
        assertTrue("runner should rise after a jump", engine.playerY > 0.05f)
    }

    @Test
    fun doubleJumpIsCappedAtTwo() {
        val engine = running()
        engine.jump()
        engine.tick(0.05f)
        engine.jump()
        assertEquals(2, engine.jumpCount)
        engine.jump()
        assertEquals(2, engine.jumpCount)
    }

    @Test
    fun slidingDucksUnderAHighArch() {
        val engine = running()
        engine.slide()
        engine.obstacles.add(
            RunnerObstacle(z = 0f, lane = 1, kind = RunnerObstacle.Kind.HIGH_ARCH)
        )
        engine.tick(1f / 60f)
        assertEquals("sliding should clear the arch", RunState.RUNNING, engine.state)

        val standing = running()
        standing.obstacles.add(
            RunnerObstacle(z = 0f, lane = 1, kind = RunnerObstacle.Kind.HIGH_ARCH)
        )
        standing.tick(1f / 60f)
        assertEquals("standing should hit the arch", RunState.OVER, standing.state)
    }

    @Test
    fun runningIntoAPylonEndsTheRun() {
        val engine = running()
        // put some distance on the board so the run sets a new best
        repeat(60) { engine.tick(1f / 60f) }
        engine.obstacles.add(
            RunnerObstacle(z = 0f, lane = 1, kind = RunnerObstacle.Kind.PYLON)
        )
        engine.tick(1f / 60f)
        assertEquals(RunState.OVER, engine.state)
        assertTrue(engine.newBest)
    }

    @Test
    fun collectingAShardAddsScore() {
        val engine = running()
        engine.shardList.add(RunnerShard(z = 0f, lane = 1, y = 0.92f, phase = 0f))
        engine.tick(1f / 60f)
        assertEquals(1, engine.shardCount)
        assertTrue(engine.score >= 25)
    }

    @Test
    fun pauseFreezesTheWorld() {
        val engine = running()
        engine.request(Command.PAUSE)
        engine.tick(1f / 60f)
        val travel = engine.distance
        engine.tick(0.25f)
        assertEquals(travel, engine.distance, 0.0001f)
        assertEquals(RunState.PAUSED, engine.state)
    }

    @Test
    fun resumeContinuesTheRun() {
        val engine = running()
        engine.request(Command.PAUSE)
        engine.tick(1f / 60f)
        val travel = engine.distance
        engine.request(Command.RESUME)
        engine.tick(0.1f)
        assertEquals(RunState.RUNNING, engine.state)
        assertTrue(engine.distance > travel)
    }

    @Test
    fun lanesAreClampedToTheTrack() {
        val engine = running()
        repeat(4) { engine.request(Command.LEFT) }
        engine.tick(1f / 60f)
        assertEquals(0, engine.lane)
        repeat(6) { engine.request(Command.RIGHT) }
        engine.tick(1f / 60f)
        assertEquals(2, engine.lane)
    }

    @Test
    fun homeReturnsToReady() {
        val engine = running()
        engine.request(Command.HOME)
        engine.tick(1f / 60f)
        assertEquals(RunState.READY, engine.state)
        assertEquals(0, engine.score)
        assertTrue(engine.obstacles.isEmpty())
    }
}
