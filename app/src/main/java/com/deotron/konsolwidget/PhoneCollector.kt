package com.deotron.konsolwidget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.os.Process
import java.util.Calendar
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Konsol widget'ının gösterdiği durum (JSON olarak saklanır, widget süreç kapansa da son ölçümü çizebilsin).
 * Yalnızca widget'ın okuduğu alanlar; ölçümlerin kendisi Info'da.
 */
class PhoneCollector(private val ctx: Context) {
    // Ağ hızı iki ölçüm arasındaki farktan hesaplanır; ölçümler ayrı süreçlerde yapılabildiği için sayaçlar saklanır
    private val counters = ctx.getSharedPreferences("ag_sayaclari", Context.MODE_PRIVATE)

    fun collect(): JSONObject = JSONObject()
        .put("ts", System.currentTimeMillis() / 1000)
        .put("uptime_s", SystemClock.elapsedRealtime() / 1000)
        .put("model", Brag.marketName(ctx))
        .put("os_version", "Android ${Build.VERSION.RELEASE}")
        .put("ram", ram())
        .orNull("battery", battery())
        .orNull("thermal_status", thermalStatus())
        .put("disks", JSONArray().put(storage()))
        .put("net", network())
        .put("apps", topApps())

    /** Bugün en çok kullanılan 5 uygulama (ekran süresi). "Kullanım erişimi" izni yoksa boş. */
    private fun topApps(): JSONArray {
        val out = JSONArray()
        if (!hasUsageAccess(ctx)) return out
        val usage = ctx.getSystemService(UsageStatsManager::class.java)
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val pm = ctx.packageManager
        usage.queryAndAggregateUsageStats(startOfDay, System.currentTimeMillis()).values
            .filter { it.totalTimeInForeground >= 60_000 && it.packageName != ctx.packageName }
            .sortedByDescending { it.totalTimeInForeground }
            .take(5)
            .forEach { stat ->
                val name = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(stat.packageName, 0)).toString()
                }.getOrDefault(stat.packageName)
                out.put(JSONObject().put("name", name).put("minutes", stat.totalTimeInForeground / 60_000))
            }
        return out
    }

    private fun ram(): JSONObject {
        val m = Info.memory(ctx)
        val used = m.total - m.available
        return JSONObject()
            .put("percent", round1(used * 100.0 / m.total))
            .put("used_mb", used / MB)
            .put("total_mb", m.total / MB)
    }

    private fun storage(): JSONObject {
        val s = Info.storageStats()
        return JSONObject()
            .put("total_gb", round1(s.total / 1e9))
            .put("percent", round1((s.total - s.available) * 100.0 / s.total))
    }

    private fun battery(): JSONObject? {
        val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        if (!intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) return null
        val b = Info.battery(ctx) ?: return null
        // Info.battery durumu ekrana yazılacak dilde verir; widget kodla çevirir
        val status = when (intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "not_charging"
            else -> "unknown"
        }
        val timeLeft = if (status == "charging" && Build.VERSION.SDK_INT >= 28) {
            ctx.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining().takeIf { it > 0 }?.let { it / 60_000 }
        } else null
        return JSONObject()
            .orNull("percent", b.percent.takeIf { it >= 0 })
            .put("status", status)
            .orNull("power_w", b.powerW?.let(::round1))
            .orNull("time_left_min", timeLeft)
            .orNull("temp_c", b.tempC)
    }

    private fun thermalStatus(): String? {
        if (Build.VERSION.SDK_INT < 29) return null
        val names = listOf("none", "light", "moderate", "severe", "critical", "emergency", "shutdown")
        return names.getOrNull(ctx.getSystemService(PowerManager::class.java).currentThermalStatus)
    }

    private fun network(): JSONObject {
        val now = SystemClock.elapsedRealtime()
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val prevTime = counters.getLong("time", 0)
        // Telefon yeniden başladıysa (zaman geriye gittiyse) ya da ilk ölçümse hız hesaplanmaz
        val valid = prevTime in 1 until now
        val seconds = ((now - prevTime) / 1000.0).coerceAtLeast(0.001)
        val down = if (valid) (rx - counters.getLong("rx", rx)).coerceAtLeast(0) * 8 / 1000.0 / seconds else 0.0
        val up = if (valid) (tx - counters.getLong("tx", tx)).coerceAtLeast(0) * 8 / 1000.0 / seconds else 0.0
        counters.edit().putLong("rx", rx).putLong("tx", tx).putLong("time", now).apply()

        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val ifaces = JSONArray()
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) ifaces.put(wifi())
        mobile()?.let { ifaces.put(it) } // Wi-Fi'dayken de şebeke sinyali bilinsin

        return JSONObject()
            .put("down_kbps", round1(down))
            .put("up_kbps", round1(up))
            .put("vpn", caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true)
            .put("ifaces", ifaces)
    }

    @Suppress("DEPRECATION") // connectionInfo hâlâ sinyal için en basit yol
    private fun wifi(): JSONObject {
        val rssi = ctx.applicationContext.getSystemService(WifiManager::class.java).connectionInfo?.rssi?.takeIf { it in -126..-1 }
        return JSONObject().put("kind", "wifi").orNull("signal_dbm", rssi)
    }

    private fun mobile(): JSONObject? {
        val tm = ctx.getSystemService(TelephonyManager::class.java) ?: return null
        if (tm.simState != TelephonyManager.SIM_STATE_READY) return null
        val dbm = if (Build.VERSION.SDK_INT >= 28) {
            tm.signalStrength?.cellSignalStrengths?.firstOrNull()?.dbm?.takeIf { it in -150..-20 }
        } else null
        return JSONObject()
            .put("kind", "mobile")
            .orNull("signal_dbm", dbm)
            .orNull("operator", tm.networkOperatorName?.takeIf { it.isNotBlank() })
    }

    private companion object {
        const val MB = 1024 * 1024
    }
}

/** 0/0 (ör. toplam okunamadı) NaN verir ve roundToInt çöker; o durumda 0. */
fun round1(x: Double): Double = if (x.isNaN()) 0.0 else (x * 10).roundToInt() / 10.0

/** Değer null ise JSON'a null yazar (put(null) anahtarı siler). */
fun JSONObject.orNull(key: String, value: Any?): JSONObject = put(key, value ?: JSONObject.NULL)

fun hasUsageAccess(ctx: Context): Boolean {
    val ops = ctx.getSystemService(AppOpsManager::class.java)
    @Suppress("DEPRECATION")
    val mode = if (Build.VERSION.SDK_INT >= 29) {
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
    } else {
        ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
    }
    return mode == AppOpsManager.MODE_ALLOWED
}
