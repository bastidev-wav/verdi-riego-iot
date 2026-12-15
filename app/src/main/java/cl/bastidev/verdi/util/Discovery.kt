package cl.bastidev.verdi.util

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@Suppress("DEPRECATION")
class Discovery(
    context: Context,
    private val onFound: (name: String, ip: String) -> Unit,
    private val onFinished: () -> Unit
) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val main = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    private val reported = AtomicBoolean(false)
    private var mdnsOn = false

    private val http = OkHttpClient.Builder()
        .connectTimeout(600, TimeUnit.MILLISECONDS)
        .readTimeout(900, TimeUnit.MILLISECONDS)
        .build()

    fun start(timeoutMs: Long = 8_000) {
        if (!running.compareAndSet(false, true)) return
        startMdns()
        scanSubnet()
        main.postDelayed({ stop() }, timeoutMs)
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        if (mdnsOn) {
            mdnsOn = false
            try {
                nsd.stopServiceDiscovery(listener)
            } catch (e: Exception) {

            }
        }
        main.post { onFinished() }
    }

    private fun report(name: String, ip: String) {
        if (reported.compareAndSet(false, true)) {
            main.post { onFound(name.ifBlank { "Verdi-ESP32" }, ip) }
            stop()
        }
    }

    private val resolveListener = object : NsdManager.ResolveListener {
        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
            val ip = serviceInfo.host?.hostAddress ?: return
            report(serviceInfo.serviceName, ip)
        }
    }

    private val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {}
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {

            if (serviceInfo.serviceName.contains("verdi", ignoreCase = true)) {
                try {
                    nsd.resolveService(serviceInfo, resolveListener)
                } catch (e: Exception) {

                }
            }
        }
        override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
        override fun onDiscoveryStopped(serviceType: String) {}
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            mdnsOn = false
        }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
    }

    private fun startMdns() {
        try {
            nsd.discoverServices("_http._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
            mdnsOn = true
        } catch (e: Exception) {
            mdnsOn = false
        }
    }

    private fun scanSubnet() {
        val base = subnetBase() ?: return
        for (i in 1..254) {
            if (!running.get() || reported.get()) return
            val ip = "$base$i"
            val req = Request.Builder().url("http://$ip/ping").get().build()
            http.newCall(req).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {}
                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val body = it.body?.string() ?: return
                        if (!it.isSuccessful) return
                        try {
                            val j = JSONObject(body)
                            val dev = j.optString("deviceId")
                            if (dev.isNotEmpty()) report(j.optString("nombre"), ip)
                        } catch (e: Exception) {

                        }
                    }
                }
            })
        }
    }

    private fun subnetBase(): String? {
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in nif.inetAddresses) {
                    if (addr is Inet4Address && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val dot = ip.lastIndexOf('.')
                        if (dot > 0) return ip.substring(0, dot + 1)
                    }
                }
            }
        } catch (e: Exception) {

        }
        return null
    }
}
