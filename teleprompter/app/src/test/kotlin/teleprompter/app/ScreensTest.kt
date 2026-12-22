package teleprompter.app

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.core.content.edit
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Opens the real screens in a simulated Android. The camera and speech engine aren't available there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreensTest {
    private val app = RuntimeEnvironment.getApplication()

    @Before fun setUp() {
        app.prefs.edit { putString("script", "First words of a script.\n\n\n[note] Then a second paragraph with 5 more words") }
    }

    @Test fun scriptScreenOpens() {
        Robolectric.buildActivity(ScriptActivity::class.java).setup()
    }

    @Test fun prompterOpensDrawsAndFollows() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        open()
    }

    @Test fun prompterOpensBeforePermissionIsGranted() = open()

    @Test @Config(qualifiers = "land") fun prompterOpensInLandscape() = open()

    private fun open() {
        val controller = Robolectric.buildActivity(PrompterActivity::class.java).setup()
        val activity = controller.get()
        val prompt = activity.findViewById<PromptView>(R.id.prompt)
        fun draw() {
            prompt.measure(
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            )
            prompt.layout(0, 0, 720, 800)
            prompt.draw(Canvas(Bitmap.createBitmap(720, 800, Bitmap.Config.ARGB_8888)))
        }
        draw()
        activity.onPartial("first words of")
        assertEquals(3, prompt.word)
        draw()
        activity.onFinal("first words of a script then a second paragraph with five more words")
        assertEquals(prompt.script.words.size, prompt.word)
        draw()
        activity.findViewById<View>(R.id.larger).performClick()
        activity.findViewById<View>(R.id.top).performClick()
        assertEquals(0, prompt.word)
        draw()
        controller.recreate()
        controller.pause().stop().destroy()
    }
}
