package cl.bastidev.verdi.data

object Repo {

    suspend fun login(correo: String, clave: String): LoginResp =
        ApiClient.api.login(body = LoginReq(correo, clave))

    suspend fun getEstado(): EstadoNube? = try {
        ApiClient.api.estado().estado?.toEstado()
    } catch (e: Exception) {
        null
    }

    suspend fun getLecturas(sinceMillis: Long): List<Lectura> = try {
        ApiClient.api.lecturas(desde = sinceMillis / 1000).lecturas.map {
            Lectura(it.humedadSuelo, it.temperatura, it.humedadAire, it.medidoEn * 1000)
        }
    } catch (e: Exception) {
        emptyList()
    }

    suspend fun getRiegos(): List<RiegoItem> = try {
        ApiClient.api.riegos().riegos.map {
            RiegoItem(it.modo, it.duracionS, it.humAntes, it.humDespues, it.regadoEn * 1000)
        }
    } catch (e: Exception) {
        emptyList()
    }

    suspend fun sendComando(datos: Map<String, Any?>): Boolean = try {
        ApiClient.api.comando(body = datos).ok
    } catch (e: Exception) {
        false
    }

    private fun EstadoDto.toEstado() = EstadoNube(
        status = EspStatus(
            deviceId = deviceId,
            humedadSuelo = humedadSuelo,
            temperatura = temperatura,
            humedadAire = humedadAire,
            bomba = bomba,
            restanteS = restanteS,
            modo = modo,
            umbral = umbral,
            duracion = duracion,
            sensorOk = sensorOk,
            tempOk = tempOk,
            modoSensor = modoSensor
        ),
        alarma = alarma,
        actualizadoEn = actualizadoEn * 1000
    )
}
