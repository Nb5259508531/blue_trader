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
    var message by remember { mutableStateOf("کلیدهای API را وارد و ذخیره کنید.") }
    var connectionStatus by remember { mutableStateOf("بررسی نشده") }
    var accountSummary by remember { mutableStateOf("هنوز اطلاعات حساب دریافت نشده است.") }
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
                message = "کلیدهای رمزگذاری‌شده قبلی روی گوشی پیدا شدند."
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
        Text("نسخه آزمایشی ۱.۷ — عیب‌یابی اتصال فقط‌خواندنی رمزینکس")
        OutlinedTextField(
            value = apiKey, onValueChange = { apiKey = it },
            label = { Text("API Key") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, visualTransformation = PasswordVisualTransformation()
        )
        OutlinedTextField(
            value = secretKey, onValueChange = { secretKey = it },
            label = { Text("Secret Key") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, visualTransformation = PasswordVisualTransformation()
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
                        message = if (keysSaved) "کلیدها به‌صورت رمزگذاری‌شده فقط روی همین گوشی ذخیره شدند."
                            else "ذخیره‌سازی تأیید نشد؛ دوباره تلاش کنید."
                    } catch (_: Exception) {
                        keysSaved = false
                        message = "ذخیره امن ناموفق بود."
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("ذخیره امن کلیدها") }

        Text(if (keysSaved) "وضعیت کلیدها: ذخیره‌شده" else "وضعیت کلیدها: ذخیره نشده")
        Text(message)

        Button(
            enabled = !isChecking && keysSaved,
            onClick = {
                isChecking = true
                connectionStatus = "در حال احراز هویت..."
                accountSummary = "در حال دریافت اطلاعات حساب..."
                Thread {
                    var status = "اتصال ناموفق"
                    var detail = "احراز هویت انجام نشد. کلیدها و مجوز Read-only را بررسی کنید."
                    var summary = "موجودی دریافت نشد."
                    try {
                        val prefs = securePrefs()
                        val savedApiKey = prefs.getString("api_key", null)
                            ?: throw IllegalStateException("کلید API ذخیره نشده است")
                        val savedSecret = prefs.getString("secret_key", null)
                            ?: throw IllegalStateException("Secret ذخیره نشده است")

                        val loginUrl = URL("https://ramzinex.com/exchange/api/v1.0/exchange/auth/api_key/getToken")
                        val login = (loginUrl.openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 15000
                            readTimeout = 15000
                            doOutput = true
                            setRequestProperty("Accept", "application/json")
                            setRequestProperty("Content-Type", "application/json")
                            setRequestProperty("x-api-key", savedApiKey)
                        }
                        val loginBody = JSONObject()
                            .put("api_key", savedApiKey)
                            .put("secret", savedSecret)
                            .toString()
                        login.outputStream.use { it.write(loginBody.toByteArray(Charsets.UTF_8)) }
                        val loginCode = login.responseCode
                        val loginText = (if (loginCode in 200..299) login.inputStream else login.errorStream)
                            ?.bufferedReader()?.use { it.readText() } ?: ""
                        login.disconnect()
                        if (loginCode !in 200..299) {
                            val server = login.getHeaderField("Server") ?: "نامشخص"
                            val requestId = login.getHeaderField("cf-ray") ?: login.getHeaderField("x-request-id") ?: "ارائه نشد"
                            val safeBody = loginText.take(500).replace(savedApiKey, "[API KEY پنهان]").replace(savedSecret, "[SECRET پنهان]")
                            throw IllegalStateException("مرحله ورود (getToken) با HTTP $loginCode رد شد. سرور: $server | شناسه درخواست: $requestId | پاسخ: $safeBody")
                        }
                        val loginJson = JSONObject(loginText)
                        val loginData = loginJson.optJSONObject("data")
                        val token = loginData?.optString("token")?.takeIf { it.isNotBlank() }
                            ?: loginJson.optString("token").takeIf { it.isNotBlank() }
                            ?: throw IllegalStateException("پاسخ ورود فاقد توکن معتبر بود.")

                        val fundsUrl = URL("https://ramzinex.com/exchange/api/v1.0/exchange/users/me/funds/summaryDesktop")
                        val funds = (fundsUrl.openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 15000
                            readTimeout = 15000
                            setRequestProperty("Accept", "application/json")
                            setRequestProperty("Authorization2", "Bearer $token")
                            setRequestProperty("x-api-key", savedApiKey)
                        }
                        val fundsCode = funds.responseCode
                        val fundsText = (if (fundsCode in 200..299) funds.inputStream else funds.errorStream)
                            ?.bufferedReader()?.use { it.readText() } ?: ""
                        funds.disconnect()
                        if (fundsCode !in 200..299) {
                            val server = funds.getHeaderField("Server") ?: "نامشخص"
                            val requestId = funds.getHeaderField("cf-ray") ?: funds.getHeaderField("x-request-id") ?: "ارائه نشد"
                            val safeBody = fundsText.take(500).replace(savedApiKey, "[API KEY پنهان]").replace(savedSecret, "[SECRET پنهان]").replace(token, "[TOKEN پنهان]")
                            throw IllegalStateException("ورود موفق بود، اما مرحله دریافت موجودی با HTTP $fundsCode رد شد. سرور: $server | شناسه درخواست: $requestId | پاسخ: $safeBody")
                        }
                        val parsed = JSONObject(fundsText)
                        status = "احراز هویت و دریافت پاسخ حساب موفق"
                        detail = "اطلاعات حساب از رمزینکس دریافت شد. توکن فقط در حافظه موقت برنامه نگهداری و پس از پایان کار دور ریخته می‌شود."
                        summary = parsed.toString(2)
                    } catch (e: Exception) {
                        detail = e.message ?: "خطای نامشخص در اتصال حساب"
                    }
                    mainHandler.post {
                        connectionStatus = status
                        message = detail
                        accountSummary = summary
                        isChecking = false
                    }
                }.start()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (isChecking) "در حال اتصال..." else "احراز هویت و دریافت موجودی") }

        HorizontalDivider()
        Text("وضعیت اتصال حساب: $connectionStatus")
        Text("پیام: $message")
        Text("خلاصه پاسخ موجودی:")
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.medium
        ) {
            Text(accountSummary, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider()
        Text("حالت ایمن: فقط خواندن اطلاعات حساب")
        Text("خرید، فروش، لغو سفارش و برداشت در این نسخه پیاده‌سازی نشده‌اند.")
        Text("کلیدها و توکن به GitHub ارسال نمی‌شوند؛ توکن فقط در حافظه موقت است.")
    }
}
