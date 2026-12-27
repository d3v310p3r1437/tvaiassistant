package com.example.service.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Plays 16-bit mono PCM chunks as they arrive (Gemini sends 24 kHz audio). [flush] drops whatever
 * is still queued, which is how the user's barge-in cuts the assistant off.
 */
class PcmPlayer(
    private val scope: CoroutineScope,
    private val sampleRate: Int = 24000
) {
    private val TAG = "PcmPlayer"
    private var track: AudioTrack? = null
    private var job: Job? = null
    @Volatile
    private var queue = Channel<ByteArray>(Channel.UNLIMITED)

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    /** Runs when the queue has been played out and nothing new arrived for a short while. */
    var onDrained: (() -> Unit)? = null

    fun start() {
        if (job != null) return
        val minBuffer = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val audioTrack = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuffer, sampleRate / 5 * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            Log.e(TAG, "AudioTrack could not be created", e)
            return
        }
        track = audioTrack
        audioTrack.play()
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val current = queue
                // A flush swaps in a new queue and closes the old one; a closed queue reads as empty.
                val chunk = withTimeoutOrNull(DRAIN_TIMEOUT_MS) { current.receiveCatching().getOrNull() }
                if (chunk == null) {
                    if (_isPlaying.value) {
                        _isPlaying.value = false
                        onDrained?.invoke()
                    }
                    continue
                }
                _isPlaying.value = true
                audioTrack.write(chunk, 0, chunk.size)
            }
        }
    }

    fun enqueue(pcm: ByteArray) {
        if (pcm.isEmpty()) return
        _isPlaying.value = true
        queue.trySend(pcm)
    }

    /** Stops the current speech immediately. */
    fun flush() {
        val old = queue
        queue = Channel(Channel.UNLIMITED)
        old.close()
        try {
            track?.pause()
            track?.flush()
            track?.play()
        } catch (e: Exception) {
            Log.w(TAG, "flush failed", e)
        }
        _isPlaying.value = false
    }

    fun stop() {
        job?.cancel()
        job = null
        queue.close()
        queue = Channel(Channel.UNLIMITED)
        try {
            track?.stop()
        } catch (_: Exception) {
        }
        track?.release()
        track = null
        _isPlaying.value = false
    }

    companion object {
        private const val DRAIN_TIMEOUT_MS = 250L
    }
}
