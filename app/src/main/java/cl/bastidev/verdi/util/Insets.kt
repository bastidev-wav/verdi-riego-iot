package cl.bastidev.verdi.util

import android.app.Activity
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

fun View.padTopForStatusBar() {
    val base = paddingTop
    val baseMinHeight = minimumHeight
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
        v.updatePadding(top = base + top)
        v.minimumHeight = baseMinHeight + top
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

fun View.padBottomForNavBar() {
    val base = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
        v.updatePadding(bottom = base + bottom)
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

fun Activity.setStatusBarIconsDark(dark: Boolean) {
    WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = dark
}
