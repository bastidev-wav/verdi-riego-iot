package cl.bastidev.verdi

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import cl.bastidev.verdi.data.Lectura
import cl.bastidev.verdi.data.Repo
import cl.bastidev.verdi.data.RiegoItem
import cl.bastidev.verdi.data.SessionPrefs
import cl.bastidev.verdi.databinding.ActivityHistoryBinding
import cl.bastidev.verdi.util.padBottomForNavBar
import cl.bastidev.verdi.util.padTopForStatusBar
import cl.bastidev.verdi.util.setStatusBarIconsDark
import cl.bastidev.verdi.databinding.ItemRiegoBinding
import cl.bastidev.verdi.util.setupBottomNav
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class HistoryActivity : AppCompatActivity() {
    private lateinit var binding: ActivityHistoryBinding
    private val adapter = RiegoAdapter()
    private var job: Job? = null
    private var hours = 24

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setStatusBarIconsDark(false)
        binding.header.padTopForStatusBar()
        binding.bottomNav.padBottomForNavBar()
        setupBottomNav(binding.bottomNav, R.id.nav_historial)

        binding.rvRiegos.layoutManager = LinearLayoutManager(this)
        binding.rvRiegos.adapter = adapter
        binding.chipRange.setOnCheckedStateChangeListener { _, checkedIds ->
            hours = if (checkedIds.contains(R.id.chip7d)) 24 * 7 else 24
            lifecycleScope.launch { cargar() }
        }
    }

    override fun onStart() {
        super.onStart()
        job = lifecycleScope.launch {
            while (isActive) {
                cargar()
                delay(15_000)
            }
        }
    }

    override fun onStop() {
        job?.cancel()
        job = null
        super.onStop()
    }

    private suspend fun cargar() {
        val since = System.currentTimeMillis() - hours * 3_600_000L
        drawChart(Repo.getLecturas(since), since)
        val riegos = Repo.getRiegos()
        adapter.submit(riegos)
        binding.tvEmpty.visibility = if (riegos.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun drawChart(list: List<Lectura>, since: Long) {
        val buckets = 12
        val span = (System.currentTimeMillis() - since).toDouble() / buckets
        val sums = DoubleArray(buckets)
        val counts = IntArray(buckets)
        list.forEach {
            val i = ((it.medidoEn - since) / span).toInt().coerceIn(0, buckets - 1)
            sums[i] += it.humedadSuelo.toDouble()
            counts[i]++
        }
        val values = List(buckets) { i -> if (counts[i] == 0) null else (sums[i] / counts[i]).toFloat() }
        binding.chart.setData(values, SessionPrefs(this).umbral.toFloat())

        val format = SimpleDateFormat(if (hours <= 24) "HH:mm" else "dd MMM", Locale("es", "CL"))
        binding.tvChartStart.text = format.format(Date(since))
        binding.tvChartEnd.text = format.format(Date())
    }
}

private class RiegoAdapter : RecyclerView.Adapter<RiegoAdapter.Holder>() {
    private var items: List<RiegoItem> = emptyList()
    private val localeCl = Locale("es", "CL")
    private val horaFmt = SimpleDateFormat("HH:mm", localeCl)
    private val fechaFmt = SimpleDateFormat("dd MMM · HH:mm", localeCl)

    private fun fechaTexto(ts: Long): String {
        val ahora = Calendar.getInstance()
        val fecha = Calendar.getInstance().apply { timeInMillis = ts }
        val mismoAnio = ahora.get(Calendar.YEAR) == fecha.get(Calendar.YEAR)
        val dHoy = ahora.get(Calendar.DAY_OF_YEAR)
        val dFecha = fecha.get(Calendar.DAY_OF_YEAR)
        return when {
            mismoAnio && dFecha == dHoy -> "Hoy ${horaFmt.format(Date(ts))}"
            mismoAnio && dFecha == dHoy - 1 -> "Ayer ${horaFmt.format(Date(ts))}"
            else -> fechaFmt.format(Date(ts))
        }
    }

    fun submit(list: List<RiegoItem>) {
        items = list
        notifyDataSetChanged()
    }

    class Holder(val b: ItemRiegoBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemRiegoBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val r = items[position]
        holder.b.tvFecha.text = fechaTexto(r.regadoEn)
        holder.b.tvDetalle.text = "${r.modo.replaceFirstChar { it.uppercase() }} · ${r.duracionS} s"
        holder.b.tvCambio.text = "${r.humAntes}% → ${r.humDespues}%"
    }
}
