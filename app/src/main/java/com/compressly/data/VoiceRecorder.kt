package com.compressly.data

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** Records the microphone to an AAC file. */
class VoiceRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var file: File? = null

    fun start(target: File): Boolean {
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        return runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44_100)
            r.setAudioEncodingBitRate(128_000)
            r.setOutputFile(target.path)
            r.prepare()
            r.start()
            recorder = r
            file = target
        }.onFailure {
            r.release()
            target.delete()
        }.isSuccess
    }

    /** Null when nothing usable was recorded, which is what a very short press gives. */
    fun stop(): File? {
        val r = recorder ?: return null
        val target = file
        recorder = null
        file = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        if (!ok) target?.delete()
        return target.takeIf { ok }
    }
}
