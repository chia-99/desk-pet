package tw.deskpet

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** 天氣：用大概位置向 Open-Meteo（免費、不用金鑰）查目前天氣 */
object Weather {
    data class Now(val temp: Double, val code: Int) {
        val rain get() = code in 51..67 || code in 80..82 || code >= 95
        val snow get() = code in 71..77 || code in 85..86
        val hot get() = temp >= 30
        val cold get() = temp <= 14
        fun describe(): String {
            val sky = when {
                code == 0 -> "晴天 ☀️"
                code in 1..3 -> "多雲 ⛅"
                code in 45..48 -> "有霧 🌫️"
                code >= 95 -> "雷雨 ⛈️"
                rain -> "下雨 🌧️"
                snow -> "下雪 ❄️"
                else -> "陰天 ☁️"
            }
            val tip = when {
                rain -> "，出門記得帶傘！"
                hot -> "，好熱，多喝水～"
                cold -> "，有點冷，穿暖一點"
                else -> ""
            }
            return "現在 ${temp.roundToInt()}°C，$sky$tip"
        }
    }

    @Volatile var now: Now? = null
        private set
    @Volatile private var lastFetch = 0L
    private val io = Executors.newSingleThreadExecutor()

    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** 30 分鐘內查過就不再查 */
    fun refresh(ctx: Context, force: Boolean = false) {
        if (!hasPermission(ctx)) return
        if (!force && System.currentTimeMillis() - lastFetch < 30 * 60_000L) return
        lastFetch = System.currentTimeMillis()
        val lm = ctx.getSystemService(LocationManager::class.java)
        val last = runCatching {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
                .mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
        }.getOrNull()
        if (last != null) { io.execute { fetch(last) }; return }
        runCatching {
            val provider = if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) LocationManager.NETWORK_PROVIDER else LocationManager.GPS_PROVIDER
            LocationManagerCompat.getCurrentLocation(lm, provider, null as android.os.CancellationSignal?, io, androidx.core.util.Consumer<Location?> { loc -> if (loc != null) fetch(loc) })
        }
    }

    private fun fetch(loc: Location) {
        runCatching {
            val url = URL("https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code"
                .format(java.util.Locale.US, loc.latitude, loc.longitude))
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 10_000
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val cur = JSONObject(body).getJSONObject("current")
            now = Now(cur.getDouble("temperature_2m"), cur.getInt("weather_code"))
        }
    }
}
