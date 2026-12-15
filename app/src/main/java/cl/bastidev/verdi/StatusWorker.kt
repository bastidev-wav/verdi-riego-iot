package cl.bastidev.verdi

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cl.bastidev.verdi.data.EspGateway
import cl.bastidev.verdi.data.EspStatus
import cl.bastidev.verdi.data.Repo
import cl.bastidev.verdi.data.SessionPrefs
import cl.bastidev.verdi.util.Notifier
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class StatusWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val prefs = SessionPrefs(applicationContext)
        if (prefs.token.isNullOrBlank() || !prefs.isAdmin) return Result.success()

        val status: EspStatus? = try {
            EspGateway.call(applicationContext) { status() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {

            Repo.getEstado()?.takeIf { it.fresco() }?.status
        }

        if (status != null) {
            prefs.disconnectNotified = false
            if (status.bomba && prefs.notifRiego) {
                Notifier.show(
                    applicationContext, Notifier.ID_RIEGO,
                    "Regando tu planta", "Humedad del suelo: ${status.humedadSuelo}%"
                )
            }
        } else if (prefs.notifDesconexion && !prefs.disconnectNotified) {
            Notifier.show(
                applicationContext, Notifier.ID_DESCONEXION,
                "Sin conexión con el ESP32",
                "El sistema sigue regando solo con la última configuración."
            )
            prefs.disconnectNotified = true
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "verdi_status"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<StatusWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}
