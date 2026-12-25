package com.nb5259508531.bluetrader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { BlueTraderApp() } }
    }
}


private fun findNumericPrice(value: Any?): String? {
    val priceKeys = listOf(
        "last_price", "lastPrice", "last", "price",
        "sell", "buy", "close", "last_trade_price", "lastTradePrice"
    )
    when (value) {
        is JSONObject -> {
            for (key in priceKeys) {
                val candidate = value.opt(key)
                if (candidate is Number) return candidate.toString()
                if (candidate is String && candidate.toDoubleOrNull() != null) return candidate
            }
            val keys = value.keys()
            while (keys.hasNext()) {
                val found = findNumericPrice(value.opt(keys.next()))
                if (found != null) return found
            }
        }
        is JSONArray -> {
            for (index in 0 until value.length()) {
                val found = findNumericPrice(value.opt(index))
                if (found != null) return found
            }
        }
    }
    return null
}

private fun findPairPrice(value: Any?, base: String, quote: String): String? {
    when (value) {
        is JSONObject -> {
            val text = value.toString()
            val hasBase = text.contains(base, ignoreCase = true)
            val hasQuote = text.contains(quote, ignoreCase = true)
            val hasPairId = value.has("id") || value.has("pair_id") || value.has("pairId")
            if (hasBase && hasQuote && hasPairId) {
                val price = findNumericPrice(value)
                if (price != null) return price
            }
            val keys = value.keys()
            while (keys.hasNext()) {
                val found = findPairPrice(value.opt(keys.next()), base, quote)
                if (found != null) return found
            }
        }
        is JSONArray -> {
            for (index in 0 until value.length()) {
                val found = findPairPrice(value.opt(index), base, quote)
                if (found != null) return found
            }
        }
    }
    return null
}

private fun extractMarketPrices(body: String): String {
    val trimmed = body.trimStart()
    val root: Any = when {
        trimmed.startsWith("{") -> JSONObject(body)
        trimmed.startsWith("[") -> JSONArray(body)
        else -> return "پاسخ بازار قالب JSON شناخته‌شده ندارد."
    }

    val lines = mutableListOf<String>()
    for (base in listOf("BTC", "ETH", "SOL")) {
        val quote = listOf("IRT", "IRR").firstOrNull { findPairPrice(root, base, it) != null }
        if (quote != null) {
            val price = findPairPrice(root, base, quote)
            if (price != null) lines.add("$base/$quote: $price")
        }
    }
    return if (lines.isNotEmpty()) {
        lines.joinToString("\n")
    } else {
        "بازار: پاسخ عمومی دریافت شد، اما قیمت BTC/ETH/SOL از ساختار فعلی قابل استخراج نبود. نمونه پاسخ: " +
            body.take(350).replace("\\s+".toRegex(), " ")
    }
}

@Composable
fun BlueTraderApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var apiKey by remember { mutableStateOf("") }
    var secretKey by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("کلیدهای API را وارد و ذخیره کنید؛ سپس احراز هویت را آزمایش کنید.") }
    var connectionStatus by remember { mutableStateOf("بررسی نشده") }
    var keysSaved by remember { mutableStateOf(false) }
    var isChecking by remember { mutableStateOf(false) }
    var diagnosticReport by remember { mutableStateOf("هنوز گزارشی ثبت نشده است.") }
    var marketPrice by remember { mutableStateOf("در حال دریافت قیمت عمومی...") }
    var marketStatus by remember { mutableStateOf("اتصال مستقل از API Key") }

    fun securePrefs() = run {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            "blue_trader_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    LaunchedEffect("public_market_feed") {
        while (true) {
            val result = withContext(Dispatchers.IO) {
                var connection: HttpURLConnection? = null
                try {
                    val url = URL("https://publicapi.ramzinex.com/exchange/api/v1.0/exchange/pairs")
                    connection = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 15000
                        readTimeout = 15000
                        setRequestProperty("Accept", "application/json")
                    }
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        "خطای HTTP $code در خوراک عمومی"
                    } else {
                        val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        extractMarketPrices(body)
                    }
                } catch (e: Exception) {
                    "دریافت ناموفق: ${e.javaClass.simpleName}"
                } finally {
                    connection?.disconnect()
                }
            }
            marketPrice = result
            marketStatus = if (result.startsWith("خطا") || result.startsWith("دریافت") || result.startsWith("بازار")) {
                "خوراک عمومی در دسترس نیست"
            } else {
                "آخرین داده از بازار عمومی رمزینکس"
            }
            delay(15000)
        }
    }

    LaunchedEffect(Unit) {
        try {
            val prefs = securePrefs()
            keysSaved = !prefs.getString("api_key", "").isNullOrBlank() &&
                !prefs.getString("secret_key", "").isNullOrBlank()
            if (keysSaved) {
                apiKey = prefs.getString("api_key", "") ?: ""
                secretKey = prefs.getString("secret_key", "") ?: ""
                message = "کلیدهای قبلی به‌صورت رمزگذاری‌شده روی گوشی پیدا شدند."
            }
        } catch (_: Exception) {
            message = "خواندن کلیدهای ذخیره‌شده ممکن نشد؛ کلیدها را دوباره وارد کنید."
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("بلو تریدر", style = MaterialTheme.typography.headlineMedium)
        Text("نسخه ۲.۴ — بازار عمومی مستقل و بررسی اتصال حساب")
        Text("حالت ایمن: فقط احراز هویت و خواندن اطلاعات؛ ثبت سفارش و برداشت غیرفعال است.")

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        OutlinedTextField(
            value = secretKey,
            onValueChange = { secretKey = it },
            label = { Text("Secret Key") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )

        Button(
            enabled = !isChecking,
            onClick = {
                if (apiKey.isBlank() || secretKey.isBlank()) {
                    message = "هر دو کادر API Key و Secret را تکمیل کنید."
                } else {
                    try {
                        val prefs = securePrefs()
                        val saved = prefs.edit()
                            .putString("api_key", apiKey.trim())
                            .putString("secret_key", secretKey.trim())
                            .commit()
                        keysSaved = saved &&
                            prefs.getString("api_key", null) == apiKey.trim() &&
                            prefs.getString("secret_key", null) == secretKey.trim()
                        message = if (keysSaved) {
                            "ذخیره امن موفق بود. کلیدها فقط روی همین گوشی رمزگذاری می‌شوند."
                        } else {
                            "ذخیره‌سازی تأیید نشد؛ دوباره تلاش کنید."
                        }
                    } catch (_: Exception) {
                        keysSaved = false
                        message = "ذخیره امن ناموفق بود. کلیدها را دوباره وارد کنید."
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("ذخیره امن کلیدها") }

        Text(if (keysSaved) "وضعیت کلیدها: ذخیره‌شده روی گوشی" else "وضعیت کلیدها: ذخیره نشده")
        Text(message, style = MaterialTheme.typography.bodyMedium)

        Button(
            enabled = diagnosticReport != "هنوز گزارشی ثبت نشده است.",
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("گزارش فنی بلو تریدر", diagnosticReport))
                Toast.makeText(context, "گزارش فنی کپی شد؛ کلیدها و رمزها در آن نیستند.", Toast.LENGTH_LONG).show()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("کپی گزارش فنی برای ارسال") }

        Button(
            enabled = !isChecking && keysSaved,
            onClick = {
                isChecking = true
                connectionStatus = "در حال احراز هویت..."
                message = "درخواست امن getToken به میزبان خصوصی رمزینکس ارسال می‌شود. کلیدها در پیام خطا نمایش داده نمی‌شوند."
                val key = apiKey.trim()
                val secret = secretKey.trim()
                Thread {
                    var status = "ناموفق"
                    var detail = "احراز هویت انجام نشد."
                    var report = ""
                    var conn: HttpURLConnection? = null
                    try {
                        val url = URL("https://ramzinex.com/exchange/api/v1.0/exchange/auth/api_key/getToken")
                        conn = (url.openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 20000
                            readTimeout = 20000
                            doOutput = true
                            setRequestProperty("Accept", "application/json")
                            setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        }
                        val body = JSONObject()
                            .put("api_key", key)
                            .put("secret", secret)
                            .toString()
                        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val code = conn.responseCode
                        val contentType = conn.contentType ?: "نامشخص"
                        // Capture response-side diagnostics only; never log credentials or request body.
                        fun header(vararg names: String): String {
                            for (name in names) {
                                val value = conn.getHeaderField(name)
                                if (!value.isNullOrBlank()) return value.take(180)
                            }
                            return "ندارد"
                        }
                        val requestId = header("X-Request-ID", "X-Request-Id", "Request-Id", "X-Correlation-ID", "X-Trace-ID")
                        val serverHeader = header("Server")
                        val viaHeader = header("Via")
                        val edgeHeader = header("X-Sotoon", "X-Cache", "CF-Ray", "X-CDN")
                        val responseText = try {
                            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                        } catch (_: Exception) {
                            ""
                        }

                        if (code in 200..299) {
                            val json = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
                            val data = json.optJSONObject("data")
                            val token = data?.optString("token")?.takeIf { !it.isNullOrBlank() && it != "null" }
                                ?: json.optString("token").takeIf { it.isNotBlank() && it != "null" }
                            if (!token.isNullOrBlank()) {
                                securePrefs().edit().putString("auth_token", token).apply()
                                status = "احراز هویت موفق"
                                detail = "رمزینکس توکن ورود را تأیید کرد. توکن به‌صورت رمزگذاری‌شده روی گوشی نگهداری می‌شود؛ هیچ سفارشی ثبت نشده است."
                            } else {
                                detail = "پاسخ HTTP $code دریافت شد، اما توکن در قالب مورد انتظار نبود (نوع پاسخ: $contentType)."
                            }
                        } else {
                            val looksLikeCdn = responseText.contains("SotoonCDN", ignoreCase = true) ||
                                responseText.contains("<html", ignoreCase = true) ||
                                contentType.contains("text/html", ignoreCase = true)
                            detail = when {
                                code == 403 && looksLikeCdn -> {
                                    val safeExcerpt = responseText
                                        .replace(Regex("<[^>]*>"), " ")
                                        .replace(Regex("\\s+"), " ")
                                        .let { text -> if (key.isNotBlank()) text.replace(key, "[API_KEY]") else text }
                                        .let { text -> if (secret.isNotBlank()) text.replace(secret, "[SECRET]") else text }
                                        .take(350)
                                    "HTTP 403 از لایه وب/CDN دریافت شد. نوع پاسخ: $contentType؛ Server: $serverHeader؛ Request-ID: $requestId؛ Via: $viaHeader؛ Edge: $edgeHeader؛ متن پاسخ: $safeExcerpt. این خطا به‌تنهایی اشتباه بودن API Key را ثابت نمی‌کند."
                                }
                                code == 403 -> {
                                    val safeExcerpt = responseText
                                        .replace(Regex("<[^>]*>"), " ")
                                        .replace(Regex("\\s+"), " ")
                                        .let { text -> if (key.isNotBlank()) text.replace(key, "[API_KEY]") else text }
                                        .let { text -> if (secret.isNotBlank()) text.replace(secret, "[SECRET]") else text }
                                        .take(500)
                                    "HTTP 403 دریافت شد. نوع پاسخ: $contentType؛ Server: $serverHeader؛ Request-ID: $requestId؛ Via: $viaHeader؛ Edge: $edgeHeader؛ متن پاسخ: $safeExcerpt"
                                }
                                code == 401 || code == 400 -> {
                                    val safeExcerpt = responseText
                                        .replace(Regex("<[^>]*>"), " ")
                                        .replace(Regex("\\s+"), " ")
                                        .let { text -> if (key.isNotBlank()) text.replace(key, "[API_KEY]") else text }
                                        .let { text -> if (secret.isNotBlank()) text.replace(secret, "[SECRET]") else text }
                                        .take(500)
                                    "رمزینکس HTTP $code برگرداند. جزئیات پاسخ: $safeExcerpt"
                                }
                                else ->
                                    "رمزینکس HTTP $code برگرداند (نوع پاسخ: $contentType)."
                            }
                        }
                    } catch (e: Exception) {
                        detail = "ارتباط با میزبان خصوصی رمزینکس برقرار نشد: ${e.javaClass.simpleName}. کلیدها ارسال یا نمایش داده نمی‌شوند."
                    } finally {
                        conn?.disconnect()
                    }
                    report = """
بلو تریدر ۲.۴ - گزارش تشخیصی
زمان ثبت گزارش (میلی‌ثانیه): ${System.currentTimeMillis()}
میزبان: ramzinex.com
مسیر: /exchange/api/v1.0/exchange/auth/api_key/getToken
نتیجه: ${status}
جزئیات: ${detail}
""".trimIndent()
                    // Report contains response diagnostics only; never API credentials or tokens.
                    mainHandler.post {
                        connectionStatus = status
                        message = detail
                        diagnosticReport = report
                        isChecking = false
                    }
                }.start()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (isChecking) "در حال بررسی..." else "آزمایش احراز هویت رمزینکس") }

        HorizontalDivider()
        Text("وضعیت احراز هویت: $connectionStatus")
        Text("قیمت‌های لحظه‌ای بازار:\n$marketPrice", style = MaterialTheme.typography.titleMedium)
        Text(marketStatus, style = MaterialTheme.typography.bodySmall)
        Text("دریافت قیمت عمومی بدون API Key و مستقل از احراز هویت انجام می‌شود.")
        Text("معامله واقعی: غیرفعال")
        Text("برداشت: غیرفعال")
        Text("نکته امنیتی: کلیدها و توکن در پیام‌های خطا یا صفحه نمایش داده نمی‌شوند.")
    }
}
