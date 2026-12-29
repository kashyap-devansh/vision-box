package io.github.kashyapdevansh.swapnaut

import android.app.Activity
import android.app.AlertDialog
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.TextView

/** The start screen: full screen, landscape, the screen stays on. */
class MainActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.main)
        findViewById<TextView>(R.id.version).text = version()
        findViewById<View>(R.id.about).setOnClickListener { about() }
    }

    // The bars come back after a dialog, a call or a swipe: hide them again each time we get the focus.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun hideBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.run {
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    private fun version() = getString(R.string.version, BuildConfig.VERSION_NAME, BuildConfig.COMMIT)

    private fun about() {
        val credits = assets.open("CREDITS.md").bufferedReader().use { it.readText() }
        AlertDialog.Builder(this)
            .setTitle(R.string.about)
            .setMessage(version() + "\n\n" + credits)
            .setPositiveButton(R.string.close, null)
            .show()
    }
}
