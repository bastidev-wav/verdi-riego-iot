package cl.bastidev.verdi

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import cl.bastidev.verdi.data.SessionPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        lifecycleScope.launch {
            delay(1_200)
            val prefs = SessionPrefs(this@SplashActivity)
            val target = if (prefs.token.isNullOrBlank()) LoginActivity::class.java else MainActivity::class.java
            startActivity(Intent(this@SplashActivity, target))
            finish()
        }
    }
}
