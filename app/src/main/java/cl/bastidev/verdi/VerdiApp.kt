package cl.bastidev.verdi

import android.app.Application
import cl.bastidev.verdi.data.ApiClient
import cl.bastidev.verdi.util.Notifier

class VerdiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ApiClient.init(this)
        Notifier.createChannel(this)
    }
}
