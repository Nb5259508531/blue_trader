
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BlueTraderApp() }
    }
}

@Composable
fun BlueTraderApp() {
    val context = androidx.compose.ui.platform.LocalContext.current

    var apiKey by remember { mutableStateOf("") }
    var secretKey by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("کلید API هنوز ثبت نشده است") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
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
            visualTransformation = PasswordVisualTransformation()
        )

        OutlinedTextField(
            value = secretKey,
            onValueChange = { secretKey = it },
            label = { Text("Secret Key") },
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation()
        )

        Button(
            onClick = {
                try {
                    val masterKey = MasterKey.Builder(context)
                        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                        .build()

                    val prefs = EncryptedSharedPreferences.create(
                        context,
                        "blue_trader_secure",
                        masterKey,
                        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                    )

                    prefs.edit()
                        .putString("api_key", apiKey)
                        .putString("secret_key", secretKey)
                        .apply()

                    apiKey = ""
                    secretKey = ""
                    message = "کلیدها به‌صورت رمزگذاری‌شده ذخیره شدند."
                } catch (e: Exception) {
                    message = "ذخیره‌سازی امن ناموفق بود."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("ذخیره امن کلیدها")
        }

        Text(message)

        Text("وضعیت اتصال: هنوز متصل نیست")
        Text("قیمت لحظه‌ای: در انتظار اتصال")
        Text("معامله واقعی: غیرفعال")
        Text("فقط از API با دسترسی Read استفاده کنید.")
    }
}
