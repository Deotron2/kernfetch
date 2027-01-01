package com.deotron.konsolwidget

import androidx.compose.ui.semantics.Role
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sqrt

/** Telefonla övünülecek bilgiler: satış adı, işlemcinin satış adı, kutudaki RAM/depolama, ekran, kamera. */
object Brag {
    /** "POCO F9 Ultra" gibi satış adı. Model kodu (26077PC53G) yerine. */
    fun marketName(ctx: Context): String {
        val fromProp = listOf("ro.product.marketname", "ro.product.vendor.marketname", "ro.config.marketing_name")
            .firstNotNullOfOrNull { prop(it) }
        // Kullanıcının ayarlarda gördüğü cihaz adı; çoğu üreticide satış adıdır
        val deviceName = runCatching { Settings.Global.getString(ctx.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
        val name = fromProp ?: deviceName?.takeIf { it.isNotBlank() && it != Build.MODEL } ?: Build.MODEL
        val brand = Build.BRAND.replaceFirstChar { it.uppercase() }
        return if (name.startsWith(brand, ignoreCase = true)) name else "$brand $name"
    }

    /** Sistem özelliği (getprop); okunamazsa null. */
    private fun prop(name: String): String? = runCatching {
        ProcessBuilder("getprop", name).start().inputStream.bufferedReader().readText().trim()
    }.getOrNull()?.takeIf { it.isNotBlank() }

    data class Chip(val brand: String, val name: String, val color: Color) {
        /** Çözülemeyen çip ("UNKNOWN" ya da boş kod) için kutu çizilmez. */
        val known get() = name.isNotBlank() && !name.equals("unknown", true)
    }

    /** İşlemcinin satış adı: SM8850 -> Snapdragon 8 Elite Gen 5. Bilinmiyorsa kodu gösterilir. */
    fun chip(): Chip {
        val code = (if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE).uppercase()
        val maker = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER else ""
        SOC_NAMES[code]?.let { return it }
        return when {
            code.startsWith("SM") || maker.contains("QTI", true) || maker.contains("Qualcomm", true) -> Chip("Qualcomm", "Snapdragon $code", SNAPDRAGON)
            code.startsWith("MT") || maker.contains("Mediatek", true) -> Chip("MediaTek", code, MEDIATEK)
            maker.contains("Samsung", true) -> Chip("Samsung", "Exynos $code", EXYNOS)
            else -> Chip(maker.ifBlank { "SoC" }, code, K.Accent)
        }
    }

    private val SNAPDRAGON = Color(0xFFE2231A)
    private val MEDIATEK = Color(0xFFF5A623)
    private val EXYNOS = Color(0xFF1D6FF2)
    private val TENSOR = Color(0xFF34A853)

    private val SOC_NAMES: Map<String, Chip> = buildMap {
        fun sd(code: String, name: String) = put(code, Chip("Qualcomm", "Snapdragon $name", SNAPDRAGON))
        fun mt(code: String, name: String) = put(code, Chip("MediaTek", name, MEDIATEK))
        sd("SM8850", "8 Elite Gen 5"); sd("SM8750", "8 Elite"); sd("SM8735", "8s Gen 4"); sd("SM8650", "8 Gen 3")
        sd("SM8635", "8s Gen 3"); sd("SM8550", "8 Gen 2"); sd("SM8475", "8+ Gen 1"); sd("SM8450", "8 Gen 1")
        sd("SM8350", "888"); sd("SM8250", "865"); sd("SM8150", "855"); sd("SM7675", "7+ Gen 3")
        sd("SM7550", "7 Gen 3"); sd("SM7475", "7+ Gen 2"); sd("SM7450", "7 Gen 1"); sd("SM7325", "778G")
        sd("SM7350", "780G"); sd("SM6450", "6 Gen 1"); sd("SM6375", "695"); sd("SM4450", "4 Gen 2")
        mt("MT6991", "Dimensity 9400"); mt("MT6989", "Dimensity 9300"); mt("MT6985", "Dimensity 9200")
        mt("MT6983", "Dimensity 9000"); mt("MT6897", "Dimensity 8300"); mt("MT6896", "Dimensity 8200")
        mt("MT6895", "Dimensity 8100"); mt("MT6893", "Dimensity 1200"); mt("MT6878", "Dimensity 7300")
        mt("MT6886", "Dimensity 7200"); mt("MT6789", "Helio G99")
        put("S5E9945", Chip("Samsung", "Exynos 2400", EXYNOS)); put("S5E9925", Chip("Samsung", "Exynos 2200", EXYNOS))
        put("S5E8845", Chip("Samsung", "Exynos 1480", EXYNOS)); put("S5E8835", Chip("Samsung", "Exynos 1380", EXYNOS))
        put("GS101", Chip("Google", "Tensor", TENSOR)); put("GS201", Chip("Google", "Tensor G2", TENSOR))
        put("ZUMA", Chip("Google", "Tensor G3", TENSOR)); put("ZUMAPRO", Chip("Google", "Tensor G4", TENSOR))
    }

    /** Kutudaki değere yuvarlar: 10,78 GB RAM -> 12 GB, 245 GB depolama -> 256 GB. */
    fun marketedGb(bytes: Long, sizes: List<Int>): Int {
        val gb = bytes / 1e9
        return sizes.firstOrNull { it >= gb } ?: sizes.last()
    }

    val RAM_SIZES = listOf(2, 3, 4, 6, 8, 12, 16, 18, 24, 32)
    val STORAGE_SIZES = listOf(32, 64, 128, 256, 512, 1024, 2048)

    /**
     * En yüksek çözünürlüklü kameranın megapikseli (kamera izni gerekmez). 200 MP gibi sensörler normal modda
     * 4 pikseli 1 sayıp 50 MP bildirir; gerçek değer MAXIMUM_RESOLUTION alanındadır. Ana kameranın arkasındaki
     * fiziksel kameralar da sayılır.
     */
    fun cameraMp(ctx: Context): Int? = runCatching {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val ids = cm.cameraIdList.flatMap { id ->
            listOf(id) + if (Build.VERSION.SDK_INT >= 28) cm.getCameraCharacteristics(id).physicalCameraIds else emptySet()
        }.distinct()
        val pixels = ids.mapNotNull { id ->
            val c = runCatching { cm.getCameraCharacteristics(id) }.getOrNull() ?: return@mapNotNull null
            val full = if (Build.VERSION.SDK_INT >= 31) c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION) else null
            listOfNotNull(full, c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)).maxOfOrNull { it.width.toLong() * it.height }
        }.maxOrNull() ?: return@runCatching null
        val mp = pixels / 1_000_000.0
        // Satış rakamı: 201,3 MP -> 200 MP; küçükler olduğu gibi (50, 64, 108)
        if (mp > 150) (Math.round(mp / 50) * 50).toInt() else mp.toInt()
    }.getOrNull()

    @Suppress("DEPRECATION")
    fun display(ctx: Context): String {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val d = if (Build.VERSION.SDK_INT >= 30) ctx.display!! else wm.defaultDisplay
        val real = DisplayMetrics().also { d.getRealMetrics(it) }
        val dm = ctx.resources.displayMetrics
        val inches = sqrt((real.widthPixels / dm.xdpi).let { it * it } + (real.heightPixels / dm.ydpi).let { it * it })
        val hz = d.supportedModes.maxOf { it.refreshRate }.toInt()
        return "%.2f\" %d Hz".format(inches, hz)
    }
}

/** Çip simgesi: markanın renginde, kenarlarında bacakları olan kare (resmi logo değil, bizim çizimimiz). */
@Composable
fun ChipIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        val body = s * 0.62f
        val start = (s - body) / 2
        val pin = s * 0.12f
        for (i in 0 until 4) {
            val p = start + body * (0.2f + i * 0.2f)
            drawLine(color, Offset(p, start - pin), Offset(p, start), strokeWidth = s * 0.05f)
            drawLine(color, Offset(p, start + body), Offset(p, start + body + pin), strokeWidth = s * 0.05f)
            drawLine(color, Offset(start - pin, p), Offset(start, p), strokeWidth = s * 0.05f)
            drawLine(color, Offset(start + body, p), Offset(start + body + pin, p), strokeWidth = s * 0.05f)
        }
        drawRect(color, Offset(start, start), Size(body, body))
        drawRect(K.Bg, Offset(start + body * 0.22f, start + body * 0.22f), Size(body * 0.56f, body * 0.56f), style = Stroke(s * 0.04f))
    }
}

/** Panonun en üstündeki kart: satış adı, işlemci, kutudaki RAM/depolama, ekran, kamera. */
@Composable
fun BragCard(memoryTotal: Long, storageTotal: Long, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val name = remember { Brag.marketName(ctx) }
    val chip = remember { Brag.chip() }
    val camera = remember { Brag.cameraMp(ctx) }
    val screen = remember { runCatching { Brag.display(ctx) }.getOrNull() }
    val brand = Build.BRAND.uppercase()
    val model = name.removePrefix(Build.BRAND.replaceFirstChar { it.uppercase() }).removePrefix(Build.BRAND).trim().ifEmpty { name }

    Column(
        Modifier.fillMaxWidth().background(K.Surface, K.Shape).border(1.dp, K.Line, K.Shape)
            .clickable(role = Role.Button, onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(brand, style = monoBody.copy(color = K.Dim, fontSize = 12.sp, letterSpacing = 3.sp))
        Text(model, style = monoBody.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp))
        if (chip.known) Row(
            Modifier.fillMaxWidth().border(1.dp, chip.color.copy(alpha = 0.6f), K.Shape).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChipIcon(chip.color, Modifier.size(40.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text(chip.brand.uppercase(), style = monoBody.copy(color = chip.color, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
                Text(chip.name, style = monoBody.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold))
            }
        }
        val specs = listOfNotNull(
            "${Brag.marketedGb(memoryTotal, Brag.RAM_SIZES)} GB RAM",
            "${Brag.marketedGb(storageTotal, Brag.STORAGE_SIZES)} GB",
            screen,
            camera?.let { "$it MP" },
        )
        Text(specs.joinToString("  "), style = monoBody.copy(color = K.Accent, fontWeight = FontWeight.Bold))
    }
}
