package cl.bastidev.verdi.util

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import cl.bastidev.verdi.HistoryActivity
import cl.bastidev.verdi.MainActivity
import cl.bastidev.verdi.R
import cl.bastidev.verdi.SettingsActivity

fun AppCompatActivity.setupBottomNav(nav: BottomNavigationView, selected: Int) {
    nav.selectedItemId = selected
    nav.setOnItemSelectedListener { item ->
        if (item.itemId == selected) return@setOnItemSelectedListener true
        when (item.itemId) {
            R.id.nav_panel -> finish()
            R.id.nav_historial -> {
                startActivity(Intent(this, HistoryActivity::class.java))
                if (this !is MainActivity) finish()
            }
            R.id.nav_ajustes -> {
                startActivity(Intent(this, SettingsActivity::class.java))
                if (this !is MainActivity) finish()
            }
        }
        true
    }
}
