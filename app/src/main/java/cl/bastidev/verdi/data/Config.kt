package cl.bastidev.verdi.data

object Config {

    const val DEVICE_ID = "verdi-esp32-01"

    const val SERVER_BASE_URL = "https://signaltech.app/verdi/"

    const val POLL_MS = 3_000L

    const val MAX_BACKOFF_MS = 30_000L

    const val ESTADO_FRESCO_MS = 40_000L

    const val ORDEN_TIMEOUT_MS = 6_000L
}
