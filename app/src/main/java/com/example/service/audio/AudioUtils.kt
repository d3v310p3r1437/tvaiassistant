package com.example.service.audio

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Builds a WAV file from 16-bit little-endian mono PCM samples. */
object WavEncoder {
    fun encode(pcm: ByteArray, sampleRate: Int, channels: Int = 1): ByteArray {
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcm.size)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort((channels * bitsPerSample / 8).toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcm.size)
        }.array()
        return ByteArrayOutputStream(44 + pcm.size).apply {
            write(header)
            write(pcm)
        }.toByteArray()
    }
}

/**
 * Decides when a spoken command has ended, from the loudness of short audio frames.
 * Feed it one frame at a time; it answers whether recording should continue.
 */
class SilenceDetector(
    private val frameMs: Int = 100,
    private val calibrationMs: Int = 300,
    private val trailingSilenceMs: Int = 1200,
    private val noSpeechTimeoutMs: Int = 5000,
    private val maxLengthMs: Int = 10000,
    private val minThreshold: Double = 400.0
) {
    enum class State { LISTENING, DONE_SPEECH, DONE_NO_SPEECH }

    private var elapsedMs = 0
    private var noiseSum = 0.0
    private var noiseFrames = 0
    private var silenceMs = 0
    var heardSpeech = false
        private set

    val threshold: Double
        get() {
            val floor = if (noiseFrames == 0) 0.0 else noiseSum / noiseFrames
            return maxOf(minThreshold, floor * 2.5)
        }

    fun onFrame(rms: Double): State {
        elapsedMs += frameMs
        if (elapsedMs <= calibrationMs && !heardSpeech) {
            noiseSum += rms
            noiseFrames++
            return State.LISTENING
        }
        if (rms >= threshold) {
            heardSpeech = true
            silenceMs = 0
        } else if (heardSpeech) {
            silenceMs += frameMs
        }
        return when {
            heardSpeech && silenceMs >= trailingSilenceMs -> State.DONE_SPEECH
            heardSpeech && elapsedMs >= maxLengthMs -> State.DONE_SPEECH
            !heardSpeech && elapsedMs >= noSpeechTimeoutMs -> State.DONE_NO_SPEECH
            else -> State.LISTENING
        }
    }

    companion object {
        /** Root-mean-square loudness of 16-bit samples. */
        fun rms(samples: ShortArray, count: Int = samples.size): Double {
            if (count <= 0) return 0.0
            var sum = 0.0
            for (i in 0 until count) {
                val s = samples[i].toDouble()
                sum += s * s
            }
            return sqrt(sum / count)
        }
    }
}
