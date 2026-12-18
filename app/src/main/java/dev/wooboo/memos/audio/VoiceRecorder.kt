package dev.wooboo.memos.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight AAC (.m4a) audio recorder optimized for speech-to-text (Parakeet Ultra / Whisper)
 * and compact Memos audio attachments.
 */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    val isRecording: Boolean
        get() = recorder != null

    fun start(): File {
        stopSilently()
        val dir = File(context.cacheDir, "voice_recordings").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(dir, "voice-$stamp.m4a")

        val instance = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        try {
            instance.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(44_100)
                setAudioEncodingBitRate(96_000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = instance
            outputFile = file
            startedAtMs = System.currentTimeMillis()
            return file
        } catch (e: Exception) {
            runCatching { instance.release() }
            file.delete()
            throw e
        }
    }

    fun stop(): File? {
        val current = recorder ?: return null
        val file = outputFile
        recorder = null
        outputFile = null
        return try {
            current.stop()
            file?.takeIf { it.exists() && it.length() > 0L }
        } catch (_: Exception) {
            file?.delete()
            null
        } finally {
            runCatching { current.release() }
        }
    }

    fun cancel() {
        val file = outputFile
        stopSilently()
        file?.delete()
    }

    fun currentAmplitude(): Int =
        runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)

    fun elapsedMillis(): Long =
        if (isRecording) (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L) else 0L

    private fun stopSilently() {
        val current = recorder ?: return
        recorder = null
        outputFile = null
        runCatching { current.stop() }
        runCatching { current.release() }
    }
}
