package com.suzy.ai.ui.screens

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary
import java.util.Locale

@Composable
fun DeviceInfoScreen(
    batteryPercent: Int,
    isCharging: Boolean
) {
    val context = LocalContext.current

    val memInfo = remember {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        mi
    }
    val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
    val availRamGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
    val usedRamGb = (totalRamGb - availRamGb).coerceAtLeast(0.0)
    val ramProgress = if (totalRamGb > 0.0) (usedRamGb / totalRamGb).toFloat().coerceIn(0f, 1f) else 0f

    val stat = remember { StatFs(Environment.getDataDirectory().path) }
    val totalStorageGb = stat.totalBytes / (1024.0 * 1024.0 * 1024.0)
    val freeStorageGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
    val usedStorageGb = (totalStorageGb - freeStorageGb).coerceAtLeast(0.0)
    val storageProgress = if (totalStorageGb > 0.0) (usedStorageGb / totalStorageGb).toFloat().coerceIn(0f, 1f) else 0f

    val dm = context.resources.displayMetrics
    val abis = Build.SUPPORTED_ABIS?.joinToString(", ").orEmpty().ifBlank { "arm64-v8a" }

    val summaryText = remember(batteryPercent, isCharging) {
        buildString {
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("CPU ABI: $abis | Cores: ${Runtime.getRuntime().availableProcessors()}")
            appendLine("RAM: ${String.format(Locale.US, "%.2f", usedRamGb)} / ${String.format(Locale.US, "%.2f", totalRamGb)} GB")
            appendLine("Storage: ${String.format(Locale.US, "%.1f", freeStorageGb)} GB free / ${String.format(Locale.US, "%.1f", totalStorageGb)} GB")
            appendLine("Display: ${dm.widthPixels}x${dm.heightPixels} (${dm.densityDpi} dpi)")
            append("Battery: $batteryPercent% (${if (isCharging) "Charging" else "On Battery"})")
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("DEVICE & OS IDENTITY", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text("${Build.MANUFACTURER.uppercase()} ${Build.MODEL}", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) • Board: ${Build.BOARD}", color = TextSecondary, fontSize = 11.sp)
                Text("CPU Cores: ${Runtime.getRuntime().availableProcessors()} • ABI: $abis", color = TextSecondary, fontSize = 11.sp)
                Text("Display: ${dm.widthPixels} × ${dm.heightPixels} px (${dm.densityDpi} dpi)", color = TextSecondary, fontSize = 11.sp)
                Text("Battery: $batteryPercent% (${if (isCharging) "Charging" else "Discharging"})", color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        GlassCard(accentBorder = NeonPink, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Memory, contentDescription = null, tint = NeonPink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("LIVE SYSTEM RAM", color = NeonPink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "${String.format(Locale.US, "%.2f", usedRamGb)} GB Used / ${String.format(Locale.US, "%.2f", totalRamGb)} GB Total",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                LinearProgressIndicator(
                    progress = { ramProgress },
                    color = if (ramProgress > 0.85f) Color(0xFFEF4444) else NeonPink,
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)
                )
                Text("Available: ${String.format(Locale.US, "%.2f", availRamGb)} GB${if (memInfo.lowMemory) " (Low Memory)" else ""}", color = TextSecondary, fontSize = 11.sp)
            }
        }

        GlassCard(accentBorder = NeonPurple, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("INTERNAL STORAGE", color = NeonPurple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "${String.format(Locale.US, "%.1f", freeStorageGb)} GB Free / ${String.format(Locale.US, "%.1f", totalStorageGb)} GB Total",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                LinearProgressIndicator(
                    progress = { storageProgress },
                    color = NeonCyan,
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)
                )
            }
        }

        Button(
            onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("DeviceSpecs", summaryText))
                Toast.makeText(context, "Device specs copied!", Toast.LENGTH_SHORT).show()
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text("COPY DEVICE SPECS", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }
    }
}
