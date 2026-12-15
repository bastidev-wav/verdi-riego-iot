package cl.bastidev.verdi.data

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okio.Buffer
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

class NotLinkedException : Exception("Dispositivo no vinculado")

interface EspApi {
    @GET("ping") suspend fun ping(): EspPing
    @GET("status") suspend fun status(): EspStatus
    @POST("pump") suspend fun pump(@Body body: PumpRequest): Ack
    @POST("mode") suspend fun mode(@Body body: ModeRequest): Ack
    @GET("config") suspend fun getConfig(): EspConfig
    @POST("config") suspend fun setConfig(@Body body: EspConfig): Ack
    @GET("history") suspend fun history(): List<EspRiego>
}

class SignInterceptor(private val key: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val buffer = Buffer()
        request.body?.writeTo(buffer)
        val body = buffer.readUtf8()
        val nonce = Nonce.next()
        val signature = Signer.sign(key, request.method, request.url.encodedPath, nonce, body)
        val signed = request.newBuilder()
            .header("X-Nonce", nonce.toString())
            .header("X-Sig", signature)
            .build()
        return chain.proceed(signed)
    }
}

object EspClient {
    fun create(ip: String, key: String): EspApi {
        val http = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .addInterceptor(SignInterceptor(key))
            .build()
        return Retrofit.Builder()
            .baseUrl("http://$ip/")
            .client(http)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(EspApi::class.java)
    }
}

object EspGateway {
    private val mutex = Mutex()
    private var cachedKey: String? = null
    private var cachedApi: EspApi? = null

    suspend fun <T> call(context: Context, block: suspend EspApi.() -> T): T {
        val store = SecureStore(context.applicationContext)
        val ip = store.espIp ?: throw NotLinkedException()
        val key = store.espKey ?: throw NotLinkedException()
        return mutex.withLock {
            val id = "$ip|$key"
            if (cachedKey != id || cachedApi == null) {
                cachedApi = EspClient.create(ip, key)
                cachedKey = id
            }
            cachedApi!!.block()
        }
    }

    fun reset() {
        cachedKey = null
        cachedApi = null
    }
}
