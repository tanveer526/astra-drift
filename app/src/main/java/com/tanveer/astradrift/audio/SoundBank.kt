package com.tanveer.astradrift.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tiny procedural sound bank: every effect is synthesised into a WAV in the
 * cache dir on first launch, then played through [SoundPool]. No assets, no
 * network, no permissions.
 */
class SoundBank(context: Context) {

    private val pool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    var muted: Boolean = false

    private val jumpId: Int
    private val doubleId: Int
    private val starId: Int
    private val landId: Int
    private val slideId: Int
    private val hitId: Int
    private val startId: Int

    init {
        jumpId = load(context, "jump", sweep(0.15f, 470f, 900f, 0.42f, 11f, harmonic = 0.22f))
        doubleId = load(context, "double", sweep(0.16f, 640f, 1180f, 0.38f, 10f, harmonic = 0.25f))
        starId = load(context, "star", concat(sweep(0.06f, 1175f, 1175f, 0.30f, 18f), sweep(0.09f, 1568f, 1568f, 0.28f, 14f)))
        landId = load(context, "land", sweep(0.10f, 170f, 85f, 0.30f, 24f, noise = 0.18f))
        slideId = load(context, "slide", sweep(0.26f, 900f, 190f, 0.24f, 9f, noise = 0.34f))
        hitId = load(context, "hit", concat(sweep(0.34f, 200f, 54f, 0.45f, 7f, noise = 0.40f), sweep(0.20f, 90f, 40f, 0.30f, 9f, noise = 0.25f)))
        startId = load(context, "start", sweep(0.30f, 300f, 940f, 0.30f, 5f, harmonic = 0.30f))
    }

    fun jump() = play(jumpId, 0.75f, rate = 1f)

    fun doubleJump() = play(doubleId, 0.70f, rate = 1.05f)

    fun star(combo: Int = 0) = play(starId, 0.55f, rate = 1f + (combo % 5) * 0.05f)

    fun land() = play(landId, 0.35f, rate = 1f)

    fun slide() = play(slideId, 0.45f, rate = 1f)

    fun hit() = play(hitId, 0.85f, rate = 1f)

    fun start() = play(startId, 0.55f, rate = 1f)

    private fun play(id: Int, volume: Float, rate: Float) {
        if (muted || id == 0) return
        pool.play(id, volume, volume, 1, 0, rate)
    }

    fun release() {
        pool.release()
    }

    private fun load(context: Context, name: String, samples: ShortArray): Int {
        return try {
            val file = File(context.cacheDir, "sfx_$name.wav")
            writeWav(file, samples)
            pool.load(file.absolutePath, 1)
        } catch (t: Throwable) {
            0
        }
    }

    private fun writeWav(file: File, samples: ShortArray) {
        val dataSize = samples.size * 2
        DataOutputStream(BufferedOutputStream(FileOutputStream(file))).use { out ->
            out.writeBytes("RIFF")
            out.writeIntLE(36 + dataSize)
            out.writeBytes("WAVE")
            out.writeBytes("fmt ")
            out.writeIntLE(16)
            out.writeShortLE(1)
            out.writeShortLE(1)
            out.writeIntLE(SAMPLE_RATE)
            out.writeIntLE(SAMPLE_RATE * 2)
            out.writeShortLE(2)
            out.writeShortLE(16)
            out.writeBytes("data")
            out.writeIntLE(dataSize)
            for (s in samples) out.writeShortLE(s.toInt() and 0xFFFF)
        }
    }

    private fun DataOutputStream.writeIntLE(value: Int) {
        writeByte(value and 0xFF)
        writeByte((value shr 8) and 0xFF)
        writeByte((value shr 16) and 0xFF)
        writeByte((value shr 24) and 0xFF)
    }

    private fun DataOutputStream.writeShortLE(value: Int) {
        writeByte(value and 0xFF)
        writeByte((value shr 8) and 0xFF)
    }

    private fun concat(a: ShortArray, b: ShortArray): ShortArray {
        val out = ShortArray(a.size + b.size)
        a.copyInto(out, 0)
        b.copyInto(out, a.size)
        return out
    }

    private fun sweep(
        duration: Float,
        startHz: Float,
        endHz: Float,
        amp: Float,
        decay: Float,
        noise: Float = 0f,
        harmonic: Float = 0f
    ): ShortArray {
        val n = (duration * SAMPLE_RATE).toInt().coerceAtLeast(1)
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toFloat() / SAMPLE_RATE
            val p = i.toFloat() / n
            val hz = startHz + (endHz - startHz) * p * p
            phase += 2.0 * PI * hz / SAMPLE_RATE
            val env = exp(-decay * t) * (1f - p)
            var v = sin(phase).toFloat()
            if (harmonic > 0f) v += harmonic * sin(phase * 2.0).toFloat()
            if (noise > 0f) v += noise * (Random.nextFloat() * 2f - 1f)
            val s = (v * amp * env * 0.85f).coerceIn(-1f, 1f)
            out[i] = (s * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private companion object {
        const val SAMPLE_RATE = 44100
    }
}
