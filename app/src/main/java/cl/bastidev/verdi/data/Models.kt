package cl.bastidev.verdi.data

data class EspStatus(
    val deviceId: String = "",
    val humedadSuelo: Int = 0,
    val temperatura: Float = 0f,
    val humedadAire: Float = 0f,
    val bomba: Boolean = false,
    val restanteS: Int = 0,
    val modo: String = "auto",
    val umbral: Int = 35,
    val duracion: Int = 8,
    val sensorOk: Boolean = true,
    val tempOk: Boolean = true,
    val modoSensor: String = "analogico"
)

data class EspConfig(
    val umbral: Int = 35,
    val duracion: Int = 8,
    val alarma: Boolean = true
)

data class PumpRequest(val segundos: Int)

data class ModeRequest(val modo: String)

data class Ack(val ok: Boolean = true, val error: String? = null)

data class EspPing(val deviceId: String = "", val nombre: String = "")

data class EspRiego(
    val id: Int = 0,
    val modo: String = "",
    val duracionS: Int = 0,
    val humAntes: Int = 0,
    val humDespues: Int = 0,
    val haceS: Long = 0
)

data class EstadoNube(
    val status: EspStatus,
    val alarma: Boolean,
    val actualizadoEn: Long
) {

    fun fresco(): Boolean = System.currentTimeMillis() - actualizadoEn <= Config.ESTADO_FRESCO_MS
}

data class Lectura(
    val humedadSuelo: Int,
    val temperatura: Float,
    val humedadAire: Float,
    val medidoEn: Long
)

data class RiegoItem(
    val modo: String,
    val duracionS: Int,
    val humAntes: Int,
    val humDespues: Int,
    val regadoEn: Long
)
