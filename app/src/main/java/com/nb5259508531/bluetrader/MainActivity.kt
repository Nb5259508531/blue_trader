package com.nb5259508531.bluetrader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.launch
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

private suspend fun bitpinConnect(apiKey: String, secretKey: String): String = withContext(Dispatchers.IO) {
    fun request(url: String, method: String, body: String? = null, bearer: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 20000
            c.readTimeout = 20000
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("Content-Type", "application/json")
            if (bearer != null) c.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException("بیت‌پین پاسخ HTTP $code داد: " + response.take(240))
            response
        } finally { c.disconnect() }
    }
    val authBody = JSONObject().put("api_key", apiKey).put("secret_key", secretKey).toString()
    val auth = JSONObject(request("https://api.bitpin.org/api/v1/usr/authenticate/", "POST", authBody))
    val access = auth.optString("access").ifBlank { auth.optString("access_token") }
        .ifBlank { throw IllegalStateException("توکن دسترسی در پاسخ بیت‌پین پیدا نشد.") }
    request("https://api.bitpin.org/api/v1/wlt/wallets/", "GET", bearer = access)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Navy, surface = Panel)) { BlueTraderApp() } }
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

@Composable
private fun BlueTraderApp() {
    var coins by remember { mutableStateOf(emptyList<Coin>()) }
    var marketStatus by remember { mutableStateOf("در حال اتصال به بازار عمومی بیت‌پین…") }
    var selected by remember { mutableStateOf("BTC/IRT") }
    var cash by remember { mutableDoubleStateOf(20_000_000.0) }
    var amountText by remember { mutableStateOf("1000000") }
    var walletAmountText by remember { mutableStateOf("500000") }
    var walletMessage by remember { mutableStateOf("واریز و برداشت فقط در کیف پول آزمایشی ثبت می‌شود.") }
    val holdings = remember { mutableStateMapOf<String, Double>() }
    val costBasis = remember { mutableStateMapOf<String, Double>() }
    val botEntryPrices = remember { mutableStateMapOf<String, Double>() }
    val botPeakPrices = remember { mutableStateMapOf<String, Double>() }
    val trades = remember { mutableStateListOf<DemoTrade>() }
    val historyPrices = remember { mutableStateMapOf<String, SnapshotStateList<Double>>() }
    var tab by remember { mutableIntStateOf(0) }
    val appContext = androidx.compose.ui.platform.LocalContext.current
    var apiKeyInput by remember { mutableStateOf("") }
    var secretKeyInput by remember { mutableStateOf("") }
    var bitpinStatus by remember { mutableStateOf("حساب واقعی هنوز بررسی نشده است") }
    var bitpinWalletJson by remember { mutableStateOf("") }
    var bitpinBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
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

    LaunchedEffect(botOn, selected) {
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
                    val botCoin = fresh.firstOrNull { it.symbol == selected }
                    if (botOn && botCoin != null) {
                        val samples = historyPrices[selected]?.toList() ?: emptyList()
                        val now = System.currentTimeMillis()
                        val owned = holdings[selected] ?: 0.0
                        val entry = botEntryPrices[selected] ?: 0.0
                        val peak = max(botPeakPrices[selected] ?: botCoin.price, botCoin.price)
                        botPeakPrices[selected] = peak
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
                                holdings[selected] = qty
                                costBasis[selected] = (costBasis[selected] ?: 0.0) + buyAmount
                                botEntryPrices[selected] = botCoin.price
                                botPeakPrices[selected] = botCoin.price
                                trades.add(0, DemoTrade("خرید خودکار دمو", selected, buyAmount, botCoin.price, SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date())))
                                botLastAction = "خرید سیگنال‌دار ${fmt.format(buyAmount)} تومان از $selected؛ RSI=${fmt.format(rsi)}"
                                botStatus = "خرید دمو ثبت شد؛ حد سود ۱٫۵٪ و حد ضرر ۰٫۸٪ فعال است"
                                lastBotActionAt = now
                            } else if (sellSignal) {
                                val proceeds = owned * botCoin.price
                                cash += proceeds
                                holdings[selected] = 0.0
                                costBasis[selected] = 0.0
                                botEntryPrices.remove(selected)
                                botPeakPrices.remove(selected)
                                trades.add(0, DemoTrade("فروش خودکار دمو", selected, proceeds, botCoin.price, SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()).format(Date())))
                                botLastAction = "فروش خودکار $selected؛ بازده ${fmt.format(changeFromEntry)}٪"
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
                    } else if (!botOn) {
                        botStatus = "ربات خاموش است"
                    }
                } else marketStatus = "پاسخ دریافت شد؛ نمادهای موردنظر در خروجی نبودند."
            } catch (e: Exception) {
                marketStatus = "خطای دریافت قیمت: ${e.message ?: "شبکه"}"
            }
            delay(15000)
        }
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
        NavigationBar(containerColor = Panel) {
            listOf("خانه", "بازار", "کیف پول", "معاملات", "ربات", "گزارشات").forEachIndexed { index, label ->
                NavigationBarItem(selected = tab == index, onClick = { tab = index }, icon = { Text(listOf("⌂", "↗", "▣", "↔", "⚙", "▤")[index], fontSize = 18.sp) }, label = { Text(label, fontSize = 10.sp) })
            }
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("بلوچ تریدر", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("نسخه ۳.۵ • بیت‌پین • حالت دمو", color = Mint, fontSize = 12.sp)
                    }
                    Image(painter = painterResource(id = R.drawable.baloch_trader_logo), contentDescription = "آیکن بلوچ تریدر", modifier = Modifier.size(64.dp))
                }
            }
            item { CardBox {
                Text("ارزش کل حساب آزمایشی", color = Muted)
                Text("${fmt.format(total)} تومان", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("نقد دمو: ${fmt.format(cash)}", color = Mint)
                    Text("سود/زیان: ${fmt.format(pnl)}", color = if (pnl >= 0) Mint else Color(0xFFFF7777))
                }
                Text("دارایی‌ها: ${fmt.format(currentValue)} تومان", color = Muted, fontSize = 12.sp)
            } }
            item { CardBox {
                Text("وضعیت بازار", color = Gold, fontWeight = FontWeight.Bold)
                Text(marketStatus, color = Color.White)
                Text("آخرین بروزرسانی: $lastUpdate • تازه‌سازی هر ۱۵ ثانیه", color = Muted, fontSize = 11.sp)
                Text("قیمت‌ها عمومی هستند و به کلید API نیاز ندارند.", color = Muted, fontSize = 11.sp)
            } }
            if (tab == 1 || tab == 0) {
                item { Text("قیمت‌های بازار", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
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
            if (tab == 4) {
                item { CardBox {
                    Text("اتصال حساب واقعی بیت‌پین", color = Gold, fontWeight = FontWeight.Bold)
                    Text("کلیدها فقط داخل حافظه خصوصی و رمزگذاری‌شده همین گوشی ذخیره می‌شوند؛ به گیت‌هاب ارسال نمی‌شوند.", color = Muted, fontSize = 11.sp)
                    OutlinedTextField(value = apiKeyInput, onValueChange = { apiKeyInput = it }, label = { Text("API Key بیت‌پین") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = secretKeyInput, onValueChange = { secretKeyInput = it }, label = { Text("Secret Key بیت‌پین") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        if (apiKeyInput.isBlank() || secretKeyInput.isBlank()) {
                            bitpinStatus = "ابتدا هر دو کلید API را وارد کنید."
                        } else {
                            bitpinBusy = true
                            bitpinStatus = "در حال بررسی کلیدها و دریافت کیف پول بیت‌پین…"
                            scope.launch {
                                try {
                                    val wallet = bitpinConnect(apiKeyInput.trim(), secretKeyInput.trim())
                                    val masterKey = MasterKey.Builder(appContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                                    val prefs = EncryptedSharedPreferences.create(
                                        appContext, "bitpin_secure_keys", masterKey,
                                        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                                        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                                    )
                                    prefs.edit().putString("api_key", apiKeyInput.trim()).putString("secret_key", secretKeyInput.trim()).apply()
                                    bitpinWalletJson = runCatching { JSONObject(wallet).toString(2) }.getOrElse { wallet }
                                    bitpinStatus = "اتصال موفق؛ پاسخ کیف پول واقعی از بیت‌پین دریافت شد."
                                } catch (e: Exception) {
                                    bitpinWalletJson = ""
                                    bitpinStatus = "اتصال ناموفق: ${e.message ?: "خطای نامشخص"}"
                                } finally { bitpinBusy = false }
                            }
                        }
                    }, enabled = !bitpinBusy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (bitpinBusy) "در حال بررسی…" else "بررسی اتصال و دریافت موجودی")
                    }
                    Text(bitpinStatus, color = if (bitpinWalletJson.isNotBlank()) Mint else Gold, fontSize = 12.sp)
                    if (bitpinWalletJson.isNotBlank()) {
                        Text("پاسخ کیف پول واقعی بیت‌پین", color = Color.White, fontWeight = FontWeight.Bold)
                        Text(bitpinWalletJson, color = Mint, fontSize = 11.sp)
                    }
                    Text("این نسخه فقط اتصال و خواندن کیف پول را آزمایش می‌کند؛ هیچ سفارش واقعی ارسال نمی‌شود.", color = Gold, fontSize = 11.sp)
                } }
                item { CardBox {
                    Text("ربات معامله‌گر آزمایشی", color = Gold, fontWeight = FontWeight.Bold)
                    Text("ربات فقط در حساب آزمایشی کار می‌کند و هیچ سفارش واقعی به بیت‌پین نمی‌فرستد.", color = Muted)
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
