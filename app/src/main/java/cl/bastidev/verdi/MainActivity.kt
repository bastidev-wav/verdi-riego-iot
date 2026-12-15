package cl.bastidev.verdi

import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import cl.bastidev.verdi.databinding.ActivityMainBinding
import cl.bastidev.verdi.util.padBottomForNavBar
import cl.bastidev.verdi.util.padTopForStatusBar
import cl.bastidev.verdi.util.setStatusBarIconsDark
import cl.bastidev.verdi.util.setupBottomNav
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val vm: MainViewModel by viewModels()
    private var updatingToggle = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setStatusBarIconsDark(false)
        binding.header.padTopForStatusBar()
        binding.bottomNav.padBottomForNavBar()
        setupBottomNav(binding.bottomNav, R.id.nav_panel)

        val isAdmin = vm.state.value.isAdmin
        binding.btnRegar.isEnabled = isAdmin
        binding.btnAuto.isEnabled = isAdmin
        binding.btnManual.isEnabled = isAdmin
        if (!isAdmin) {
            binding.btnRegar.text = "Solo lectura"
        } else {
            StatusWorker.schedule(this)
        }

        binding.btnRegar.setOnClickListener { vm.pumpNow() }
        binding.toggleMode.addOnButtonCheckedListener { _, id, checked ->
            if (checked && !updatingToggle) vm.setAuto(id == R.id.btnAuto)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.state.collect { render(it) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.start()
    }

    override fun onStop() {
        vm.stop()
        super.onStop()
    }

    private fun render(s: PanelState) {
        val st = s.status
        binding.tvChipEsp.text = when {
            !s.isAdmin -> if (s.connected) "● En línea" else "○ Sin datos"
            s.connected && s.viaCloud -> "● En línea (internet)"
            s.connected -> "● Conectado (red local)"
            else -> "○ Sin conexión"
        }
        binding.tvBanner.visibility = if (s.reconnecting) View.VISIBLE else View.GONE

        if (st != null) {
            val h = st.humedadSuelo.coerceIn(0, 100)
            binding.gauge.setProgress(h)

            val digital = st.modoSensor == "digital"
            binding.tvHumedad.text = if (digital) (if (h < st.umbral) "Seca" else "Húmeda") else "$h%"
            binding.tvHumedad.textSize = if (digital) 22f else 30f
            binding.tvEstado.text = when {
                !st.sensorOk -> "Sensor desconectado"
                h < st.umbral -> "Seca"
                !st.tempOk -> "Temp. fuera de rango"
                else -> "Húmeda"
            }
            binding.tvUmbral.text = if (digital) "Umbral: perilla del sensor" else "Umbral de riego: ${st.umbral}%"
            binding.tvTemp.text = String.format("%.0f °C", st.temperatura)
            binding.tvAire.text = String.format("%.0f%%", st.humedadAire)

            if (s.isAdmin) {
                binding.tvPumpTitle.text = if (st.bomba) "Riego en curso…" else "Riego: detenido"
                binding.tvPumpSub.text = if (st.bomba) "Quedan ${st.restanteS} s" else "Esperando"
                updatingToggle = true
                binding.toggleMode.check(if (st.modo == "auto") R.id.btnAuto else R.id.btnManual)
                updatingToggle = false
            } else {
                binding.tvPumpTitle.text = "Control deshabilitado"
                binding.tvPumpSub.text = "Tu cuenta es de solo lectura"
            }
        }
        binding.tvUltimoRiego.text = s.lastRiego

        s.message?.let {
            Snackbar.make(binding.root, it, Snackbar.LENGTH_SHORT).show()
            vm.messageShown()
        }
    }
}
