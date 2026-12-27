package com.nb5259508531.bluetrader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.DecimalFormat
import kotlin.math.max

private data class Coin(val symbol: String, val title: String)
private data class Trade(val side: String, val symbol: String, val amount: Double, val price: Double, val time: String)
private val coins = listOf(
    Coin("BTC_IRT", "بیت‌کوین"), Coin("ETH_IRT", "اتریوم"),
    Coin("SOL_IRT", "سولانا"), Coin("USDT_IRT", "تتر")
)
private fun money(v: Double) = DecimalFormat("#,##0.##").format(v)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { BlueTraderApp() } }
    }
}

private fun readPrices(node: Any?, out: MutableMap<String, Double>) {
    if (node is JSONArray) {
        for (i in 0 until node.length()) readPrices(node.opt(i), out)
    } else if (node is JSONObject) {
        val symbol = listOf("symbol", "market", "pair", "ticker_id", "name")
            .firstNotNullOfOrNull { node.optString(it).takeIf { s -> s.isNotBlank() && s != "null" } }
            ?.uppercase()?.replace("-", "_")?.replace("/", "_")
        val keys = listOf("last", "last_price", "lastPrice", "price", "close")
        val p = keys.firstNotNullOfOrNull { k ->
            when (val v = node.opt(k)) {
                is Number -> v.toDouble()
                is String -> v.replace(",", "").toDoubleOrNull()
                else -> null
            }
        }
        if (symbol != null && p != null && p > 0) {
            val coin = coins.firstOrNull { symbol.contains(it.symbol.substringBefore("_")) && (symbol.contains("IRT") || symbol.contains("IRR")) }
            if (coin != null) out[coin.symbol] = p
        }
        val iterator = node.keys()
        while (iterator.hasNext()) {
            val k = iterator.next()
            val v = node.opt(k)
            if (v is JSONObject || v is JSONArray) readPrices(v, out)
            else {
                val normalized = k.uppercase().replace("-", "_").replace("/", "_")
                if (coins.any { it.symbol == normalized }) {
                    val value = when (v) {
                        is Number -> v.toDouble()
                        is String -> v.toDoubleOrNull()
                        else -> null
                    }
                    if (value != null && value > 0) out[normalized] = value
                }
            }
        }
    }
}

private suspend fun getPrices(): Map<String, Double> = withContext(Dispatchers.IO) {
    var c: HttpURLConnection? = null
    try {
        c = (URL("https://api.bitpin.org/api/v1/mkt/tickers/").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 15000; readTimeout = 15000
            setRequestProperty("Accept", "application/json")
        }
        if (c.responseCode !in 200..299) return@withContext emptyMap()
        val body = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root: Any = if (body.trimStart().startsWith("[")) JSONArray(body) else JSONObject(body)
        val result = mutableMapOf<String, Double>()
        readPrices(root, result)
        result
    } catch (_: Exception) { emptyMap() } finally { c?.disconnect() }
}

@Composable
private fun BlueTraderApp() {
    var prices by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var selected by remember { mutableStateOf("BTC_IRT") }
    var cash by remember { mutableDoubleStateOf(20_000_000.0) }
    var holdings by remember { mutableStateOf(mapOf<String, Double>()) }
    var history by remember { mutableStateOf(listOf<Trade>()) }
    var amount by remember { mutableStateOf("100000") }
    var status by remember { mutableStateOf("در حال دریافت قیمت از بیت‌پین…") }
    val price = prices[selected] ?: 0.0
    val assets = holdings.entries.sumOf { it.value * (prices[it.key] ?: 0.0) }
    val total = cash + assets
    LaunchedEffect(Unit) {
        while (true) {
            val p = getPrices()
            if (p.isNotEmpty()) { prices = p; status = "قیمت بازار دریافت شد؛ بروزرسانی هر ۲۰ ثانیه" }
            else status = "قیمت دریافت نشد؛ اتصال اینترنت یا ساختار پاسخ بازار را بررسی کنید."
            delay(20_000)
        }
    }
    fun makeTrade(side: String) {
        val value = amount.toDoubleOrNull()
        if (value == null || value <= 0) { status = "مبلغ معتبر وارد کنید."; return }
        if (price <= 0) { status = "قیمت ارز هنوز دریافت نشده است."; return }
        val quantity = value / price
        val old = holdings[selected] ?: 0.0
        if (side == "خرید") {
            if (value > cash) { status = "موجودی دمو کافی نیست."; return }
            cash -= value
            holdings = holdings + (selected to old + quantity)
        } else {
            if (quantity > old) { status = "دارایی دمو برای فروش کافی نیست."; return }
            cash += value
            holdings = holdings + (selected to max(0.0, old - quantity))
        }
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale("fa")).format(java.util.Date())
        history = listOf(Trade(side, selected, value, price, time)) + history
        status = "معامله $side دمو ثبت شد؛ هیچ سفارش واقعی ارسال نشد."
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("بلو تریدر", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("نسخه ۳.۸  •  بیت‌پین  •  معاملات آزمایشی")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("موجودی دمو", style = MaterialTheme.typography.titleMedium)
                Text(money(cash) + " تومان", style = MaterialTheme.typography.headlineSmall)
                Text("ارزش دارایی‌ها: " + money(assets) + " تومان")
                Text("ارزش کل: " + money(total) + " تومان")
                Text("سود/زیان نسبت به سرمایه اولیه: " + money(total - 20_000_000.0) + " تومان")
            }
        }
        Text("قیمت‌های بازار", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        coins.forEach { coin ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(coin.title + " (" + coin.symbol.substringBefore("_") + ")")
                    Text(prices[coin.symbol]?.let { money(it) + " تومان" } ?: "در انتظار قیمت")
                }
            }
        }
        Text("معامله آزمایشی", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        coins.forEach { coin ->
            Row {
                RadioButton(selected == coin.symbol, onClick = { selected = coin.symbol })
                Text(coin.title, Modifier.padding(top = 12.dp))
            }
        }
        OutlinedTextField(value = amount, onValueChange = { amount = it.filter(Char::isDigit) },
            label = { Text("مبلغ معامله به تومان") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Text("قیمت انتخاب‌شده: " + if (price > 0) money(price) + " تومان" else "ناموجود")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { makeTrade("خرید") }, modifier = Modifier.weight(1f)) { Text("خرید دمو") }
            OutlinedButton(onClick = { makeTrade("فروش") }, modifier = Modifier.weight(1f)) { Text("فروش دمو") }
        }
        Text(status)
        Text("سوابق معاملات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (history.isEmpty()) Text("هنوز معامله‌ای ثبت نشده است.")
        history.take(25).forEach {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(it.side + " " + it.symbol.substringBefore("_") + " • " + it.time)
                    Text("مبلغ: " + money(it.amount) + " تومان")
                    Text("قیمت اجرا: " + money(it.price))
                }
            }
        }
        HorizontalDivider()
        Text("ایمن: این نسخه فقط معاملات فرضی را در حافظه برنامه ثبت می‌کند. اتصال حساب، سفارش واقعی و برداشت وجه وجود ندارد.")
        Text(status, style = MaterialTheme.typography.bodySmall)
    }
}