package cl.bastidev.verdi.data

import android.content.Context

class SessionPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("verdi_session", Context.MODE_PRIVATE)

    var token: String?
        get() = prefs.getString("token", null)
        set(v) = prefs.edit().putString("token", v).apply()

    var correo: String
        get() = prefs.getString("correo", "") ?: ""
        set(v) = prefs.edit().putString("correo", v).apply()

    var role: String
        get() = prefs.getString("role", "visor") ?: "visor"
        set(v) = prefs.edit().putString("role", v).apply()

    val isAdmin: Boolean get() = role == "admin"

    var umbral: Int
        get() = prefs.getInt("umbral", 35)
        set(v) = prefs.edit().putInt("umbral", v).apply()

    var duracion: Int
        get() = prefs.getInt("duracion", 8)
        set(v) = prefs.edit().putInt("duracion", v).apply()

    var alarma: Boolean
        get() = prefs.getBoolean("alarma", true)
        set(v) = prefs.edit().putBoolean("alarma", v).apply()

    var notifRiego: Boolean
        get() = prefs.getBoolean("notif_riego", true)
        set(v) = prefs.edit().putBoolean("notif_riego", v).apply()

    var notifDesconexion: Boolean
        get() = prefs.getBoolean("notif_desc", true)
        set(v) = prefs.edit().putBoolean("notif_desc", v).apply()

    var lastRiegoId: Int
        get() = prefs.getInt("last_riego_id", 0)
        set(v) = prefs.edit().putInt("last_riego_id", v).apply()

    var disconnectNotified: Boolean
        get() = prefs.getBoolean("disc_notified", false)
        set(v) = prefs.edit().putBoolean("disc_notified", v).apply()

    fun clear() {
        prefs.edit().clear().apply()
    }
}
