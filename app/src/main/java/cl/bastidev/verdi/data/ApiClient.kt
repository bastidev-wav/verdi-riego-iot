package cl.bastidev.verdi.data

import android.content.Context
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class LoginReq(val correo: String, val clave: String)
data class LoginResp(
    val ok: Boolean = false,
    val token: String? = null,
    val correo: String? = null,
    val rol: String? = null,
    val error: String? = null
)

data class EstadoDto(
    val deviceId: String = "",
    val humedadSuelo: Int = 0,
    val temperatura: Float = 0f,
    val humedadAire: Float = 0f,
    val bomba: Boolean = false,
    val restanteS: Int = 0,
    val modo: String = "auto",
    val umbral: Int = 35,
    val duracion: Int = 8,
    val alarma: Boolean = true,
    val sensorOk: Boolean = true,
    val tempOk: Boolean = true,
    val modoSensor: String = "digital",
    val actualizadoEn: Long = 0
)
data class EstadoResp(val ok: Boolean = false, val estado: EstadoDto? = null)

data class LecturaDto(val humedadSuelo: Int = 0, val temperatura: Float = 0f, val humedadAire: Float = 0f, val medidoEn: Long = 0)
data class LecturasResp(val ok: Boolean = false, val lecturas: List<LecturaDto> = emptyList())

data class RiegoDto(val modo: String = "", val duracionS: Int = 0, val humAntes: Int = 0, val humDespues: Int = 0, val regadoEn: Long = 0)
data class RiegosResp(val ok: Boolean = false, val riegos: List<RiegoDto> = emptyList())

data class ComandoResp(val ok: Boolean = false, val id: Long = 0, val error: String? = null)

interface VerdiApi {
    @POST("api.php") suspend fun login(@Query("r") r: String = "login", @Body body: LoginReq): LoginResp
    @GET("api.php")  suspend fun estado(@Query("r") r: String = "estado"): EstadoResp
    @GET("api.php")  suspend fun lecturas(@Query("r") r: String = "lecturas", @Query("desde") desde: Long): LecturasResp
    @GET("api.php")  suspend fun riegos(@Query("r") r: String = "riegos"): RiegosResp
    @POST("api.php") suspend fun comando(@Query("r") r: String = "comandos", @Body body: Map<String, @JvmSuppressWildcards Any?>): ComandoResp
}

object ApiClient {
    @Volatile private var appContext: Context? = null
    fun init(ctx: Context) { appContext = ctx.applicationContext }

    val api: VerdiApi by lazy { build() }

    private fun build(): VerdiApi {
        val http = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .addInterceptor(Interceptor { chain ->
                val token = appContext?.let { SessionPrefs(it).token }
                val req = if (token.isNullOrBlank()) chain.request()
                else chain.request().newBuilder().header("Authorization", "Bearer $token").build()
                chain.proceed(req)
            })
            .build()
        return Retrofit.Builder()
            .baseUrl(Config.SERVER_BASE_URL)
            .client(http)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(VerdiApi::class.java)
    }
}
