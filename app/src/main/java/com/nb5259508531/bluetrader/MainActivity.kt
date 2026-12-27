package com.nb5259508531.bluetrader

import android.os.Bundle
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale

private val BalochColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF082F49),
    secondary = Color(0xFF2DD4BF),
    tertiary = Color(0xFFFBBF24),
    background = Color(0xFF0B1224),
    onBackground = Color(0xFFE5EEF9),
    surface = Color(0xFF14213D),
    onSurface = Color(0xFFE5EEF9),
    surfaceVariant = Color(0xFF203252),
    onSurfaceVariant = Color(0xFFB8C7DC),
    error = Color(0xFFF87171)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = BalochColors) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    BalochTraderApp()
                }
            }
        }
    }
}

private fun toman(value: Long): String =
    NumberFormat.getIntegerInstance(Locale("fa", "IR")).format(value) + " تومان"

@Composable
fun BalochTraderApp() {
    var page by remember { mutableStateOf("خانه") }
    var balance by remember { mutableLongStateOf(20_000_000L) }
    var amountText by remember { mutableStateOf("100000") }
    var dialogType by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("حساب آزمایشی فعال است؛ هیچ اتصال یا معامله واقعی انجام نمی‌شود.") }
    var autoTrade by remember { mutableStateOf(false) }
    var prices by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var priceStatus by remember { mutableStateOf("در حال دریافت قیمت‌ها...") }
    var lastPriceUpdate by remember { mutableStateOf("") }
    var selectedCoin by remember { mutableStateOf("BTC") }
    val appContext = LocalContext.current
    val preferences = remember { appContext.getSharedPreferences("baloch_trader", android.content.Context.MODE_PRIVATE) }
    var transactions by remember { mutableStateOf(loadTransactions(preferences)) }

    LaunchedEffect(Unit) {
        while (true) {
            try {
                val result = withContext(Dispatchers.IO) { loadBitpinPrices() }
                prices = result
                priceStatus = if (result.isEmpty()) "قیمت‌ها دریافت نشد؛ برای تلاش دوباره چند لحظه صبر کنید." else "قیمت‌ها از بازار عمومی بیت‌پین دریافت شد."
                lastPriceUpdate = java.text.SimpleDateFormat("HH:mm:ss", Locale("fa", "IR")).format(java.util.Date())
            } catch (e: Exception) {
                priceStatus = "دریافت قیمت ناموفق بود؛ اتصال اینترنت را بررسی کنید."
            }
            delay(30_000)
        }
    }
    val amount = amountText.toLongOrNull() ?: 0L

    MaterialTheme {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("بلوچ تریدر", style = MaterialTheme.typography.headlineLarge)
            Text("BALOCH TRADER  •  ویژه بیت‌پین", style = MaterialTheme.typography.titleSmall)
            Text("نسخه ۱.۱", style = MaterialTheme.typography.labelSmall)
            Button(onClick = { page = "گزارش معاملات" }, modifier = Modifier.fillMaxWidth()) {
                Text("مشاهده گزارش معاملات")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { page = "خانه" }, label = { Text("حالت دمو") })
                AssistChip(onClick = { message = "اتصال واقعی هنوز راه‌اندازی نشده است." }, label = { Text("بیت‌پین: متصل نیست") })
            }

            if (page == "خانه" || page == "کیف پول") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (page == "خانه") "موجودی آزمایشی" else "موجودی کیف پول", style = MaterialTheme.typography.titleMedium)
                        Text(toman(balance), style = MaterialTheme.typography.headlineMedium)
                        Text("این موجودی ساختگی و مخصوص تمرین است.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (page == "خانه" || page == "تحلیل بازار") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("قیمت‌های بازار بیت‌پین", style = MaterialTheme.typography.titleLarge)
                        PriceLine("بیت‌کوین (BTC/IRT)", prices["BTC"])
                        PriceLine("اتریوم (ETH/IRT)", prices["ETH"])
                        PriceLine("سولانا (SOL/IRT)", prices["SOL"])
                        Text(priceStatus, style = MaterialTheme.typography.bodySmall)
                        if (lastPriceUpdate.isNotEmpty()) Text("آخرین به‌روزرسانی: $lastPriceUpdate", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            when (page) {
                "خانه" -> {
                    Text("منوی اصلی", style = MaterialTheme.typography.titleLarge)
                    MenuButton("کیف پول") { page = "کیف پول" }
                    MenuButton("واریز") { dialogType = "واریز" }
                    MenuButton("برداشت") { dialogType = "برداشت" }
                    MenuButton("تحلیل بازار") { page = "تحلیل بازار" }
                    MenuButton("خرید و فروش دمو") { page = "خرید و فروش" }
                    MenuButton("معامله خودکار") { page = "معامله خودکار" }
                    MenuButton("گزارش معاملات") { page = "گزارش معاملات" }
                    MenuButton("تنظیمات") { page = "تنظیمات" }
                }
                "کیف پول" -> {
                    Text("کیف پول آزمایشی", style = MaterialTheme.typography.titleLarge)
                    Button(onClick = { dialogType = "واریز" }, modifier = Modifier.fillMaxWidth()) { Text("واریز آزمایشی") }
                    OutlinedButton(onClick = { dialogType = "برداشت" }, modifier = Modifier.fillMaxWidth()) { Text("برداشت آزمایشی") }
                }
                "تحلیل بازار" -> {
                    Text("تحلیل بازار", style = MaterialTheme.typography.titleLarge)
                    Text("نمادهای هدف: BTC، ETH و SOL")
                    Text(priceStatus, style = MaterialTheme.typography.bodySmall)
                }
                "خرید و فروش" -> {
                    Text("معاملات آزمایشی", style = MaterialTheme.typography.titleLarge)
                    Text("انتخاب ارز")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("BTC", "ETH", "SOL").forEach { coin ->
                            FilterChip(selected = selectedCoin == coin, onClick = { selectedCoin = coin }, label = { Text(coin) })
                        }
                    }
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.filter(Char::isDigit).take(12) },
                        label = { Text("مبلغ معامله به تومان") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = {
                        if (amount > 0 && amount <= balance) {
                            balance -= amount
                            val stamp = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale("fa", "IR")).format(java.util.Date())
                            val record = "خرید دمو | $selectedCoin | ${toman(amount)} | $stamp"
                            transactions = listOf(record) + transactions
                            saveTransactions(preferences, transactions)
                            message = "خرید آزمایشی $selectedCoin به مبلغ ${toman(amount)} ثبت شد و در گزارش معاملات ذخیره شد."
                        } else message = "مبلغ نامعتبر است یا موجودی کافی نیست."
                    }, modifier = Modifier.fillMaxWidth()) { Text("خرید دمو") }
                    OutlinedButton(onClick = {
                        if (amount > 0) message = "فروش دمو فقط در نسخه بعد با دارایی آزمایشی قابل انجام است."
                        else message = "مبلغ معامله را وارد کنید."
                    }, modifier = Modifier.fillMaxWidth()) { Text("فروش دمو") }
                }
                "معامله خودکار" -> {
                    Text("معامله خودکار", style = MaterialTheme.typography.titleLarge)
                    Text("این گزینه فعلاً فقط برای نمایش وضعیت است و هیچ سفارشی ارسال نمی‌کند.")
                    Switch(checked = autoTrade, onCheckedChange = { autoTrade = it }, enabled = false)
                    Text("ربات: غیرفعال تا زمان تکمیل و آزمایش راهبرد")
                }
                "گزارش معاملات" -> {
                    Text("گزارش معاملات", style = MaterialTheme.typography.titleLarge)
                    if (transactions.isEmpty()) {
                        Text("هنوز معامله‌ای در این نسخه ثبت نشده است.")
                    } else {
                        transactions.forEach { item ->
                            Card(Modifier.fillMaxWidth()) {
                                Text(item, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                "تنظیمات" -> {
                    Text("تنظیمات", style = MaterialTheme.typography.titleLarge)
                    Text("حالت فعلی: دمو")
                    Text("صرافی هدف: بیت‌پین")
                    Text("معاملات واقعی و برداشت واقعی: غیرفعال")
                }
            }

            HorizontalDivider()
            Text(message, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { page = "خانه"; message = "به صفحه اصلی برگشتید." }, modifier = Modifier.fillMaxWidth()) {
                Text("بازگشت به منوی اصلی")
            }
            Text("نسخه اولیه آزمایشی • بدون اتصال به حساب و بدون جابه‌جایی پول واقعی", style = MaterialTheme.typography.labelSmall)
        }
    }

    if (dialogType.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { dialogType = "" },
            title = { Text("$dialogType آزمایشی") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("مبلغ را به تومان وارد کنید.")
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.filter(Char::isDigit).take(12) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("مبلغ") },
                        singleLine = true
                    )
                    Text("این عملیات فقط موجودی نمایشی برنامه را تغییر می‌دهد.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        amount <= 0 -> message = "مبلغ واردشده معتبر نیست."
                        dialogType == "واریز" -> {
                            balance += amount
                            message = "واریز آزمایشی ${toman(amount)} انجام شد."
                        }
                        amount > balance -> message = "موجودی آزمایشی کافی نیست."
                        else -> {
                            balance -= amount
                            message = "برداشت آزمایشی ${toman(amount)} انجام شد."
                        }
                    }
                    dialogType = ""
                }) { Text("تأیید آزمایشی") }
            },
            dismissButton = { TextButton(onClick = { dialogType = "" }) { Text("انصراف") } }
        )
    }
}

@Composable
private fun MenuButton(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(label)
    }
}


@Composable
private fun PriceLine(name: String, price: String?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(name, style = MaterialTheme.typography.bodyMedium)
        Text(price ?: "—", style = MaterialTheme.typography.titleMedium)
    }
}

private fun loadTransactions(preferences: SharedPreferences): List<String> {
    return try {
        val array = JSONArray(preferences.getString("transactions", "[]") ?: "[]")
        (0 until array.length()).mapNotNull { array.optString(it).takeIf { value -> value.isNotBlank() } }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveTransactions(preferences: SharedPreferences, items: List<String>) {
    val array = JSONArray()
    items.take(200).forEach { array.put(it) }
    preferences.edit().putString("transactions", array.toString()).apply()
}

private fun loadBitpinPrices(): Map<String, String> {
    val connection = (URL("https://api.bitpin.org/api/v1/mkt/tickers/").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15_000
        readTimeout = 15_000
        setRequestProperty("Accept", "application/json")
        setRequestProperty("User-Agent", "BalochTrader/1.1 Android")
    }
    try {
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        val root = body.trim()
        val rows = mutableListOf<Pair<String, JSONObject>>()
        fun collect(value: Any?, inheritedSymbol: String = "") {
            when (value) {
                is JSONArray -> for (i in 0 until value.length()) collect(value.opt(i), inheritedSymbol)
                is JSONObject -> {
                    val symbol = sequenceOf("symbol", "market", "pair", "ticker", "name")
                        .map { value.optString(it, "") }
                        .firstOrNull { it.isNotBlank() && it != "null" } ?: inheritedSymbol
                    val priceKeys = listOf("price", "last", "last_price", "lastPrice", "close", "last_trade_price")
                    if (priceKeys.any { key ->
                        val raw = value.optString(key, "")
                        raw.isNotBlank() && raw != "null" && raw != "0"
                    }) rows.add(symbol to value)
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val child = value.opt(key)
                        if (child is JSONObject || child is JSONArray) {
                            val childSymbol = if (key.contains("BTC", true) || key.contains("ETH", true) || key.contains("SOL", true)) key else symbol
                            collect(child, childSymbol)
                        }
                    }
                }
            }
        }
        when {
            root.startsWith("[") -> collect(JSONArray(root))
            root.startsWith("{") -> collect(JSONObject(root))
            else -> throw IllegalStateException("پاسخ قیمت نامعتبر است")
        }

        val output = mutableMapOf<String, String>()
        for ((symbolRaw, item) in rows) {
            val symbol = symbolRaw.uppercase().replace("/", "_").replace("-", "_")
            val coin = when {
                symbol.contains("BTC") -> "BTC"
                symbol.contains("ETH") -> "ETH"
                symbol.contains("SOL") -> "SOL"
                else -> continue
            }
            // فقط بازار تومانی را انتخاب می‌کنیم تا قیمت بازار USDT با تومان اشتباه نشود.
            if (!(symbol.contains("IRT") || symbol.contains("TMN") || symbolRaw.isBlank())) continue
            val rawPrice = listOf("price", "last", "last_price", "lastPrice", "close", "last_trade_price")
                .firstNotNullOfOrNull { key ->
                    val raw = item.optString(key, "")
                    raw.takeIf { it.isNotBlank() && it != "null" && it != "0" }
                } ?: continue
            val number = rawPrice.replace(",", "").toDoubleOrNull() ?: continue
            if (number <= 0.0) continue
            output[coin] = NumberFormat.getNumberInstance(Locale("fa", "IR")).format(number)
        }
        return output
    } finally {
        connection.disconnect()
    }
}
