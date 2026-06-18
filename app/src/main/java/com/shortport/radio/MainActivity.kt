package com.shortport.radio

import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.shortport.radio.ui.RadioScreen
import com.shortport.radio.ui.ShortportTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Process-scoped radio. The Portal recreates the Activity when it returns from
 * standby/launcher; a single long-lived engine means the UI rebinds to the live
 * state (no reset) and audio never doubles up (no second engine). Its scope is
 * NOT the Activity lifecycle, so streams survive recreation.
 */
object Radio {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @Volatile private var instance: KiwiRadioEngine? = null

    fun engine(context: Context): KiwiRadioEngine {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: KiwiRadioEngine(scope, PrefsSettingsStore(context)).also {
                instance = it
                android.util.Log.i("ShortportKiwi", "Radio.engine() NEW (cold start)")
                it.restoreOrConnectDefault()   // resume last receiver + tuning, else default
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // keep the Portal awake so it never drops to the launcher mid-listen
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        goImmersive()

        val engine = Radio.engine(applicationContext)   // singleton: same instance across recreation
        setContent {
            ShortportTheme { RadioScreen(engine) }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) goImmersive()   // the system re-shows bars on focus changes; re-hide
    }

    /** Truly full-screen: hide status/nav (and the Portal overlay strip); swipe from an edge reveals them transiently. */
    private fun goImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
    // no disconnect on destroy — the engine outlives the Activity by design
}
