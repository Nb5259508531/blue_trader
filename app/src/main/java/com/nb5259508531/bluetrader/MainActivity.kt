package com.nb5259508531.bluetrader

import android.os.Bundle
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
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { BlueTraderApp() } }
    }
}

@Composable
fun BlueTraderApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var apiKey by remember { mutableStateOf("") }
    var secretKey by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("کلیدها را وارد و دکمه ذخیره را لمس کنید.") }
    var connectionStatus by remember { mutableStateOf("بررسی نشده") }
    var keysSaved by remember { mutableStateOf(false) }
    var isChecking by remember { mutableStateOf(false) }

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

    LaunchedEffect(Unit) {
        try {
            val prefs = securePrefs()
            keysSaved = !prefs.getString("api_key", "").isNullOrBlank() &&
                !prefs.getString("secret_key", "").isNullOrBlank()
            if (keysSaved) {
                apiKey = prefs.getString("api_key", "") ?: ""
                secretKey = prefs.getString("secret_key", "") ?: ""
                message = "کلیدهای قبلی در حافظه رمزگذاری‌شده گوشی پیدا شدند."
            }
        } catch (_: Exception) {
            message = "خواندن کلیدهای ذخیره‌شده ممکن نشد؛ دوباره وارد کنید."
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("بلو تریدر", style = MaterialTheme.typography.headlineMedium)
        Text("نسخه ۱.۴ — عیب‌یابی اتصال رمزینکس")
        Text("سرمایه آزمایشی: ۲٬۰۰۰٬۰۰۰ تومان")
        Text("ریسک: متوسط")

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
                        val verified = saved &&
                            prefs.getString("api_key", null) == apiKey.trim() &&
                            prefs.getString("secret_key", null) == secretKey.trim()
                        keysSaved = verified
                        message = if (verified) {
                            "ذخیره موفق: هر دو کلید به‌صورت رمزگذاری‌شده روی گوشی ثبت شدند."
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

        OutlinedButton(
            enabled = !isChecking,
            onClick = {
                isChecking = true
                connectionStatus = "در حال بررسی دسترسی عمومی..."
                message = "این آزمایش فقط بازار عمومی را بررسی می‌کند و هیچ‌یک از کلیدهای شما را ارسال نمی‌کند."
                Thread {
                    var status = "ناموفق"
                    var detail = "پاسخی از سرویس عمومی دریافت نشد."
                    var conn: HttpURLConnection? = null
                    try {
                        conn = (URL("https://publicapi.ramzinex.com/exchange/api/v1.0/exchange/pairs")
                            .openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 15000
                            readTimeout = 15000
                            setRequestProperty("Accept", "application/json")
                            instanceFollowRedirects = true
                        }
                        val code = conn.responseCode
                        val responseText = try {
                            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(700) }.orEmpty()
                        } catch (_: Exception) {
                            ""
                        }
                        val server = conn.getHeaderField("Server") ?: "نامشخص"
                        val requestId = conn.getHeaderField("cf-ray")
                            ?: conn.getHeaderField("x-request-id")
                            ?: "ارائه نشد"
                        if (code in 200..299) {
                            status = "دسترسی عمومی برقرار است"
                            detail = "بازار عمومی پاسخ موفق داد (HTTP $code). این نتیجه فقط دسترسی قیمت‌ها را تأیید می‌کند؛ کلید API و دسترسی حساب هنوز آزمایش نشده‌اند."
                        } else if (code == 403) {
                            detail = "سرور یا دروازه شبکه درخواست عمومی را با HTTP 403 رد کرد. این آزمایش کلیدهای شما را ارسال نکرده؛ بنابراین 403 به‌تنهایی نشانه اشتباه بودن API Key یا Secret نیست. سرور: $server | شناسه درخواست: $requestId" +
                                if (responseText.isNotBlank()) "\nپاسخ سرور: $responseText" else ""
                        } else {
                            detail = "سرویس عمومی پاسخ HTTP $code داد. سرور: $server | شناسه درخواست: $requestId" +
                                if (responseText.isNotBlank()) "\nپاسخ سرور: $responseText" else ""
                        }
                    } catch (e: Exception) {
                        detail = "خطای شبکه: ${e.javaClass.simpleName}: ${e.message ?: "بدون جزئیات"}. اینترنت یا دسترسی شبکه به دامنه رمزینکس را بررسی کنید."
                    } finally {
                        conn?.disconnect()
                    }
                    mainHandler.post {
                        connectionStatus = status
                        message = detail
                        isChecking = false
                    }
                }.start()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (isChecking) "در حال بررسی..." else "آزمایش دسترسی عمومی رمزینکس") }

        HorizontalDivider()
        Text("وضعیت دسترسی عمومی: $connectionStatus")
        Text("قیمت لحظه‌ای: پس از موفقیت دسترسی عمومی قابل دریافت است")
        Text("احراز هویت حساب: هنوز آزمایش نشده")
        Text("معامله واقعی: غیرفعال")
        Text("حالت ایمن: هیچ سفارشی ثبت نمی‌شود و برداشت غیرفعال است.")
        Text(
            "توجه: این نسخه فقط خطای دسترسی عمومی را دقیق‌تر گزارش می‌کند. تا زمانی که روش رسمی احراز هویت حساب با مستندات قطعی تطبیق داده و جداگانه آزمایش نشود، اتصال حساب و معامله فعال نخواهد شد.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
