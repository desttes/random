package teleprompter.app

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import kotlin.concurrent.thread

/**
 * Turns the microphone into words, entirely on the phone. All callbacks run on the main thread.
 *
 * The camera records its own audio at the same time. Android lets one app open the mic twice, and
 * using the camera's audio source here lets both share a single input.
 */
class Listener(context: Context, private val events: Events) {
    interface Events {
        fun onReady()
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onSilenced(silenced: Boolean)
        fun onError(message: String)
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false

    fun start() {
        if (running) return
        running = true
        thread(name = "listener") {
            try {
                listen(model(app))
            } catch (e: Throwable) {
                post { onError(e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    /** Stops for good; make a new Listener to listen again. */
    fun stop() {
        running = false
        main.removeCallbacksAndMessages(null)
    }

    private fun post(f: Events.() -> Unit) {
        main.post { if (running) events.f() }
    }

    @SuppressLint("MissingPermission") // Checked by PrompterActivity.
    private fun listen(model: Model) {
        if (!running) return
        val size = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(size > 0) { "Microphone doesn't support $RATE Hz" }
        val mic = AudioRecord(
            MediaRecorder.AudioSource.CAMCORDER, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(size, RATE * 2),
        )
        try {
            check(mic.state == AudioRecord.STATE_INITIALIZED) { "Can't open the microphone" }
            Recognizer(model, RATE.toFloat()).use { recognizer ->
                mic.startRecording()
                post { onReady() }
                val buffer = ShortArray(RATE / 10)
                var last = ""
                var zeros = 0
                while (running) {
                    val n = mic.read(buffer, 0, buffer.size)
                    check(n >= 0) { "Microphone stopped (error $n)" }
                    // Android feeds pure zeros when it takes the mic away; a quiet room never does that.
                    if ((0 until n).all { buffer[it].toInt() == 0 }) {
                        if (++zeros == 20) post { onSilenced(true) }
                    } else {
                        if (zeros >= 20) post { onSilenced(false) }
                        zeros = 0
                    }
                    if (recognizer.acceptWaveForm(buffer, n)) {
                        val text = JSONObject(recognizer.result).optString("text")
                        last = ""
                        if (text.isNotEmpty()) post { onFinal(text) }
                    } else {
                        val text = JSONObject(recognizer.partialResult).optString("partial")
                        if (text != last && text.isNotEmpty()) post { onPartial(text) }
                        last = text
                    }
                }
            }
        } finally {
            mic.release()
        }
    }

    companion object {
        private const val RATE = 16000
        private var loaded: Model? = null

        /** Loads the model once per process. The first run copies it out of the APK. */
        @Synchronized
        private fun model(context: Context): Model = loaded ?: run {
            val dir = File(context.filesDir, "model-0.15")
            if (!dir.exists()) {
                val part = File(context.filesDir, "model-part")
                part.deleteRecursively()
                copy(context, "model", part)
                check(part.renameTo(dir)) { "Can't save the speech model" }
            }
            Model(dir.path).also { loaded = it }
        }

        private fun copy(context: Context, asset: String, to: File) {
            val children = context.assets.list(asset).orEmpty()
            if (children.isEmpty()) {
                context.assets.open(asset).use { i -> to.outputStream().use { o -> i.copyTo(o) } }
            } else {
                to.mkdirs()
                children.forEach { copy(context, "$asset/$it", File(to, it)) }
            }
        }
    }
}
