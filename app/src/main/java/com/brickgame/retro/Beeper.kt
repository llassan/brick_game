package com.brickgame.retro

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.brickgame.retro.engine.Sfx
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.sign
import kotlin.math.sin

/**
 * The console beeper. Generates little square-wave WAV clips at first
 * launch (cached in cacheDir) and plays them through a SoundPool —
 * same piezo chirps as the real hardware.
 */
class Beeper(context: Context) {

    var enabled = true

    private val pool: SoundPool
    private val ids = HashMap<Sfx, Int>()

    private companion object {
        const val SAMPLE_RATE = 22050
        const val CACHE_VERSION = 1
    }

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attrs).build()
        for (sfx in Sfx.values()) {
            val file = File(context.cacheDir, "sfx_v${CACHE_VERSION}_${sfx.name.lowercase()}.wav")
            if (!file.exists()) writeWav(file, notesFor(sfx))
            ids[sfx] = pool.load(file.absolutePath, 1)
        }
    }

    fun play(sfx: Sfx) {
        if (!enabled) return
        ids[sfx]?.let { pool.play(it, 0.45f, 0.45f, 1, 0, 1f) }
    }

    fun release() {
        pool.release()
    }

    /** (frequencyHz, durationMs) note sequences per effect. */
    private fun notesFor(sfx: Sfx): List<Pair<Int, Int>> = when (sfx) {
        Sfx.CLICK -> listOf(1800 to 18)
        Sfx.MOVE -> listOf(1050 to 22)
        Sfx.ROTATE -> listOf(1350 to 28)
        Sfx.DROP -> listOf(320 to 40)
        Sfx.LINE -> listOf(900 to 45, 1200 to 45, 1600 to 70)
        Sfx.EAT -> listOf(1300 to 30, 1700 to 35)
        Sfx.CRASH -> listOf(420 to 70, 300 to 70, 190 to 140)
        Sfx.LEVELUP -> listOf(800 to 50, 1000 to 50, 1350 to 85)
        Sfx.GAMEOVER -> listOf(880 to 95, 700 to 95, 520 to 95, 340 to 170)
        Sfx.START_GAME -> listOf(700 to 45, 900 to 45, 1150 to 45, 1500 to 90)
    }

    private fun writeWav(file: File, notes: List<Pair<Int, Int>>) {
        val samples = ArrayList<Short>()
        for ((freq, durMs) in notes) {
            val n = SAMPLE_RATE * durMs / 1000
            for (i in 0 until n) {
                val t = i.toDouble() / SAMPLE_RATE
                val sq = sign(sin(2.0 * PI * freq * t)) // square wave
                val env = 1.0 - i.toDouble() / n * 0.55 // gentle decay per note
                samples.add((sq * env * 0.28 * Short.MAX_VALUE).toInt().toShort())
            }
            // tiny silent gap between notes so they don't smear
            repeat(SAMPLE_RATE * 12 / 1000) { samples.add(0) }
        }

        val dataSize = samples.size * 2
        RandomAccessFile(file, "rw").use { f ->
            f.setLength(0)
            f.writeBytes("RIFF")
            f.writeInt(Integer.reverseBytes(36 + dataSize))
            f.writeBytes("WAVE")
            f.writeBytes("fmt ")
            f.writeInt(Integer.reverseBytes(16))
            f.writeShort(java.lang.Short.reverseBytes(1).toInt())           // PCM
            f.writeShort(java.lang.Short.reverseBytes(1).toInt())           // mono
            f.writeInt(Integer.reverseBytes(SAMPLE_RATE))
            f.writeInt(Integer.reverseBytes(SAMPLE_RATE * 2))               // byte rate
            f.writeShort(java.lang.Short.reverseBytes(2).toInt())           // block align
            f.writeShort(java.lang.Short.reverseBytes(16).toInt())          // bits
            f.writeBytes("data")
            f.writeInt(Integer.reverseBytes(dataSize))
            val bytes = ByteArray(dataSize)
            for ((i, s) in samples.withIndex()) {
                bytes[i * 2] = (s.toInt() and 0xFF).toByte()
                bytes[i * 2 + 1] = ((s.toInt() shr 8) and 0xFF).toByte()
            }
            f.write(bytes)
        }
    }
}
