package cl.bastidev.verdi

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import cl.bastidev.verdi.data.EspConfig
import cl.bastidev.verdi.data.EspGateway
import cl.bastidev.verdi.data.Repo
import cl.bastidev.verdi.data.SecureStore
import cl.bastidev.verdi.data.SessionPrefs
import cl.bastidev.verdi.databinding.ActivitySettingsBinding
import cl.bastidev.verdi.util.padBottomForNavBar
import cl.bastidev.verdi.util.padTopForStatusBar
import cl.bastidev.verdi.util.setStatusBarIconsDark
import cl.bastidev.verdi.util.setupBottomNav
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import retrofit2.HttpException

class SettingsActivity : AppCompatActivity() {
    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: SessionPrefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setStatusBarIconsDark(false)
        binding.header.padTopForStatusBar()
        binding.bottomNav.padBottomForNavBar()
        setupBottomNav(binding.bottomNav, R.id.nav_ajustes)
        prefs = SessionPrefs(this)

        val isAdmin = prefs.isAdmin
        binding.slUmbral.value = prefs.umbral.toFloat().coerceIn(5f, 90f)
        binding.slDuracion.value = prefs.duracion.toFloat().coerceIn(1f, 30f)
        binding.swAlarma.isChecked = prefs.alarma
        binding.swNotifRiego.isChecked = prefs.notifRiego
        binding.swNotifDesc.isChecked = prefs.notifDesconexion
        updateLabels()

        binding.slUmbral.addOnChangeListener { _, _, _ -> updateLabels() }
        binding.slDuracion.addOnChangeListener { _, _, _ -> updateLabels() }
        binding.swNotifRiego.setOnCheckedChangeListener { _, on -> prefs.notifRiego = on }
        binding.swNotifDesc.setOnCheckedChangeListener { _, on -> prefs.notifDesconexion = on }

        binding.slUmbral.isEnabled = isAdmin
        binding.slDuracion.isEnabled = isAdmin
        binding.swAlarma.isEnabled = isAdmin
        binding.btnSave.isEnabled = isAdmin
        binding.btnChangeDevice.isEnabled = isAdmin

        binding.tvEmail.text = prefs.correo.ifBlank { "Sin correo" }
        binding.tvRol.text = if (isAdmin) "Rol: Administrador" else "Rol: Visor"
        binding.tvDevice.text = if (isAdmin) (SecureStore(this).espIp ?: "Sin vincular (usa internet)") else "No aplica al Visor"

        binding.btnSave.setOnClickListener { save() }
        binding.btnChangeDevice.setOnClickListener {
            startActivity(Intent(this, ConnectActivity::class.java))
        }
        binding.btnLogout.setOnClickListener { logout() }

        if (isAdmin) loadFromDevice()
    }

    private fun updateLabels() {
        binding.tvUmbralVal.text = "${binding.slUmbral.value.toInt()}%"
        binding.tvDuracionVal.text = "${binding.slDuracion.value.toInt()} s"
    }

    private fun loadFromDevice() {
        lifecycleScope.launch {
            try {
                val cfg = EspGateway.call(this@SettingsActivity) { getConfig() }
                binding.slUmbral.value = cfg.umbral.toFloat().coerceIn(5f, 90f)
                binding.slDuracion.value = cfg.duracion.toFloat().coerceIn(1f, 30f)
                binding.swAlarma.isChecked = cfg.alarma
                prefs.umbral = cfg.umbral
                prefs.duracion = cfg.duracion
                prefs.alarma = cfg.alarma
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {

                val estado = Repo.getEstado() ?: return@launch
                binding.slUmbral.value = estado.status.umbral.toFloat().coerceIn(5f, 90f)
                binding.slDuracion.value = estado.status.duracion.toFloat().coerceIn(1f, 30f)
                binding.swAlarma.isChecked = estado.alarma
                prefs.umbral = estado.status.umbral
                prefs.duracion = estado.status.duracion
                prefs.alarma = estado.alarma
            }
        }
    }

    private fun save() {
        val config = EspConfig(
            umbral = binding.slUmbral.value.toInt(),
            duracion = binding.slDuracion.value.toInt(),
            alarma = binding.swAlarma.isChecked
        )
        binding.btnSave.isEnabled = false
        lifecycleScope.launch {
            try {
                val mensaje = guardar(config)
                prefs.umbral = config.umbral
                prefs.duracion = config.duracion
                prefs.alarma = config.alarma
                Snackbar.make(binding.root, mensaje, Snackbar.LENGTH_LONG).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                Snackbar.make(binding.root, "El ESP32 rechazó la configuración (error ${e.code()})", Snackbar.LENGTH_LONG).show()
            } catch (e: Exception) {
                Snackbar.make(binding.root, "No se pudo enviar la configuración", Snackbar.LENGTH_LONG).show()
            } finally {
                binding.btnSave.isEnabled = true
            }
        }
    }

    private suspend fun guardar(config: EspConfig): String {
        if (SecureStore(this).espIp != null) {
            try {
                EspGateway.call(this) { setConfig(config) }
                return "Configuración guardada en el dispositivo"
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                throw e
            } catch (e: Exception) {

            }
        }
        val confirmada = Repo.sendComando(
            mapOf(
                "tipo" to "config",
                "umbral" to config.umbral,
                "duracion" to config.duracion,
                "alarma" to config.alarma
            )
        )
        return if (confirmada) "Configuración enviada por internet: el ESP32 la aplica en unos segundos"
        else "No se pudo enviar la configuración: sin conexión con el servidor. Inténtalo de nuevo"
    }

    private fun logout() {
        StatusWorker.cancel(this)
        SecureStore(this).clearAll()
        prefs.clear()
        EspGateway.reset()
        startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
