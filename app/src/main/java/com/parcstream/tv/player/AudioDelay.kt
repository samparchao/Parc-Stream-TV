package com.parcstream.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import java.nio.ByteBuffer

/**
 * Moves the sound later (positive) or earlier (negative) against the picture, for files whose audio is out of sync.
 * Later = silence put in front of what is playing; earlier = a little of the sound skipped. It works on decoded
 * audio only: a Dolby or DTS bitstream sent untouched to a receiver can't be edited.
 */
@OptIn(UnstableApi::class)
class AudioDelay : BaseAudioProcessor() {
    private val lock = Any()
    private var delayMs = 0
    private var pendingSilence = 0L
    private var pendingSkip = 0L
    private var frameSize = 1
    private var sampleRate = 48_000

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!Util.isEncodingLinearPcm(inputAudioFormat.encoding)) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        frameSize = inputAudioFormat.bytesPerFrame
        sampleRate = inputAudioFormat.sampleRate
        return inputAudioFormat
    }

    /** Sets the total delay. Takes effect straight away, without restarting playback. */
    fun set(ms: Int) {
        synchronized(lock) {
            val diff = ms - delayMs
            delayMs = ms
            if (diff > 0) pendingSilence += bytes(diff) else pendingSkip += bytes(-diff)
        }
    }

    private fun bytes(ms: Int): Long = ms.toLong() * sampleRate / 1000 * frameSize

    override fun onFlush() {
        // After a seek the buffered audio is gone, so start the offset again.
        synchronized(lock) {
            pendingSilence = if (delayMs > 0) bytes(delayMs) else 0
            pendingSkip = if (delayMs < 0) bytes(-delayMs) else 0
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        var skip = 0L
        var silence = 0L
        synchronized(lock) {
            if (pendingSkip > 0) {
                skip = minOf(pendingSkip, inputBuffer.remaining().toLong()) / frameSize * frameSize
                pendingSkip -= skip
            }
            silence = pendingSilence / frameSize * frameSize
            pendingSilence -= silence
        }
        if (skip > 0) inputBuffer.position(inputBuffer.position() + skip.toInt())
        val rest = inputBuffer.remaining()
        val out = replaceOutputBuffer(rest + silence.toInt())
        if (silence > 0) out.put(ByteArray(silence.toInt()))
        out.put(inputBuffer)
        out.flip()
    }
}
