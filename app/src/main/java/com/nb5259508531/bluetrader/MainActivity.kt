

package com.nb5259508531.bluetrader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BlueTraderApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlueTraderApp() {
    var autoMode by remember { mutableStateOf(false) }
    var market by remember { mutableStateOf("SOL/IRT") }

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl
    ) {
        MaterialTheme {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("بلو تریدر") }
                    )
                }
            ) { padding ->
                Column(
                    Modifier.fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text("داشبورد بلو تریدر",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold)
                            Text("صرافی: رمزینکس")
                            Text("سرمایه: ۲٬۰۰۰٬۰۰۰ تومان")
                            Text("ریسک: متوسط")
                            Text("بازار: $market")
                        }
                    }

                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text("تنظیمات ربات")
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("حالت خودکار آزمایشی")
                                Switch(
                                    checked = autoMode,
                                    onCheckedChange = { autoMode = it }
                                )
                            }
                            Text(
                                if (autoMode) "حالت آزمایشی روشن است"
                                else "حالت آزمایشی خاموش است"
                            )
                        }
                    }

                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text("انتخاب بازار")
                            listOf("SOL/IRT", "BTC/IRT", "ETH/IRT").forEach {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(
                                        selected = market == it,
                                        onClick = { market = it }
                                    )
                                    Text(it)
                                }
                            }
                        }
                    }

                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text("وضعیت اتصال")
                            Text("رمزینکس: متصل نشده")
                            Text("قیمت لحظه‌ای: در انتظار اتصال")
                            Text("سیگنال: در انتظار تحلیل")
                        }
                    }

                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text("امنیت حساب")
                            Text("کلید API را در کد یا GitHub قرار ندهید.")
                            Text("معامله واقعی هنوز فعال نیست.")
                        }
                    }
                }
            }
        }
    }
}
