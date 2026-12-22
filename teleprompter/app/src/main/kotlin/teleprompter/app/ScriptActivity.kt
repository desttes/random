package teleprompter.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

val Context.prefs get() = getSharedPreferences("teleprompter", Context.MODE_PRIVATE)!!

class ScriptActivity : AppCompatActivity() {
    private lateinit var script: EditText

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        setContentView(R.layout.script)
        val root = findViewById<android.view.View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        script = findViewById(R.id.script)
        script.setText(prefs.getString("script", ""))
        findViewById<Button>(R.id.start).setOnClickListener {
            if (script.text.isBlank()) {
                Toast.makeText(this, "Paste a script first", Toast.LENGTH_SHORT).show()
            } else {
                save()
                startActivity(Intent(this, PrompterActivity::class.java))
            }
        }
    }

    override fun onPause() {
        super.onPause()
        save()
    }

    private fun save() = prefs.edit { putString("script", script.text.toString()) }
}
