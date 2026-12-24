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
        Text("نسخه ۱.۳ — اتصال امن به رمزینکس")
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
                connectionStatus = "در حال بررسی اینترنت..."
                message = "این آزمایش فقط دسترسی عمومی به بازار رمزینکس را بررسی می‌کند؛ ورود به حساب را آزمایش نمی‌کند."
                Thread {
                    var status = "ناموفق"
                    var detail = "دسترسی عمومی به رمزینکس برقرار نشد؛ اینترنت را بررسی کنید."
                    var conn: HttpURLConnection? = null
                    try {
                        conn = (URL("https://publicapi.ramzinex.com/exchange/api/v1.0/exchange/pairs")
                            .openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 12000
                            readTimeout = 12000
                            setRequestProperty("Accept", "application/json")
                        }
                        val code = conn.responseCode
                        if (code in 200..299) {
                            status = "دسترسی عمومی برقرار است"
                            detail = "ارتباط اینترنتی با بازار رمزینکس برقرار شد. این نتیجه به معنی تأیید کلید API یا IP مجاز نیست."
                        } else {
                            detail = "سرویس عمومی رمزینکس پاسخ HTTP $code داد."
                        }
                    } catch (_: Exception) {
                        detail = "ارتباط با سرویس عمومی برقرار نشد؛ اینترنت یا محدودیت شبکه را بررسی کنید."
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
        ) { Text(if (isChecking) "در حال بررسی..." else "بررسی اینترنت رمزینکس") }

        HorizontalDivider()
        Text("وضعیت ارتباط: $connectionStatus")
        Text("قیمت لحظه‌ای: پس از تکمیل اتصال دریافت می‌شود")
        Text("احراز هویت حساب: هنوز انجام نشده")
        Text("معامله واقعی: غیرفعال")
        Text("حالت ایمن: هیچ سفارشی ثبت نمی‌شود و برداشت غیرفعال است.")
    }
}
