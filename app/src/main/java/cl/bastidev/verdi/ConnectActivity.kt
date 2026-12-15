package cl.bastidev.verdi

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import cl.bastidev.verdi.data.EspClient
import cl.bastidev.verdi.data.EspGateway
import cl.bastidev.verdi.data.SecureStore
import cl.bastidev.verdi.databinding.ActivityConnectBinding
import cl.bastidev.verdi.util.Discovery
import cl.bastidev.verdi.util.padBottomForNavBar
import cl.bastidev.verdi.util.padTopForStatusBar
import cl.bastidev.verdi.util.setStatusBarIconsDark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import retrofit2.HttpException

class ConnectActivity : AppCompatActivity() {
    private lateinit var binding: ActivityConnectBinding
    private var discovery: Discovery? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { goToPanel() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityConnectBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setStatusBarIconsDark(true)
        binding.content.padTopForStatusBar()
        binding.content.padBottomForNavBar()

        binding.btnSearch.setOnClickListener { search() }
        binding.btnConnect.setOnClickListener { connect() }
        binding.btnSkip.setOnClickListener { goToPanel() }
        binding.cardFound.setOnClickListener { binding.etIp.setText(binding.tvFoundIp.text) }
    }

    override fun onStop() {
        discovery?.stop()
        super.onStop()
    }

    private fun search() {
        if (!onWifi()) {
            showStatus("Conéctate a la red WiFi del ESP32 y vuelve a intentar")
            return
        }
        showStatus(null)
        binding.btnSearch.isEnabled = false
        binding.btnSearch.text = "Buscando…"
        discovery = Discovery(
            this,
            onFound = { name, ip ->
                binding.tvFoundName.text = name
                binding.tvFoundIp.text = ip
                binding.cardFound.visibility = View.VISIBLE
                binding.etIp.setText(ip)
            },
            onFinished = {
                binding.btnSearch.isEnabled = true
                binding.btnSearch.text = "Buscar dispositivo"
                if (binding.cardFound.visibility != View.VISIBLE) {
                    showStatus("No se encontró el dispositivo. Escribe la IP que muestra la pantalla OLED.")
                }
            }
        ).also { it.start() }
    }

    private fun connect() {
        val ip = binding.etIp.text.toString().trim()
        val key = binding.etKey.text.toString().trim()
        if (!Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(ip)) {
            showStatus("Escribe una dirección IP válida, por ejemplo 192.168.1.45")
            return
        }
        if (key.length < 8) {
            showStatus("La clave del dispositivo debe tener al menos 8 caracteres")
            return
        }
        if (!onWifi()) {
            showStatus("Conéctate a la misma red WiFi que el ESP32")
            return
        }
        showStatus(null)
        setLoading(true)
        lifecycleScope.launch {
            try {
                val api = EspClient.create(ip, key)
                api.ping()
                api.status()
                val store = SecureStore(this@ConnectActivity)
                store.espIp = ip
                store.espKey = key
                EspGateway.reset()
                askNotificationsThenContinue()
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                val motivo = try {
                    org.json.JSONObject(e.response()?.errorBody()?.string().orEmpty()).optString("error")
                } catch (ex: Exception) {
                    ""
                }
                showStatus(
                    when {
                        e.code() == 401 && motivo.contains("nonce") ->
                            "Sincronización rechazada (nonce). En el monitor serie del ESP32 escribe RESETNONCE y reintenta."
                        e.code() == 401 -> "Clave incorrecta"
                        else -> "El dispositivo respondió con error ${e.code()}" +
                            if (motivo.isNotBlank()) " ($motivo)" else ""
                    }
                )
            } catch (e: Exception) {
                showStatus("No se pudo conectar con el ESP32. Revisa la IP y la red WiFi.")
            } finally {
                setLoading(false)
            }
        }
    }

    private fun askNotificationsThenContinue() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            AlertDialog.Builder(this)
                .setTitle("Avisos de riego")
                .setMessage("Verdi te avisará cuando riegue tu planta o cuando pierda la conexión con el ESP32. ¿Permitir notificaciones?")
                .setPositiveButton("Permitir") { _, _ -> notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                .setNegativeButton("Ahora no") { _, _ -> goToPanel() }
                .setCancelable(false)
                .show()
        } else {
            goToPanel()
        }
    }

    private fun goToPanel() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun onWifi(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun setLoading(loading: Boolean) {
        binding.progress.visibility = if (loading) View.VISIBLE else View.INVISIBLE
        binding.btnConnect.isEnabled = !loading
    }

    private fun showStatus(text: String?) {
        binding.tvStatus.text = text
        binding.tvStatus.visibility = if (text == null) View.GONE else View.VISIBLE
    }
}
