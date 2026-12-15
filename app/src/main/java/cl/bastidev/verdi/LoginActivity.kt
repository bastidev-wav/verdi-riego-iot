package cl.bastidev.verdi

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import cl.bastidev.verdi.data.Repo
import cl.bastidev.verdi.data.SessionPrefs
import cl.bastidev.verdi.databinding.ActivityLoginBinding
import cl.bastidev.verdi.util.padBottomForNavBar
import cl.bastidev.verdi.util.padTopForStatusBar
import cl.bastidev.verdi.util.setStatusBarIconsDark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import retrofit2.HttpException

class LoginActivity : AppCompatActivity() {
    private lateinit var binding: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setStatusBarIconsDark(true)
        binding.content.padTopForStatusBar()
        binding.content.padBottomForNavBar()

        binding.btnSubmit.setOnClickListener { submit() }
    }

    private fun submit() {
        val email = binding.etEmail.text.toString().trim()
        val password = binding.etPassword.text.toString()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError("Escribe un correo válido")
            return
        }
        if (password.isEmpty()) {
            showError("Escribe tu contraseña")
            return
        }
        showError(null)
        setLoading(true)
        lifecycleScope.launch {
            try {
                val resp = Repo.login(email, password)
                if (!resp.ok || resp.token.isNullOrBlank()) {
                    showError(resp.error?.let { "No se pudo entrar: $it" } ?: "Correo o contraseña incorrectos")
                    return@launch
                }
                val prefs = SessionPrefs(this@LoginActivity)
                prefs.token = resp.token
                prefs.correo = resp.correo ?: email
                prefs.role = resp.rol ?: "admin"
                startActivity(
                    Intent(this@LoginActivity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {

                showError(
                    if (e.code() == 401) "Correo o contraseña incorrectos"
                    else "No se pudo entrar (error ${e.code()} del servidor)"
                )
            } catch (e: Exception) {
                showError("Sin conexión con el servidor")
            } finally {
                setLoading(false)
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progress.visibility = if (loading) View.VISIBLE else View.INVISIBLE
        binding.btnSubmit.isEnabled = !loading
    }

    private fun showError(text: String?) {
        binding.tvError.text = text
        binding.tvError.visibility = if (text == null) View.GONE else View.VISIBLE
    }
}
