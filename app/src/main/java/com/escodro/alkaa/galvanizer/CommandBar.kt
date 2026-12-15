package com.escodro.alkaa.galvanizer

import android.app.Activity
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import `in`.gauthama.galvanizer.android.GalvanizerBar
import `in`.gauthama.galvanizer.bar.Galvanizer as Bar
import `in`.gauthama.galvanizer.core.Galvanizer
import `in`.gauthama.galvanizer.slm.SlmConfig
import `in`.gauthama.galvanizer.slm.SlmMapper
import org.koin.mp.KoinPlatform
import java.io.Closeable
import java.io.File

/**
 * Attaches the Galvanizer command bar. It needs Android 8.0+, a 64-bit device and the model file
 * (not in the APK); without them nothing is attached and the app works as before.
 */
internal object CommandBar {

    private const val MODEL_FILE = "base100v2.gguf"

    /** Room for the bottom navigation, as in the Galvanizer docs' Alkaa values. */
    private const val BOTTOM_OFFSET_DP = 80

    /** The bar and its mapper; close [mapper] in `onDestroy`. */
    class Attached(val handle: GalvanizerBar.Handle, val mapper: Closeable)

    fun attachIfSupported(activity: Activity): Attached? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || Build.SUPPORTED_64_BIT_ABIS.isEmpty()) {
            return null
        }
        val model = File(activity.getExternalFilesDir("models"), MODEL_FILE)
        return if (model.isFile) attach(activity, model) else null
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun attach(activity: Activity, model: File): Attached {
        val koin = KoinPlatform.getKoin()
        val registry = alkaaCommands(
            addTask = koin.get(),
            alarmPermission = koin.get(),
            permissionController = koin.get(),
        )
        Galvanizer.checkAll(registry, mainThreadHandlers = true).forEach { finding ->
            Log.i("Galvanizer", "${finding.severity} ${finding.action}: ${finding.message}")
        }
        val mapper = SlmMapper(SlmConfig(model.path)).apply { bindToProcess() }
        val handle = GalvanizerBar.attach(
            activity,
            registry,
            mapper,
            options = Bar.Options(bottomOffsetDp = BOTTOM_OFFSET_DP),
        )
        return Attached(handle, mapper)
    }
}
