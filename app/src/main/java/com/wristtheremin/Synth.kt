package com.wristtheremin

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * A small theremin voice: a sine with a few harmonics that grow as you play louder, a gentle
 * vibrato, glide between notes and an optional echo. Runs on its own thread and streams float
 * PCM to an AudioTrack; the UI thread only sets the targets.
 */
class Synth {
    @Volatile var targetFreq = 440f
    @Volatile var targetVol = 0f      // 0..1
    @Volatile var glideMs = 40f
    @Volatile var echo = false

    /** Smoothed values the UI can draw. */
    @Volatile var level = 0f
        private set

    private val rate = 48000
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread({ loop() }, "synth").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
    }

    private fun loop() {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(min * 2)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track.play()

        val block = FloatArray(256)
        val delay = FloatArray((rate * 0.32f).toInt())
        var dPos = 0
        var phase = 0.0
        var vibPhase = 0.0
        var freq = targetFreq.toDouble()
        var vol = 0.0
        var echoMix = 0.0
        val volK = 1 - exp(-1.0 / (rate * 0.025))     // 25 ms volume smoothing
        val echoK = 1 - exp(-1.0 / (rate * 0.08))
        val twoPi = 2 * PI

        while (running) {
            val glideK = 1 - exp(-1.0 / (rate * glideMs.coerceAtLeast(1f) / 1000.0))
            val tf = targetFreq.toDouble()
            val tv = targetVol.toDouble()
            val te = if (echo) 1.0 else 0.0
            for (i in block.indices) {
                freq += (tf - freq) * glideK
                vol += (tv - vol) * volK
                echoMix += (te - echoMix) * echoK
                // vibrato: about 7 cents at 5.5 Hz, a little deeper when playing loud
                vibPhase += twoPi * 5.5 / rate
                val f = freq * (1 + (0.003 + 0.002 * vol) * sin(vibPhase))
                phase += twoPi * f / rate
                if (phase > twoPi) phase -= twoPi
                // brighter as it gets louder: harmonics fade in with the volume
                val b = vol
                var s = sin(phase) + b * (0.45 * sin(2 * phase) + 0.25 * sin(3 * phase) + 0.12 * sin(4 * phase))
                s /= (1 + 0.82 * b)
                var out = s * vol
                // echo
                val d = delay[dPos]
                delay[dPos] = (out + d * 0.42).toFloat()
                dPos = (dPos + 1) % delay.size
                out += d * 0.38 * echoMix
                block[i] = tanh(out * 1.6).toFloat() * 0.92f
            }
            level = vol.toFloat()
            track.write(block, 0, block.size, AudioTrack.WRITE_BLOCKING)
        }
        track.pause()
        track.flush()
        track.release()
    }
}
