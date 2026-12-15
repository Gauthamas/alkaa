package com.escodro.alkaa

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.escodro.alkaa.galvanizer.CommandBar
import com.escodro.shared.MainView

/**
 * Main Alkaa Activity.
 */
internal class MainActivity : AppCompatActivity() {

    /** The Galvanizer command bar, or null when the device or the model file is missing. */
    internal var commandBar: CommandBar.Attached? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)

        enableEdgeToEdge()

        setContent {
            MainView()
        }

        commandBar = CommandBar.attachIfSupported(this)
    }

    override fun onDestroy() {
        commandBar?.mapper?.close()
        commandBar = null
        super.onDestroy()
    }
}
