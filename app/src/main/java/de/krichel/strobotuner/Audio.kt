package de.krichel.strobotuner

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Process
import kotlin.math.PI
import kotlin.math.sin

private const val RATE = 48000

/** Records from the microphone and publishes [latest]. Nothing is stored. */
class Capture(private val context: Context) {
    @Volatile var settings = Settings()
    @Volatile var latest: Reading? = null
        private set
    @Volatile private var running = false
    private var thread: Thread? = null

    /** Caller must hold RECORD_AUDIO. Returns false if the microphone is unavailable. */
    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val unprocessed =
            manager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val source = if (unprocessed) MediaRecorder.AudioSource.UNPROCESSED
        else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val minimum = AudioRecord.getMinBufferSize(
            RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT
        )
        if (minimum <= 0) return false
        val record = try {
            AudioRecord(
                source, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_FLOAT, maxOf(minimum, RATE * 4 / 5)
            )
        } catch (e: IllegalArgumentException) {
            return false
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return false
        }
        record.startRecording()
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            record.release()
            return false
        }
        running = true
        thread = Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val analyzer = Analyzer(RATE)
            val block = FloatArray(analyzer.hop)
            try {
                while (running) {
                    var filled = 0
                    while (running && filled < block.size) {
                        val n = record.read(
                            block, filled, block.size - filled, AudioRecord.READ_BLOCKING
                        )
                        if (n <= 0) running = false else filled += n
                    }
                    if (filled == block.size) latest = analyzer.process(block, settings)
                }
            } finally {
                record.stop()
                record.release()
            }
        }.also { it.start() }
        return true
    }

    fun stop() {
        running = false
        thread?.join()
        thread = null
        latest = null
    }
}

/** Plays a reference tone with two weak overtones so low notes stay audible. */
class TonePlayer {
    @Volatile var frequency = 440.0
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread { play() }.also { it.start() }
    }

    fun stop() {
        running = false
        thread?.join()
        thread = null
    }

    private fun play() {
        val minimum = AudioTrack.getMinBufferSize(
            RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minimum, 8192))
            .build()
        val block = FloatArray(480)
        var phase = 0.0
        var gain = 0.0
        try {
            track.play()
            // After stop() keep writing until the fade-out is done (avoids clicks).
            while (running || gain > 0.0) {
                val hz = frequency
                for (i in block.indices) {
                    gain = (gain + if (running) 0.001 else -0.001).coerceIn(0.0, 1.0)
                    val w = 2 * PI * phase
                    block[i] = (gain * (0.4 * sin(w) + 0.1 * sin(2 * w) + 0.05 * sin(3 * w))).toFloat()
                    phase = (phase + hz / RATE) % 1.0
                }
                if (track.write(block, 0, block.size, AudioTrack.WRITE_BLOCKING) < 0) break
            }
            track.stop()
        } finally {
            track.release()
        }
    }
}
