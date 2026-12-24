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
import org.json.JSONObject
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
    var message by remember { mutableStateOf("برای شروع، کلید API و Secret را وارد کنید.") }
    var connectionStatus by remember { mutableStateOf("متصل نیست") }
    var isConnecting by remember { mutableStateOf(false) }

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
            apiKey = prefs.getString("api_key", "") ?: ""
            secretKey = prefs.getString("secret_key", "") ?: ""
            if (apiKey.isNotBlank() && secretKey.isNotBlank()) {
                message = "کلیدهای ذخیره‌شده پیدا شدند. برای بررسی اتصال دکمه را بزنید."
            }
        } catch (_: Exception) {
            message = "خواندن اطلاعات ذخیره‌شده ناموفق بود. کلیدها را دوباره وارد کنید."
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("بلو تریدر", style = MaterialTheme.typography.headlineMedium)
        Text("اتصال امن به رمزینکس")
        Text("سرمایه اولیه: ۲٬۰۰۰٬۰۰۰ تومان")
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
            enabled = !isConnecting,
            onClick = {
                if (apiKey.isBlank() || secretKey.isBlank()) {
                    message = "هر دو کادر API Key و Secret باید تکمیل شوند."
                } else {
                    isConnecting = true
                    connectionStatus = "در حال بررسی..."
                    message = "اطلاعات به‌صورت رمزگذاری‌شده ذخیره می‌شوند؛ در حال بررسی ورود به رمزینکس..."
                    val key = apiKey.trim()
                    val secret = secretKey.trim()
                    try {
                        securePrefs().edit()
                            .putString("api_key", key)
                            .putString("secret_key", secret)
                            .apply()
                    } catch (_: Exception) {
                        isConnecting = false
                        message = "ذخیره امن ناموفق بود. فضای ذخیره‌سازی گوشی را بررسی کنید."
                        return@Button
                    }

                    Thread {
                        var status = "اتصال ناموفق"
                        var detail = "ارتباط با رمزینکس برقرار نشد. اینترنت را بررسی و دوباره تلاش کنید."
                        var token: String? = null
                        var httpCode = -1
                        try {
                            val url = URL("https://ramzinex.com/exchange/api/v1.0/exchange/auth/api_key/getToken")
                            val conn = (url.openConnection() as HttpURLConnection).apply {
                                requestMethod = "POST"
                                connectTimeout = 15000
                                readTimeout = 15000
                                doOutput = true
                                setRequestProperty("Accept", "application/json")
                                setRequestProperty("Content-Type", "application/json")
                                setRequestProperty("x-api-key", key)
                            }
                            val body = JSONObject().put("api_key", key).put("secret", secret).toString()
                            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                            httpCode = conn.responseCode
                            val stream = if (httpCode in 200..299) conn.inputStream else conn.errorStream
                            val responseText = stream?.bufferedReader()?.use { it.readText() } ?: ""
                            if (httpCode in 200..299) {
                                val json = JSONObject(responseText)
                                val data = json.optJSONObject("data")
                                token = data?.optString("token")?.takeIf { it.isNotBlank() }
                                    ?: json.optString("token").takeIf { it.isNotBlank() }
                                if (token != null) {
                                    securePrefs().edit().putString("access_token", token).apply()
                                    status = "متصل"
                                    detail = "ورود به رمزینکس موفق بود. کلیدها و توکن به‌صورت رمزگذاری‌شده ذخیره شدند."
                                } else {
                                    detail = "پاسخ رمزینکس توکن ورود نداشت؛ قالب پاسخ یا اعتبار کلیدها نیاز به بررسی دارد."
                                }
                            } else {
                                detail = when (httpCode) {
                                    401, 403 -> "رمزینکس دسترسی را نپذیرفت (کد $httpCode). کلید، Secret و محدودیت IP را بررسی کنید."
                                    else -> "پاسخ رمزینکس کد $httpCode بود. بعداً دوباره تلاش کنید."
                                }
                            }
                            conn.disconnect()
                        } catch (_: Exception) {
                            detail = "ارتباط امن با رمزینکس برقرار نشد. اینترنت یا دسترسی شبکه را بررسی کنید."
                        }
                        mainHandler.post {
                            connectionStatus = status
                            message = detail
                            isConnecting = false
                        }
                    }.start()
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isConnecting) "در حال اتصال..." else "ذخیره و آزمایش اتصال")
        }

        Text(message, style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider()
        Text("وضعیت اتصال: $connectionStatus")
        Text("قیمت لحظه‌ای: پس از اتصال دریافت می‌شود")
        Text("معامله واقعی: غیرفعال")
        Text("حالت ایمن: فقط خواندن؛ هیچ سفارشی ثبت نمی‌شود.")
    }
}
