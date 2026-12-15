package cl.bastidev.verdi

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.bastidev.verdi.data.Config
import cl.bastidev.verdi.data.EspApi
import cl.bastidev.verdi.data.EspGateway
import cl.bastidev.verdi.data.EspStatus
import cl.bastidev.verdi.data.EstadoNube
import cl.bastidev.verdi.data.ModeRequest
import cl.bastidev.verdi.data.PumpRequest
import cl.bastidev.verdi.data.Repo
import cl.bastidev.verdi.data.RiegoItem
import cl.bastidev.verdi.data.SecureStore
import cl.bastidev.verdi.data.SessionPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException

data class PanelState(
    val isAdmin: Boolean = false,
    val connected: Boolean = false,
    val reconnecting: Boolean = false,

    val viaCloud: Boolean = false,
    val status: EspStatus? = null,
    val lastRiego: String = "Último riego: —",
    val message: String? = null
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Application = app
    private val prefs = SessionPrefs(app)
    private val _state = MutableStateFlow(PanelState(isAdmin = prefs.isAdmin))
    val state: StateFlow<PanelState> = _state

    private var pollJob: Job? = null
    private var tickJob: Job? = null

    private var local: EspStatus? = null
    private var localOk = false
    private var cloud: EstadoNube? = null
    private var lastRiegoMs: Long? = null

    private val linked: Boolean get() = SecureStore(ctx).espIp != null

    fun start() {
        if (tickJob?.isActive == true) return

        tickJob = viewModelScope.launch {
            var n = 0
            while (isActive) {
                cloud = Repo.getEstado()
                if (n % 6 == 0) setLastRiego(Repo.getRiegos())
                publish()
                n++
                delay(5_000)
            }
        }
        if (prefs.isAdmin && linked) startLocalPolling()
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
        tickJob?.cancel()
        tickJob = null
        localOk = false
    }

    private fun startLocalPolling() {
        pollJob = viewModelScope.launch {
            var wait = Config.POLL_MS
            while (isActive) {
                try {
                    val status = EspGateway.call(ctx) { status() }
                    prefs.umbral = status.umbral
                    prefs.duracion = status.duracion
                    local = status
                    localOk = true
                    wait = Config.POLL_MS
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    localOk = false
                    wait = minOf(wait * 2, Config.MAX_BACKOFF_MS)
                }
                publish()
                delay(wait)
            }
        }
    }

    private fun publish() {
        val admin = prefs.isAdmin
        val nube = cloud?.takeIf { it.fresco() }
        val localStatus = local?.takeIf { localOk }
        val status = localStatus ?: nube?.status ?: (if (admin) local else null) ?: cloud?.status
        val connected = localStatus != null || nube != null
        _state.update {
            it.copy(
                isAdmin = admin,
                connected = connected,
                viaCloud = localStatus == null && nube != null,

                reconnecting = admin && !connected && linked,
                status = status
            )
        }
    }

    private fun setLastRiego(list: List<RiegoItem>) {
        lastRiegoMs = list.firstOrNull()?.regadoEn
        val ms = lastRiegoMs
        val text = if (ms == null) {
            "Último riego: —"
        } else {
            val minutes = ((System.currentTimeMillis() - ms) / 60_000).coerceAtLeast(0)
            val ago = when {
                minutes < 1 -> "hace menos de 1 min"
                minutes < 60 -> "hace $minutes min"
                minutes < 24 * 60 -> "hace ${minutes / 60} h"
                else -> "hace ${minutes / (24 * 60)} d"
            }
            "Último riego: $ago"
        }
        _state.update { it.copy(lastRiego = text) }
    }

    private suspend fun enviarOrden(
        okLocal: String,
        porRedLocal: suspend EspApi.() -> Unit,
        nube: Map<String, Any>
    ) {
        if (linked) {
            try {
                EspGateway.call(ctx) { porRedLocal() }
                _state.update { it.copy(message = okLocal) }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                val motivo = if (e.code() == 409) "ya está regando o el sensor no responde" else "error ${e.code()}"
                _state.update { it.copy(message = "El ESP32 rechazó la orden: $motivo") }
                return
            } catch (e: Exception) {

            }
        }
        val confirmada = try {
            Repo.sendComando(nube)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        _state.update {
            it.copy(
                message = if (confirmada) "Orden enviada por internet: el ESP32 la ejecuta en unos segundos"
                else "No se pudo enviar la orden: sin conexión con el servidor. Inténtalo de nuevo"
            )
        }
    }

    fun pumpNow() {
        if (!prefs.isAdmin) return
        viewModelScope.launch {
            val seconds = _state.value.status?.duracion ?: prefs.duracion
            enviarOrden(
                okLocal = "Riego iniciado: $seconds s",
                porRedLocal = { pump(PumpRequest(seconds)) },
                nube = mapOf("tipo" to "riego", "segundos" to seconds)
            )
        }
    }

    fun setAuto(auto: Boolean) {
        if (!prefs.isAdmin) return
        val modo = if (auto) "auto" else "manual"
        viewModelScope.launch {
            enviarOrden(
                okLocal = if (auto) "Modo automático" else "Modo manual",
                porRedLocal = { mode(ModeRequest(modo)) },
                nube = mapOf("tipo" to "modo", "modo" to modo)
            )
        }
    }

    fun messageShown() {
        _state.update { it.copy(message = null) }
    }

    override fun onCleared() {
        stop()
        super.onCleared()
    }
}
