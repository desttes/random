package teleprompter.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.AudioStats
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import teleprompter.Follower
import teleprompter.Script
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PrompterActivity : AppCompatActivity(), Listener.Events {
    private lateinit var prompt: PromptView
    private lateinit var status: TextView
    private lateinit var record: Button
    private lateinit var flip: Button
    private lateinit var follower: Follower

    private var listener: Listener? = null
    private var camera: ProcessCameraProvider? = null
    private var video: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

    private val permissions = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (allowed()) startCamera() else status.text = "Allow camera and microphone in Android Settings to use this"
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.prompter)
        prompt = findViewById(R.id.prompt)
        status = findViewById(R.id.status)
        record = findViewById(R.id.record)
        flip = findViewById(R.id.flip)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.overlay)) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            // Landscape is short, so the text gets all the height above the buttons.
            findViewById<View>(R.id.gap).visibility = View.GONE
            (prompt.layoutParams as LinearLayout.LayoutParams).weight = 1f
        }

        val script = Script(prefs.getString("script", "")!!)
        follower = Follower(script)
        state?.let { follower.jumpToWord(it.getInt("word")) }
        prompt.script = script
        prompt.word = follower.wordIndex
        prompt.textSp = prefs.getFloat("textSp", 30f)
        prompt.shade = prefs.getInt("shade", 90)
        prompt.onWordTapped = ::moveTo

        findViewById<View>(R.id.top).setOnClickListener { moveTo(0) }
        findViewById<View>(R.id.smaller).setOnClickListener { resize(-2f) }
        findViewById<View>(R.id.larger).setOnClickListener { resize(2f) }
        flip.setOnClickListener {
            prefs.edit { putBoolean("back", !prefs.getBoolean("back", false)) }
            bindCamera()
        }
        record.setOnClickListener { recording?.stop() ?: startRecording() }
        findViewById<SeekBar>(R.id.shade).apply {
            progress = prompt.shade
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) { prompt.shade = value }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) = prefs.edit { putInt("shade", bar.progress) }
            })
        }

        if (allowed()) startCamera() else ask.launch(permissions)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("word", follower.wordIndex)
    }

    override fun onStart() {
        super.onStart()
        if (allowed()) listen()
    }

    override fun onStop() {
        super.onStop()
        recording?.stop()
        listener?.stop()
        listener = null
    }

    private fun allowed() =
        permissions.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

    private fun moveTo(word: Int) {
        follower.jumpToWord(word)
        prompt.word = follower.wordIndex
    }

    private fun resize(by: Float) {
        prompt.textSp += by
        prefs.edit { putFloat("textSp", prompt.textSp) }
    }

    // Listening

    private fun listen() {
        if (listener != null) return
        status.text = "Loading speech recognition…"
        listener = Listener(this, this).also { it.start() }
    }

    override fun onReady() { status.text = "Listening" }

    override fun onPartial(text: String) = heard(text, follower.partial(text))

    override fun onFinal(text: String) = heard(text, follower.final(text))

    private fun heard(text: String, moved: Boolean) {
        if (moved) prompt.word = follower.wordIndex
        status.text = "Heard: " + text.split(' ').takeLast(7).joinToString(" ")
    }

    override fun onSilenced(silenced: Boolean) {
        status.text = if (silenced) "Android muted the microphone for the prompter" else "Listening"
    }

    override fun onError(message: String) {
        status.text = "Speech recognition failed: $message"
        listener?.stop()
        listener = null
    }

    // Camera

    private fun startCamera() {
        listen()
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                camera = future.get()
                bindCamera()
            } catch (e: Exception) {
                status.text = "Camera failed: ${e.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val provider = camera ?: return
        val back = prefs.getBoolean("back", false)
        val preview = Preview.Builder().build()
        preview.surfaceProvider = findViewById<PreviewView>(R.id.preview).surfaceProvider
        val recorder = Recorder.Builder().setQualitySelector(
            QualitySelector.from(Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD))
        ).build()
        val capture = VideoCapture.withOutput(recorder)
        try {
            provider.unbindAll()
            provider.bindToLifecycle(
                this, if (back) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA, preview, capture,
            )
            video = capture
        } catch (e: Exception) {
            video = null
            status.text = "Camera failed: ${e.message}"
        }
    }

    @SuppressLint("MissingPermission") // The camera only starts once both permissions are granted.
    private fun startRecording() {
        val capture = video ?: return
        val name = "teleprompter-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Teleprompter")
        }
        val output = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values).build()
        // Rotating would rebuild the screen and cut the video.
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        flip.isEnabled = false
        recording = capture.output.prepareRecording(this, output).withAudioEnabled()
            .start(ContextCompat.getMainExecutor(this), ::onVideo)
        record.text = "Stop"
    }

    private fun onVideo(event: VideoRecordEvent) {
        when (event) {
            is VideoRecordEvent.Status -> {
                val s = event.recordingStats
                val seconds = s.recordedDurationNanos / 1_000_000_000
                record.text = String.format(Locale.US, "Stop %d:%02d", seconds / 60, seconds % 60)
                if (s.audioStats.audioState == AudioStats.AUDIO_STATE_SOURCE_SILENCED)
                    status.text = "Warning: the video has no sound right now"
            }
            is VideoRecordEvent.Finalize -> {
                recording = null
                record.text = "Record"
                flip.isEnabled = true
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                val message = if (event.hasError()) "Recording ended with error ${event.error}"
                    else "Saved to Movies/Teleprompter"
                Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
            }
        }
    }
}
