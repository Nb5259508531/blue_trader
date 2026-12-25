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
        Text("نسخه ۱.۹ — عیب‌یابی احراز هویت رمزینکس")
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
                    var detail = "احراز هویت انجام نشد."
                    var summary = "موجودی دریافت نشد."
                    try {
                        val prefs = securePrefs()
                        val savedApiKey = prefs.getString("api_key", null)
                            ?: throw IllegalStateException("کلید API ذخیره نشده است")
                        val savedSecret = prefs.getString("secret_key", null)
                            ?: throw IllegalStateException("Secret ذخیره نشده است")

                        val login = (URL("https://ramzinex.com/exchange/api/v1.0/exchange/auth/api_key/getToken")
                            .openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 20000
                            readTimeout = 20000
                            doOutput = true
                            setRequestProperty("Accept", "application/json")
                            setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        }
                        val loginBody = JSONObject()
                            .put("api_key", savedApiKey)
                            .put("secret", savedSecret)
                            .toString()
                        login.outputStream.use { it.write(loginBody.toByteArray(Charsets.UTF_8)) }
                        val loginCode = login.responseCode
                        val loginType = login.contentType ?: "نامشخص"
                        val loginServer = login.getHeaderField("Server") ?: "نامشخص"
                        val loginRequestId = login.getHeaderField("x-request-id")
                            ?: login.getHeaderField("cf-ray") ?: "ارائه نشد"
                        val loginText = try {
                            val stream = if (loginCode in 200..299) login.inputStream else login.errorStream
                            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                        } catch (_: Exception) { "" }
                        login.disconnect()

                        if (loginCode !in 200..299) {
                            val htmlOrCdn = loginText.contains("SotoonCDN", ignoreCase = true) ||
                                loginText.contains("<html", ignoreCase = true) ||
                                loginType.contains("text/html", ignoreCase = true)
                            detail = if (loginCode == 403 && htmlOrCdn) {
                                "HTTP 403 در مرحله getToken: پاسخ HTML از لایه وب/CDN رمزینکس دریافت شد، نه پاسخ JSON احراز هویت. سرور: $loginServer | نوع پاسخ: $loginType | شناسه درخواست: $loginRequestId. این خطا به‌تنهایی اشتباه بودن API Key یا Secret را ثابت نمی‌کند."
                            } else {
                                "مرحله getToken با HTTP $loginCode رد شد. سرور: $loginServer | نوع پاسخ: $loginType | شناسه درخواست: $loginRequestId. مجوز IP و دسترسی API Key را بررسی کنید."
                            }
                            throw IllegalStateException(detail)
                        }

                        val loginJson = JSONObject(loginText)
                        val loginData = loginJson.optJSONObject("data")
                        val token = loginData?.optString("token")?.takeIf { it.isNotBlank() && it != "null" }
                            ?: loginJson.optString("token").takeIf { it.isNotBlank() && it != "null" }
                            ?: throw IllegalStateException("پاسخ موفق getToken فاقد توکن معتبر بود.")

                        val funds = (URL("https://ramzinex.com/exchange/api/v1.0/exchange/users/me/funds/summaryDesktop")
                            .openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 20000
                            readTimeout = 20000
                            setRequestProperty("Accept", "application/json")
                            setRequestProperty("Authorization2", "Bearer $token")
                            setRequestProperty("x-api-key", savedApiKey)
                        }
                        val fundsCode = funds.responseCode
                        val fundsText = try {
                            val stream = if (fundsCode in 200..299) funds.inputStream else funds.errorStream
                            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                        } catch (_: Exception) { "" }
                        funds.disconnect()
                        if (fundsCode !in 200..299) {
                            throw IllegalStateException("ورود موفق بود، اما دریافت اطلاعات حساب با HTTP $fundsCode رد شد. توکن و کلیدها نمایش داده نمی‌شوند.")
                        }

                        val parsed = JSONObject(fundsText)
                        status = "احراز هویت و دریافت پاسخ حساب موفق"
                        detail = "ورود به رمزینکس موفق بود. اطلاعات حساب دریافت شد؛ هیچ سفارشی ثبت نشده است."
                        summary = parsed.toString(2)
                    } catch (e: Exception) {
                        if (detail == "احراز هویت انجام نشد.") {
                            detail = e.message ?: "خطای نامشخص در اتصال حساب"
                        }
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
        Text("خرید، فروش، لغو سفارش و برداشت غیرفعال است.")
        Text("کلیدها و توکن به GitHub ارسال نمی‌شوند؛ توکن فقط در حافظه موقت است.")
    }
}
