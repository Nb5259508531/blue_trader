package com.nb5259508531.bluetrader

import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.launch
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private val Navy = Color(0xFF0B1220)
private val Panel = Color(0xFF172338)
private val Mint = Color(0xFF42D6B0)
private val Gold = Color(0xFFFFC857)
private val Muted = Color(0xFF9BAAC0)
private val fmt = DecimalFormat("#,##0.##")

data class Coin(val symbol: String, val title: String, val price: Double, val change: Double)
data class DemoTrade(val side: String, val symbol: String, val amount: Double, val price: Double, val time: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Navy, surface = Panel)) { BlueTraderApp() } }
    }
}


private object LocalVault {
    private const val alias = "baloch_trader_bitpin_v1"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }
    fun seal(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }
    fun open(value: String?): String {
        if (value.isNullOrBlank()) return ""
        return try {
            val bytes = Base64.decode(value, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val encrypted = bytes.copyOfRange(12, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) { "" }
    }
}

private suspend fun bitpinReadOnlyWallet(apiKey: String, secretKey: String): Pair<String, Pair<String, String>> = withContext(Dispatchers.IO) {
    val auth = (URL("https://api.bitpin.org/api/v1/usr/authenticate/").openConnection() as HttpURLConnection)
    val authJson: JSONObject
    try {
        auth.requestMethod = "POST"
        auth.connectTimeout = 15000
        auth.readTimeout = 15000
        auth.doOutput = true
        auth.setRequestProperty("Accept", "application/json")
        auth.setRequestProperty("Content-Type", "application/json")
        auth.outputStream.use { it.write(JSONObject().put("api_key", apiKey).put("secret_key", secretKey).toString().toByteArray(Charsets.UTF_8)) }
        val code = auth.responseCode
        val body = (if (code in 200..299) auth.inputStream else auth.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) throw IllegalStateException("احراز هویت ناموفق بود (HTTP $code). کلیدها و مجوز API را بررسی کن.")
        authJson = JSONObject(body)
    } finally { auth.disconnect() }
    val access = authJson.optString("access")
    val refresh = authJson.optString("refresh")
    if (access.isBlank()) throw IllegalStateException("توکن دسترسی از بیت‌پین دریافت نشد.")
    val wallet = (URL("https://api.bitpin.org/api/v1/wlt/wallets/").openConnection() as HttpURLConnection)
    try {
        wallet.requestMethod = "GET"
        wallet.connectTimeout = 15000
        wallet.readTimeout = 15000
        wallet.setRequestProperty("Accept", "application/json")
        wallet.setRequestProperty("Authorization", "Bearer $access")
        val code = wallet.responseCode
        val body = (if (code in 200..299) wallet.inputStream else wallet.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) throw IllegalStateException("دریافت موجودی ناموفق بود (HTTP $code).")
        val root: Any = if (body.trimStart().startsWith("[")) JSONArray(body) else JSONObject(body)
        val lines = walletBalanceLines(root).distinct().take(50)
        val summary = if (lines.isEmpty()) {
            "اتصال برقرار شد، اما قالب پاسخ موجودی قابل تشخیص نبود. پاسخ فنی (برای عیب‌یابی):\\n" + body.take(1800)
        } else {
            "تعداد دارایی‌های دریافت‌شده: ${lines.size}\\n" + lines.joinToString("\\n")
        }
        "اتصال موفق شد؛ اطلاعات کیف پول واقعی از بیت‌پین دریافت شد.\\n$summary" to (access to refresh)
    } finally { wallet.disconnect() }
}

private fun walletBalanceLines(value: Any?, currencyHint: String? = null): List<String> {
    fun field(obj: JSONObject, names: List<String>): String? {
        for (name in names) {
            if (!obj.has(name) || obj.isNull(name)) continue
            val v = obj.opt(name)
            if (v is JSONObject || v is JSONArray) continue
            val text = v.toString()
            if (text.isNotBlank() && text != "null") return text
        }
        return null
    }
    return when (value) {
        is JSONArray -> (0 until value.length()).flatMap { index ->
            walletBalanceLines(value.opt(index), currencyHint)
        }
        is JSONObject -> {
            val currency = field(value, listOf("currency", "asset", "symbol", "code", "coin")) ?: currencyHint
            val total = field(value, listOf("total", "balance", "amount"))
            val free = field(value, listOf("free", "available", "available_balance"))
            val used = field(value, listOf("used", "frozen", "locked"))
            val ownLine = if (!currency.isNullOrBlank() && (total != null || free != null || used != null)) {
                buildString {
                    append(currency.uppercase(Locale.ROOT))
                    if (total != null) append(" | کل: $total")
                    if (free != null) append(" | قابل استفاده: $free")
                    if (used != null) append(" | مسدود: $used")
                }
            } else null
            val children = mutableListOf<String>()
            val keys = value.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val child = value.opt(key)
                if (child is JSONObject || child is JSONArray) {
                    val hint = key.takeIf {
                        it.matches(Regex("^[A-Za-z0-9]{2,12}$")) &&
                            it.lowercase(Locale.ROOT) !in setOf("data", "results", "wallets", "items", "pagination", "meta", "free", "used", "total")
                    }
                    children.addAll(walletBalanceLines(child, hint ?: currencyHint))
                }
            }
            (listOfNotNull(ownLine) + children).distinct()
        }
        else -> emptyList()
    }
}

private fun jsonRows(value: Any?): List<JSONObject> {
    return when (value) {
        is JSONArray -> (0 until value.length()).mapNotNull { value.optJSONObject(it) }
        is JSONObject -> {
            val result = mutableListOf<JSONObject>()
            val keys = value.keys()
            while (keys.hasNext()) {
                val child = value.opt(keys.next())
                result.addAll(jsonRows(child))
            }
            if (value.has("symbol") || value.has("market")) result.add(0, value)
            result.distinct()
        }
        else -> emptyList()
    }
}

private suspend fun loadBitpinPrices(): List<Coin> = withContext(Dispatchers.IO) {
    val connection = (URL("https://api.bitpin.org/api/v1/mkt/tickers/").openConnection() as HttpURLConnection)
    try {
        connection.requestMethod = "GET"
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "BaloTrader-Android/3.2")
        val code = connection.responseCode
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root: Any = if (body.trimStart().startsWith("[")) JSONArray(body) else JSONObject(body)
        val rows = jsonRows(root)
        val wanted = listOf("BTC", "ETH", "SOL", "USDT", "TRX", "BONK", "SHIB")
        wanted.mapNotNull { base ->
            val row = rows.firstOrNull { item ->
                val symbol = (item.optString("symbol") + " " + item.optString("market")).uppercase(Locale.ROOT)
                symbol.contains(base) && (symbol.contains("IRT") || symbol.contains("TMN") || symbol.contains("TOMAN"))
            } ?: return@mapNotNull null
            val price = listOf("price", "last", "last_price", "lastPrice", "close").firstNotNullOfOrNull { key ->
                row.optString(key).replace(",", "").toDoubleOrNull()
            } ?: return@mapNotNull null
            val change = listOf("daily_change_percent", "change_percent", "percentage", "change").firstNotNullOfOrNull { key ->
                row.optString(key).replace("%", "").toDoubleOrNull()
            } ?: 0.0
            Coin("$base/IRT", when (base) { "BTC" -> "بیت‌کوین"; "ETH" -> "اتریوم"; "SOL" -> "سولانا"; "USDT" -> "تتر"; "TRX" -> "ترون"; "BONK" -> "بونک"; "SHIB" -> "شیبا اینو"; else -> base }, price, change)
        }
    } finally { connection.disconnect() }
}

private suspend fun loadBitpinCandles(symbol: String, timeframe: String): List<Double> = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis() / 1000L
    val seconds = when (timeframe) { "15m" -> 900L; "1h" -> 3600L; "4h" -> 14400L; "1d" -> 86400L; else -> 3600L }
    val from = now - 100L * seconds
    val market = symbol.replace("/", "_")
    val conn = (URL("https://api.bitpin.org/api/v1/mkt/candles/?symbol=$market&res=$timeframe&from=$from&to=$now").openConnection() as HttpURLConnection)
    try {
        conn.requestMethod = "GET"; conn.connectTimeout = 15000; conn.readTimeout = 15000
        conn.setRequestProperty("Accept", "application/json")
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) throw IllegalStateException("نمودار بیت‌پین دریافت نشد (HTTP $code)")
        val root: Any = if (body.trimStart().startsWith("[")) JSONArray(body) else JSONObject(body)
        fun closes(v: Any?): List<Double> = when (v) {
            is JSONArray -> (0 until v.length()).flatMap { closes(v.opt(it)) }
            is JSONObject -> {
                val close = v.optString("close").toDoubleOrNull()
                if (close != null) listOf(close) else closes(v.opt("results") ?: v.opt("data") ?: v.opt("candles"))
            }
            else -> emptyList()
        }
        closes(root).takeLast(100)
    } finally { conn.disconnect() }
}

private suspend fun bitpinRealRequest(path: String, access: String, method: String = "GET", payload: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
    if (access.isBlank()) throw IllegalStateException("ابتدا اتصال حساب واقعی را بررسی کن.")
    val conn = (URL("https://api.bitpin.org$path").openConnection() as HttpURLConnection)
    try {
        conn.requestMethod = method; conn.connectTimeout = 15000; conn.readTimeout = 15000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("Authorization", "Bearer $access")
        if (payload != null) {
            conn.doOutput = true; conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        if (code !in 200..299) throw IllegalStateException(if (code == 401) "نشست منقضی شده؛ دوباره اتصال حساب واقعی را بررسی کن." else "درخواست بیت‌پین ناموفق بود (HTTP $code): ${body.take(240)}")
        if (body.trimStart().startsWith("[")) JSONObject().put("results", JSONArray(body)) else JSONObject(body)
    } finally { conn.disconnect() }
}

private suspend fun placeBitpinOrder(symbol: String, side: String, amount: String, price: String, stopPrice: String, takeProfitPrice: String, access: String): String {
    val body = JSONObject().put("symbol", symbol.replace("/", "_"))
        .put("type", if (side == "sell" && stopPrice.isNotBlank()) "oco" else "limit")
        .put("side", side).put("base_amount", amount).put("price", price)
        .put("identifier", "baloch-${System.currentTimeMillis()}")
    if (side == "sell" && stopPrice.isNotBlank()) {
        body.put("stop_price", stopPrice).put("oco_target_price", takeProfitPrice)
    }
    val response = bitpinRealRequest("/api/v1/odr/orders/", access, "POST", body)
    return "سفارش به بیت‌پین ارسال شد. شناسه: ${response.optString("id", "ثبت‌شده")} | وضعیت: ${response.optString("state", "در انتظار")}"
}

private fun realWalletRows(value: Any?): List<String> = when (value) {
    is JSONArray -> (0 until value.length()).mapNotNull { i ->
        val row = value.optJSONObject(i) ?: return@mapNotNull null
        val asset = row.optString("asset", "")
        if (asset.isBlank()) return@mapNotNull null
        val free = row.optString("balance", "0").toDoubleOrNull() ?: 0.0
        val frozen = row.optString("frozen", "0").toDoubleOrNull() ?: 0.0
        "${asset.uppercase(Locale.ROOT)} | آزاد: ${fmt.format(free)} | قفل‌شده: ${fmt.format(frozen)} | کل: ${fmt.format(free + frozen)}"
    }
    is JSONObject -> realWalletRows(value.opt("results") ?: value.opt("data"))
    else -> emptyList()
}

@Composable
private fun BlueTraderApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("baloch_trader_demo", Context.MODE_PRIVATE) }
    var coins by remember { mutableStateOf(emptyList<Coin>()) }
    var marketStatus by remember { mutableStateOf("در حال اتصال به بازار عمومی بیت‌پین…") }
    var selected by remember { mutableStateOf("BTC/IRT") }
    var cash by remember { mutableDoubleStateOf(prefs.getString("cash", null)?.toDoubleOrNull() ?: 20_000_000.0) }
    var amountText by remember { mutableStateOf("1000000") }
    var walletAmountText by remember { mutableStateOf("500000") }
    var walletMessage by remember { mutableStateOf("واریز و برداشت فقط در کیف پول آزمایشی ثبت می‌شود.") }
    val holdings = remember {
        mutableStateMapOf<String, Double>().apply {
            runCatching { JSONObject(prefs.getString("holdings", "{}") ?: "{}") }.getOrNull()?.let { saved ->
                val keys = saved.keys()
                while (keys.hasNext()) { val key = keys.next(); put(key, saved.optDouble(key, 0.0)) }
            }
        }
    }
    val costBasis = remember {
        mutableStateMapOf<String, Double>().apply {
            runCatching { JSONObject(prefs.getString("cost_basis", "{}") ?: "{}") }.getOrNull()?.let { saved ->
                val keys = saved.keys()
                while (keys.hasNext()) { val key = keys.next(); put(key, saved.optDouble(key, 0.0)) }
            }
        }
    }
    val botEntryPrices = remember { mutableStateMapOf<String, Double>() }
    val botPeakPrices = remember { mutableStateMapOf<String, Double>() }
    val trades = remember {
        mutableStateListOf<DemoTrade>().apply {
            runCatching { JSONArray(prefs.getString("trades", "[]") ?: "[]") }.getOrNull()?.let { saved ->
                for (i in 0 until saved.length()) {
                    saved.optJSONObject(i)?.let { item ->
                        add(DemoTrade(item.optString("side"), item.optString("symbol"), item.optDouble("amount"), item.optDouble("price"), item.optString("time")))
                    }
                }
            }
        }
    }
    val historyPrices = remember { mutableStateMapOf<String, SnapshotStateList<Double>>() }
    var tab by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var apiKeyInput by remember { mutableStateOf(LocalVault.open(prefs.getString("bitpin_api_key_enc", null))) }
    var secretInput by remember { mutableStateOf(LocalVault.open(prefs.getString("bitpin_secret_enc", null))) }
    var realWalletStatus by remember { mutableStateOf("برای مشاهده موجودی واقعی، کلید فقط‌خواندنی بیت‌پین را وارد کن.") }
    var realWalletBusy by remember { mutableStateOf(false) }
    var realWalletRowsState by remember { mutableStateOf(emptyList<String>()) }
    var realChartPoints by remember { mutableStateOf(emptyList<Double>()) }
    var realChartStatus by remember { mutableStateOf("نمودار هنوز دریافت نشده است.") }
    var realTimeframe by remember { mutableStateOf("1h") }
    var realOrderAmount by remember { mutableStateOf("0.001") }
    var realOrderPrice by remember { mutableStateOf("") }
    var realStopPrice by remember { mutableStateOf("") }
    var realTakeProfitPrice by remember { mutableStateOf("") }
    var realOrderSide by remember { mutableStateOf("buy") }
    var realOrderConfirm by remember { mutableStateOf(false) }
    var realOrderBusy by remember { mutableStateOf(false) }
    var realOrderStatus by remember { mutableStateOf("هنوز سفارشی ارسال نشده است.") }
    var botOn by remember { mutableStateOf(false) }
    var botStatus by remember { mutableStateOf("ربات خاموش است") }
    var botLastAction by remember { mutableStateOf("هنوز اقدامی انجام نشده است") }
    var lastBotActionAt by remember { mutableLongStateOf(0L) }
    var lastUpdate by remember { mutableStateOf("—") }
    val currentCoin = coins.firstOrNull { it.symbol == selected }
    val amount = amountText.toDoubleOrNull() ?: 0.0
    val currentValue = holdings.entries.sumOf { (symbol, qty) -> qty * (coins.firstOrNull { it.symbol == symbol }?.price ?: 0.0) }
    val total = cash + currentValue
    val pnl = total - 20_000_000.0
    val selectedHolding = holdings[selected] ?: 0.0
    val selectedCost = costBasis[selected] ?: 0.0
    val selectedPnl = selectedHolding * (currentCoin?.price ?: 0.0) - selectedCost
    val estimatedQty = if (currentCoin != null && currentCoin.price > 0.0) amount / currentCoin.price else 0.0

    LaunchedEffect(tab, selected, realTimeframe) {
        if (tab == 6) {
            try { realChartPoints = loadBitpinCandles(selected, realTimeframe); realChartStatus = "نمودار به‌روز شد." }
            catch (e: Exception) { realChartStatus = e.message ?: "دریافت نمودار ناموفق بود." }
        }
    }

    LaunchedEffect(botOn) {
        while (true) {
            try {
                val fresh = loadBitpinPrices()
                if (fresh.isNotEmpty()) {
                    coins = fresh
                    fresh.forEach { coin ->
                        val list = historyPrices.getOrPut(coin.symbol) { mutableStateListOf() }
                        list.add(coin.price)
                        while (list.size > 48) list.removeAt(0)
                    }
                    marketStatus = "قیمت‌های عمومی بیت‌پین دریافت شد"
                    lastUpdate = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                    if (botOn) {
                        fresh.forEach { botCoin ->
                        val botSymbol = botCoin.symbol
                        val samples = historyPrices[botSymbol]?.toList() ?: emptyList()
                        val now = System.currentTimeMillis()
                        val owned = holdings[botSymbol] ?: 0.0
                        val entry = botEntryPrices[botSymbol] ?: 0.0
                        val peak = max(botPeakPrices[botSymbol] ?: botCoin.price, botCoin.price)
                        botPeakPrices[botSymbol] = peak
                        if (samples.size >= 12 && now - lastBotActionAt >= 45000L) {
                            val fastAvg = samples.takeLast(4).average()
                            val slowAvg = samples.takeLast(12).average()
                            val gains = samples.takeLast(12).zipWithNext().mapNotNull { (a, b) ->
                                if (a > 0.0) (b - a) / a * 100.0 else null
                            }
                            val avgGain = gains.filter { it > 0 }.sum()
                            val avgLoss = -gains.filter { it < 0 }.sum()
                            val rsi = when { avgGain == 0.0 && avgLoss == 0.0 -> 50.0; avgLoss == 0.0 -> 70.0; else -> 100.0 - (100.0 / (1.0 + avgGain / avgLoss)) }
                            val buySignal = owned <= 0.0 && fastAvg > slowAvg && botCoin.price > fastAvg && rsi in 45.0..75.0
                            val changeFromEntry = if (entry > 0.0) (botCoin.price - entry) / entry * 100.0 else 0.0
                            val drawdownFromPeak = if (peak > 0.0) (botCoin.price - peak) / peak * 100.0 else 0.0
                            val sellSignal = owned > 0.0 && (changeFromEntry >= 1.5 || changeFromEntry <= -0.8 || drawdownFromPeak <= -0.8)
                            if (buySignal && cash >= 100000.0) {
                                val buyAmount = min(cash * 0.05, 1000000.0)
                                val qty = buyAmount / botCoin.price
                                cash -= buyAmount
                                holdings[botSymbol] = qty
                                costBasis[botSymbol] = (costBasis[botSymbol] ?: 0.0) + buyAmount
                                botEntryPrices[botSymbol] = botCoin.price
                                botPeakPrices[botSymbol] = botCoin.price
                                trades.add(0, DemoTrade("خرید خودکار دمو", botSymbol, buyAmount, botCoin.price, SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date())))
                                botLastAction = "خرید سیگنال‌دار ${fmt.format(buyAmount)} تومان از $botSymbol؛ RSI=${fmt.format(rsi)}"
                                botStatus = "خرید دمو ثبت شد؛ حد سود ۱٫۵٪ و حد ضرر ۰٫۸٪ فعال است"
                                lastBotActionAt = now
                            } else if (sellSignal) {
                                val proceeds = owned * botCoin.price
                                cash += proceeds
                                holdings[botSymbol] = 0.0
                                costBasis[botSymbol] = 0.0
                                botEntryPrices.remove(botSymbol)
                                botPeakPrices.remove(botSymbol)
                                trades.add(0, DemoTrade("فروش خودکار دمو", botSymbol, proceeds, botCoin.price, SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date())))
                                botLastAction = "فروش خودکار $botSymbol؛ بازده ${fmt.format(changeFromEntry)}٪"
                                botStatus = when {
                                    changeFromEntry >= 1.5 -> "حد سود ۱٫۵٪ فعال شد"
                                    changeFromEntry <= -0.8 -> "حد ضرر ۰٫۸٪ فعال شد"
                                    else -> "حد ضرر متحرک ۰٫۸٪ از سقف فعال شد"
                                }
                                lastBotActionAt = now
                            } else {
                                botStatus = if (owned > 0.0) "دارایی باز است؛ بازده ${fmt.format(changeFromEntry)}٪ | حد سود ۱٫۵٪ | حد ضرر ۰٫۸٪" else "در انتظار سیگنال هم‌زمان روند صعودی و RSI مناسب"
                            }
                        } else {
                            botStatus = if (samples.size < 12) "در حال جمع‌آوری حداقل ۱۲ نمونه قیمت برای تحلیل" else "ربات فعال است؛ فاصله ایمنی معاملات"
                        }
                    }
                    } else {
                        botStatus = "ربات خاموش است"
                    }
                } else marketStatus = "پاسخ دریافت شد؛ نمادهای موردنظر در خروجی نبودند."
            } catch (e: Exception) {
                marketStatus = "خطای دریافت قیمت: ${e.message ?: "شبکه"}"
            }
            delay(15000)
        }
    }

    LaunchedEffect(cash, holdings.toMap(), costBasis.toMap(), trades.toList()) {
        val holdingsJson = JSONObject().apply { holdings.forEach { (key, value) -> put(key, value) } }
        val costsJson = JSONObject().apply { costBasis.forEach { (key, value) -> put(key, value) } }
        val tradesJson = JSONArray().apply {
            trades.forEach { trade ->
                put(JSONObject().apply {
                    put("side", trade.side)
                    put("symbol", trade.symbol)
                    put("amount", trade.amount)
                    put("price", trade.price)
                    put("time", trade.time)
                })
            }
        }
        prefs.edit()
            .putString("cash", cash.toString())
            .putString("holdings", holdingsJson.toString())
            .putString("cost_basis", costsJson.toString())
            .putString("trades", tradesJson.toString())
            .apply()
    }

    fun executeTrade(isBuy: Boolean) {
        val coin = currentCoin ?: return
        if (amount <= 0.0 || coin.price <= 0.0) return
        val qty = amount / coin.price
        var tradedQty = qty
        if (isBuy) {
            if (amount > cash) return
            cash -= amount
            holdings[coin.symbol] = (holdings[coin.symbol] ?: 0.0) + qty
            costBasis[coin.symbol] = (costBasis[coin.symbol] ?: 0.0) + amount
        } else {
            val owned = holdings[coin.symbol] ?: 0.0
            val sellQty = min(owned, qty)
            if (sellQty <= 0.0) return
            tradedQty = sellQty
            val proceeds = sellQty * coin.price
            val averageCost = if (owned > 0) (costBasis[coin.symbol] ?: 0.0) / owned else 0.0
            cash += proceeds
            holdings[coin.symbol] = owned - sellQty
            costBasis[coin.symbol] = max(0.0, (costBasis[coin.symbol] ?: 0.0) - sellQty * averageCost)
        }
        trades.add(0, DemoTrade(if (isBuy) "خرید دمو" else "فروش دمو", coin.symbol, tradedQty * coin.price, coin.price, SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date())))
        amountText = "1000000"
    }

    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(id = R.drawable.baloch_trader_logo),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            alpha = 0.22f
        )
        Box(Modifier.fillMaxSize().background(Navy.copy(alpha = 0.82f)))
        Scaffold(containerColor = Color.Transparent, bottomBar = {
        Row(
            modifier = Modifier.fillMaxWidth().background(Panel).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("خانه", "بازار", "حساب دمو", "معاملات", "ربات دمو", "گزارشات", "حساب واقعی", "ربات واقعی").forEachIndexed { index, label ->
                Column(
                    modifier = Modifier.width(76.dp).clickable { tab = index }.padding(vertical = 5.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(listOf("⌂", "↗", "▣", "↔", "⚙", "▤", "◉", "⏸")[index], color = if (tab == index) Mint else Muted, fontSize = 19.sp)
                    Text(label, color = if (tab == index) Mint else Muted, fontSize = 10.sp, maxLines = 1)
                }
            }
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("بلوچ تریدر", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("نسخه ۷.۷ • بیت‌پین • دمو و حساب واقعی جداگانه", color = Mint, fontSize = 12.sp)
                    }
                    Image(painter = painterResource(id = R.drawable.baloch_trader_logo), contentDescription = "آیکن بلوچ تریدر", modifier = Modifier.size(64.dp))
                }
            }
            if (tab != 6 && tab != 7) {
                item {
                    Button(onClick = { tab = 6 }, modifier = Modifier.fillMaxWidth()) {
                        Text("ورود به حساب واقعی بیت‌پین و بررسی موجودی")
                    }
                }
                item { CardBox {
                    Text("حساب دمو • موجودی آزمایشی", color = Gold, fontWeight = FontWeight.Bold)
                    Text("${fmt.format(total)} تومان", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("نقد دمو: ${fmt.format(cash)}", color = Mint)
                        Text("سود/زیان: ${fmt.format(pnl)}", color = if (pnl >= 0) Mint else Color(0xFFFF7777))
                    }
                    Text("دارایی‌ها: ${fmt.format(currentValue)} تومان", color = Muted, fontSize = 12.sp)
                } }
            } else if (tab == 6) {
                item { CardBox {
                    Text("حساب واقعی بیت‌پین", color = Gold, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    Text("این صفحه فقط اطلاعات واقعی صرافی را می‌خواند؛ موجودی آزمایشی در این بخش نمایش داده نمی‌شود.", color = Color.White)
                    Text(realWalletStatus, color = if (realWalletStatus.startsWith("اتصال موفق")) Mint else Muted, fontSize = 12.sp)
                } }
            }
            item { CardBox {
                Text("وضعیت بازار", color = Gold, fontWeight = FontWeight.Bold)
                Text(marketStatus, color = Color.White)
                Text("آخرین بروزرسانی: $lastUpdate • تازه‌سازی هر ۱۵ ثانیه", color = Muted, fontSize = 11.sp)
                Text("قیمت‌ها عمومی هستند و به کلید API نیاز ندارند.", color = Muted, fontSize = 11.sp)
            } }
            if (tab == 1 || tab == 0) {
                item { Text("قیمت‌های عمومی بازار بیت‌پین", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                items(coins) { coin ->
                    CardBox {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text(coin.title, color = Color.White, fontWeight = FontWeight.Bold)
                                Text(coin.symbol, color = Muted, fontSize = 12.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${fmt.format(coin.price)} تومان", color = Color.White, fontWeight = FontWeight.Bold)
                                Text("${fmt.format(coin.change)}٪", color = if (coin.change >= 0) Mint else Color(0xFFFF7777), fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(onClick = { selected = coin.symbol }, modifier = Modifier.fillMaxWidth()) { Text(if (selected == coin.symbol) "انتخاب شده" else "انتخاب برای معامله") }
                    }
                }
            }
            if (tab == 0 || tab == 3) {
                item { CardBox {
                    Text("معامله آزمایشی", color = Gold, fontWeight = FontWeight.Bold)
                    Text("بازار انتخابی: $selected", color = Color.White)
                    Text("قیمت هر واحد: ${currentCoin?.let { fmt.format(it.price) } ?: "در انتظار قیمت"} تومان", color = Muted)
                    Text("مقدار تقریبی ارز برای این مبلغ: ${fmt.format(estimatedQty)} ${selected.substringBefore("/")}", color = Mint, fontWeight = FontWeight.Bold)
                    Text("موجودی ارز شما: ${fmt.format(selectedHolding)} ${selected.substringBefore("/")}", color = Color.White)
                    Text("ارزش فعلی این دارایی: ${fmt.format(selectedHolding * (currentCoin?.price ?: 0.0))} تومان", color = Muted)
                    Text("سود/زیان این ارز: ${fmt.format(selectedPnl)} تومان", color = if (selectedPnl >= 0) Mint else Color(0xFFFF7777), fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = amountText, onValueChange = { amountText = it.filter(Char::isDigit) }, label = { Text("مبلغ معامله (تومان)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { executeTrade(true) }, enabled = currentCoin != null && amount > 0 && amount <= cash, modifier = Modifier.weight(1f)) { Text("خرید فرضی") }
                        OutlinedButton(onClick = { executeTrade(false) }, enabled = currentCoin != null && amount > 0 && (holdings[selected] ?: 0.0) > 0, modifier = Modifier.weight(1f)) { Text("فروش فرضی") }
                    }
                    Text("این خریدوفروش فقط در حساب مجازی برنامه ثبت می‌شود؛ سفارش واقعی ارسال نمی‌شود.", color = Gold, fontSize = 11.sp)
                } }
                item { Text("سوابق معاملات", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                if (trades.isEmpty()) item { Text("هنوز معامله‌ای ثبت نشده است.", color = Muted) }
                items(trades) { trade ->
                    CardBox {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(trade.side, color = if (trade.side.startsWith("خرید")) Mint else Gold)
                            Text(trade.symbol, color = Color.White)
                        }
                        Text("مبلغ: ${fmt.format(trade.amount)} تومان • قیمت هر واحد: ${fmt.format(trade.price)} تومان", color = Muted, fontSize = 12.sp)
                        Text("مقدار ارز معامله‌شده: ${fmt.format(if (trade.price > 0) trade.amount / trade.price else 0.0)} ${trade.symbol.substringBefore("/")}", color = Mint, fontSize = 12.sp)
                        Text(trade.time, color = Muted, fontSize = 11.sp)
                    }
                }
            }
            if (tab == 5) {
                item { CardBox {
                    Text("گزارش عملکرد معاملات", color = Gold, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    Text("تعداد کل معاملات: ${trades.size}", color = Color.White)
                    Text("ارزش کل حساب دمو: ${fmt.format(total)} تومان", color = Color.White)
                    Text("سود/زیان کل حساب نسبت به شروع: ${fmt.format(pnl)} تومان", color = if (pnl >= 0) Mint else Color(0xFFFF7777), fontWeight = FontWeight.Bold)
                    Text("موجودی نقد: ${fmt.format(cash)} تومان", color = Mint)
                    Text("ارزش دارایی‌ها: ${fmt.format(currentValue)} تومان", color = Color.White)
                } }
                item { Text("ریز گزارش خرید و فروش", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                if (trades.isEmpty()) {
                    item { Text("هنوز گزارشی ثبت نشده است. پس از خرید یا فروش دمو، جزئیات اینجا نمایش داده می‌شود.", color = Muted) }
                } else {
                    items(trades) { trade ->
                        CardBox {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(trade.side, color = if (trade.side.startsWith("خرید")) Mint else Gold, fontWeight = FontWeight.Bold)
                                Text(trade.symbol, color = Color.White)
                            }
                            Text("مبلغ معامله: ${fmt.format(trade.amount)} تومان", color = Color.White)
                            Text("قیمت هر واحد: ${fmt.format(trade.price)} تومان", color = Muted, fontSize = 12.sp)
                            Text("مقدار ارز: ${fmt.format(if (trade.price > 0) trade.amount / trade.price else 0.0)} ${trade.symbol.substringBefore("/")}", color = Mint)
                            Text("زمان ثبت: ${trade.time}", color = Muted, fontSize = 11.sp)
                        }
                    }
                }
                item { Text("توجه: سود/زیان کل بر اساس ارزش فعلی کیف پول دمو و موجودی اولیه ۲۰ میلیون تومان محاسبه می‌شود.", color = Gold, fontSize = 11.sp) }
            }

            if (tab == 6) {
                item { CardBox {
                    Text("اتصال امن حساب واقعی بیت‌پین", color = Gold, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    Text("این بخش موجودی حساب را می‌خواند؛ سفارش خریدوفروش فقط پس از تأیید جداگانه شما ارسال می‌شود. واریز و برداشت از داخل برنامه انجام نمی‌شود.", color = Muted)
                    Button(onClick = {
                        if (apiKeyInput.isBlank() || secretInput.isBlank()) {
                            realWalletStatus = "ابتدا API Key و API Secret را در دو کادر پایین وارد کن."
                        } else {
                            realWalletBusy = true
                            realWalletStatus = "در حال بررسی اتصال و دریافت موجودی واقعی…"
                            scope.launch {
                                try {
                                    prefs.edit()
                                        .putString("bitpin_api_key_enc", LocalVault.seal(apiKeyInput))
                                        .putString("bitpin_secret_enc", LocalVault.seal(secretInput))
                                        .apply()
                                    val result = bitpinReadOnlyWallet(apiKeyInput.trim(), secretInput.trim())
                                    prefs.edit()
                                        .putString("bitpin_access_enc", LocalVault.seal(result.second.first))
                                        .putString("bitpin_refresh_enc", LocalVault.seal(result.second.second))
                                        .apply()
                                    realWalletStatus = result.first
                                    val rawWallet = bitpinRealRequest("/api/v1/wlt/wallets/", result.second.first)
                                    realWalletRowsState = realWalletRows(rawWallet.opt("results") ?: rawWallet)
                                } catch (e: Exception) {
                                    realWalletStatus = e.message ?: "اتصال برقرار نشد؛ شبکه و مجوز کلید را بررسی کن."
                                } finally { realWalletBusy = false }
                            }
                        }
                    }, enabled = !realWalletBusy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (realWalletBusy) "در حال بررسی…" else "بررسی اتصال و دریافت موجودی واقعی")
                    }
                    OutlinedTextField(value = apiKeyInput, onValueChange = { apiKeyInput = it }, label = { Text("API Key بیت‌پین") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = secretInput, onValueChange = { secretInput = it }, label = { Text("API Secret بیت‌پین") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = {
                        prefs.edit().remove("bitpin_api_key_enc").remove("bitpin_secret_enc").remove("bitpin_access_enc").remove("bitpin_refresh_enc").apply()
                        apiKeyInput = ""
                        secretInput = ""
                        realWalletStatus = "اطلاعات ذخیره‌شده از این برنامه پاک شد."
                    }, enabled = !realWalletBusy, modifier = Modifier.fillMaxWidth()) { Text("پاک‌کردن کلیدهای ذخیره‌شده") }
                    Text(realWalletStatus, color = if (realWalletStatus.startsWith("اتصال موفق")) Mint else Gold, fontSize = 12.sp)
                    Text("امنیت: کلیدها با رمزنگاری AES در Android Keystore روی همین گوشی نگهداری می‌شوند و به مخزن GitHub فرستاده نمی‌شوند. برای نمایش کیف پول، مجوز خواندن کافی است؛ برای خریدوفروش، مجوز معامله لازم است. مجوز برداشت را فعال نکن.", color = Muted, fontSize = 11.sp)
                    Text("هشدار: بیت‌پین محیط آزمایشی API ندارد؛ این اتصال به حساب واقعی وصل می‌شود، اما این بخش فقط درخواست مشاهده موجودی می‌فرستد.", color = Gold, fontSize = 11.sp)
                } }
                item { CardBox {
                    Text("کیف پول واقعی بیت‌پین", color = Gold, fontWeight = FontWeight.Bold)
                    if (realWalletRowsState.isEmpty()) Text("برای دریافت دارایی‌ها ابتدا اتصال حساب واقعی را بررسی کن.", color = Muted)
                    else realWalletRowsState.forEach { Text(it, color = Color.White, fontSize = 12.sp) }
                    OutlinedButton(onClick = {
                        scope.launch {
                            try {
                                val access = LocalVault.open(prefs.getString("bitpin_access_enc", null))
                                val wallet = bitpinRealRequest("/api/v1/wlt/wallets/", access)
                                realWalletRowsState = realWalletRows(wallet.opt("results") ?: wallet)
                                realWalletStatus = "موجودی واقعی به‌روزرسانی شد."
                            } catch (e: Exception) { realWalletStatus = e.message ?: "دریافت موجودی ناموفق بود." }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("به‌روزرسانی کیف پول واقعی") }
                    Text("موجودی آزاد از balance و مقدار قفل‌شده از frozen بیت‌پین خوانده می‌شود؛ کیف پول دمو در این بخش دخالتی ندارد.", color = Muted, fontSize = 11.sp)
                } }
                item { CardBox {
                    Text("نمودار واقعی بازار بیت‌پین • $selected", color = Gold, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("15m", "1h", "4h", "1d").forEach { frame ->
                            OutlinedButton(onClick = {
                                realTimeframe = frame
                                scope.launch {
                                    try { realChartPoints = loadBitpinCandles(selected, frame); realChartStatus = "نمودار به‌روز شد." }
                                    catch (e: Exception) { realChartStatus = e.message ?: "خطای نمودار" }
                                }
                            }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(1.dp)) { Text(frame, fontSize = 10.sp) }
                        }
                    }
                    PriceChart(realChartPoints, Modifier.fillMaxWidth().height(150.dp))
                    Text(realChartStatus, color = Muted, fontSize = 11.sp)
                } }
                item { CardBox {
                    Text("خرید و فروش واقعی • $selected", color = Gold, fontWeight = FontWeight.Bold)
                    Text("قیمت بازار: ${currentCoin?.let { fmt.format(it.price) } ?: "در انتظار قیمت"} تومان", color = Mint)
                    OutlinedTextField(value = realOrderAmount, onValueChange = { realOrderAmount = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("مقدار ارز") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = realOrderPrice, onValueChange = { realOrderPrice = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("قیمت سفارش (تومان)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = realStopPrice, onValueChange = { realStopPrice = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("قیمت توقف حد ضرر (اختیاری؛ فروش OCO)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = realTakeProfitPrice, onValueChange = { realTakeProfitPrice = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("قیمت هدف حد سود (اختیاری؛ فروش OCO)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { realOrderSide = "buy"; realOrderConfirm = true }, enabled = !realOrderBusy && (realOrderAmount.toDoubleOrNull() ?: 0.0) > 0 && (realOrderPrice.toDoubleOrNull() ?: 0.0) > 0, modifier = Modifier.weight(1f)) { Text("خرید واقعی") }
                        OutlinedButton(onClick = { realOrderSide = "sell"; realOrderConfirm = true }, enabled = !realOrderBusy && (realOrderAmount.toDoubleOrNull() ?: 0.0) > 0 && (realOrderPrice.toDoubleOrNull() ?: 0.0) > 0, modifier = Modifier.weight(1f)) { Text("فروش واقعی") }
                    }
                    if (realOrderConfirm) {
                        Text("تأیید نهایی: این سفارش با پول واقعی در بیت‌پین ثبت می‌شود. ${if (realOrderSide == "buy") "خرید" else "فروش"} $realOrderAmount از $selected به قیمت $realOrderPrice تومان", color = Gold, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                realOrderConfirm = false
                                realOrderBusy = true
                                realOrderStatus = "در حال ارسال سفارش واقعی…"
                                scope.launch {
                                    try {
                                        val access = LocalVault.open(prefs.getString("bitpin_access_enc", null))
                                        val stop = realStopPrice.trim()
                                        val target = realTakeProfitPrice.trim()
                                        if ((stop.isBlank()) != (target.isBlank())) throw IllegalStateException("برای حد سود و حد ضرر ترکیبی، هر دو قیمت را وارد کن.")
                                        if (realOrderSide == "buy" && stop.isNotBlank()) throw IllegalStateException("حد سود و حد ضرر OCO را پس از خرید، برای سفارش فروش وارد کن.")
                                        realOrderStatus = placeBitpinOrder(selected, realOrderSide, realOrderAmount, realOrderPrice, stop, target, access)
                                        val wallet = bitpinRealRequest("/api/v1/wlt/wallets/", access)
                                        realWalletRowsState = realWalletRows(wallet.opt("results") ?: wallet)
                                    } catch (e: Exception) { realOrderStatus = e.message ?: "سفارش ثبت نشد." }
                                    finally { realOrderBusy = false }
                                }
                            }, enabled = !realOrderBusy, modifier = Modifier.weight(1f)) { Text(if (realOrderBusy) "در حال ارسال…" else "تأیید و ارسال واقعی") }
                            OutlinedButton(onClick = { realOrderConfirm = false }, modifier = Modifier.weight(1f)) { Text("انصراف") }
                        }
                    }
                    Text(realOrderStatus, color = if (realOrderStatus.startsWith("سفارش به بیت‌پین ارسال شد")) Mint else Gold, fontSize = 11.sp)
                    Text("حد سود و حد ضرر به‌صورت OCO فقط برای سفارش فروش پشتیبانی می‌شود. سفارش واقعی فقط پس از تأیید جداگانه ارسال می‌شود. کلید API باید مجوز معامله داشته باشد و نیازی به مجوز برداشت نیست. بیت‌پین محیط آزمایشی ندارد.", color = Muted, fontSize = 11.sp)
                } }
            }

            if (tab == 2) {
                item { CardBox {
                    Text("کیف پول بلوچ تریدر", color = Gold, fontWeight = FontWeight.Bold)
                    Text("موجودی نقد: ${fmt.format(cash)} تومان", color = Mint, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("ارزش ارزها: ${fmt.format(currentValue)} تومان", color = Color.White)
                    Text("ارزش کل کیف پول: ${fmt.format(total)} تومان", color = Color.White, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = walletAmountText, onValueChange = { walletAmountText = it.filter(Char::isDigit) }, label = { Text("مبلغ واریز یا برداشت (تومان)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    val walletAmount = walletAmountText.toDoubleOrNull() ?: 0.0
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (walletAmount > 0.0) {
                                cash += walletAmount
                                walletMessage = "واریز آزمایشی ${fmt.format(walletAmount)} تومان ثبت شد."
                            }
                        }, enabled = walletAmount > 0.0, modifier = Modifier.weight(1f)) { Text("واریز دمو") }
                        OutlinedButton(onClick = {
                            if (walletAmount > 0.0 && walletAmount <= cash) {
                                cash -= walletAmount
                                walletMessage = "برداشت آزمایشی ${fmt.format(walletAmount)} تومان ثبت شد."
                            } else walletMessage = "موجودی نقدی برای این برداشت کافی نیست."
                        }, enabled = walletAmount > 0.0 && walletAmount <= cash, modifier = Modifier.weight(1f)) { Text("برداشت دمو") }
                    }
                    Text(walletMessage, color = Gold, fontSize = 12.sp)
                    Text("این عملیات فقط موجودی مجازی را تغییر می‌دهد؛ هیچ پولی به حساب بانکی یا صرافی منتقل نمی‌شود.", color = Muted, fontSize = 11.sp)
                } }
                item { Text("دارایی‌های کیف پول", color = Color.White, fontWeight = FontWeight.Bold) }
                items(coins) { coin ->
                    val qty = holdings[coin.symbol] ?: 0.0
                    CardBox {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(coin.title, color = Color.White)
                            Text("${fmt.format(qty)} ${coin.symbol.substringBefore("/")}", color = Mint)
                        }
                        Text("ارزش تقریبی: ${fmt.format(qty * coin.price)} تومان", color = Muted, fontSize = 12.sp)
                    }
                }
            }
            if (tab == 7) {
                item { CardBox {
                    Text("ربات واقعی بیت‌پین", color = Gold, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    Text("این بخش فعلاً فقط برای آماده‌سازی و نمایش تنظیمات است؛ هیچ سفارش واقعی ارسال نمی‌کند.", color = Color.White)
                    Text("وضعیت: غیرفعال و ایمن", color = Gold, fontWeight = FontWeight.Bold)
                    Text("قبل از فعال‌سازی باید اتصال حساب واقعی، موجودی قابل معامله، حداقل مبلغ سفارش، دقت قیمت و مقدار، حد سود، حد ضرر، سقف هر خرید، کنترل سفارش‌های باز و دکمه توقف فوری به‌صورت کامل آزمایش شوند.", color = Muted, fontSize = 12.sp)
                    Text("توجه: بیت‌پین Sandbox ندارد؛ روشن کردن این ربات در آینده به معنی معامله با پول واقعی خواهد بود و فقط پس از تأیید جداگانه و روشن شما انجام می‌شود.", color = Gold, fontSize = 12.sp)
                } }
            }
            if (tab == 4) {
                item { CardBox {
                    Text("ربات معامله‌گر آزمایشی", color = Gold, fontWeight = FontWeight.Bold)
                    Text("ربات همه ارزهای دریافت‌شده را در حساب آزمایشی بررسی می‌کند و هیچ سفارش واقعی به بیت‌پین نمی‌فرستد.", color = Muted)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (botOn) "ربات دمو روشن است" else "ربات دمو خاموش است", color = Color.White)
                        Switch(checked = botOn, onCheckedChange = { botOn = it })
                    }
                    Text("وضعیت: $botStatus", color = if (botOn) Mint else Muted, fontWeight = FontWeight.Bold)
                    Text("آخرین عملکرد: $botLastAction", color = Color.White, fontSize = 12.sp)
                    Text("روش دمو: تحلیل ۱۲ نمونه قیمت، میانگین ۴/۱۲ دوره و RSI؛ ورود با تأیید روند و RSI بین ۴۵ تا ۷۵؛ حد سود ۱٫۵٪، حد ضرر ۰٫۸٪ و حد ضرر متحرک ۰٫۸٪ از سقف؛ هر معامله حداکثر ۵٪ نقد تا سقف ۱ میلیون تومان.", color = Muted, fontSize = 11.sp)
                } }
            }
            if (tab == 0 || tab == 1 || tab == 3) {
                item { CardBox {
                    Text("نمودار قیمت ارز انتخابی: $selected", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("قیمت فعلی: ${currentCoin?.let { fmt.format(it.price) } ?: "در انتظار قیمت"} تومان", color = Mint)
                    val points = historyPrices[selected]?.toList() ?: emptyList()
                    PriceChart(points, Modifier.fillMaxWidth().height(130.dp))
                    if (points.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("کمینه: ${fmt.format(points.minOrNull() ?: 0.0)}", color = Muted, fontSize = 11.sp)
                            Text("بیشینه: ${fmt.format(points.maxOrNull() ?: 0.0)}", color = Muted, fontSize = 11.sp)
                        }
                    }
                    Text("نمودار مخصوص همین ارز است و از زمان باز بودن برنامه داده‌های قیمت را ثبت می‌کند.", color = Muted, fontSize = 11.sp)
                } }
            }
            item { Spacer(Modifier.height(18.dp)) }
        }
        }
    }
}

@Composable
private fun CardBox(content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
    }
}

@Composable
private fun PriceChart(points: List<Double>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val low = points.minOrNull() ?: return@Canvas
        val high = points.maxOrNull() ?: return@Canvas
        val range = (high - low).takeIf { it > 0.0 } ?: 1.0
        val path = Path()
        points.forEachIndexed { index, value ->
            val x = size.width * index / (points.size - 1).toFloat()
            val y = size.height - ((value - low) / range).toFloat() * size.height
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Mint, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()))
    }
}
