package com.example.splashskipper.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.splashskipper.ui.theme.SplashSkipperTheme
import kotlinx.coroutines.delay

/**
 * Debug-only simulated splash ad screen. It exists purely for on-device verification of the
 * accessibility flow and is NOT evidence that any real third-party app is supported.
 */
class FixtureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SplashSkipperTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    FixtureScreen(onClose = { finish() })
                }
            }
        }
    }
}

@Composable
private fun FixtureScreen(onClose: () -> Unit) {
    var state by remember { mutableStateOf("ad") } // ad / skipped / cta
    var weakMode by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(3) }
    var replayKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(state, countdown, replayKey, weakMode) {
        if (state == "ad" && !weakMode && countdown > 0) {
            delay(1000)
            countdown -= 1
        }
    }

    when (state) {
        "skipped" -> Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("已跳过（模拟）", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("“跳过”按钮被点击，模拟开屏已关闭。", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(20.dp))
            Button(onClick = { state = "ad"; countdown = 3; replayKey++ }) { Text("重新播放模拟开屏") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onClose) { Text("返回") }
        }
        "cta" -> Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("进入了广告落地页（模拟）", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "如果自动点击后看到这里，说明点击了广告区域而不是“跳过”按钮，属于误点。",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = { state = "ad"; countdown = 3; replayKey++ }) { Text("重新播放模拟开屏") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onClose) { Text("返回") }
        }
        else -> Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF10233F))
                // Full-screen clickable ad area. The skip button is a separate clickable node on top.
                .clickable { state = "cta" }
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "模拟开屏广告（Debug 测试页）",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "仅用于验证无障碍识别与点击流程，不是任何真实第三方 App。",
                    color = Color(0xFFD6E4FF),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    "广告文案示例：立即下载 / 立即体验（危险操作词，不应被自动点击）",
                    color = Color(0xFFFFE08A),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { state = "cta" },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE0A000))
                ) { Text("立即下载（点击会进入落地页模拟）") }
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { weakMode = false; countdown = 3; replayKey++ }) {
                        Text("强文案：跳过 3s")
                    }
                    OutlinedButton(onClick = { weakMode = true; countdown = 0; replayKey++ }) {
                        Text("弱文案：跳过")
                    }
                }
            }
            // Skip control in the top-right safe region.
            Button(
                onClick = { state = "skipped" },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = 4.dp),
                shape = RoundedCornerShape(50)
            ) {
                Text(if (weakMode) "跳过" else if (countdown > 0) "跳过 ${countdown}s" else "跳过广告")
            }
            Text(
                "Debug fixture · 倒计时文字会每秒变化",
                color = Color(0xFF9FB3D1),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomStart)
            )
        }
    }
}
