package com.suzy.ai.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.data.FinanceEntryItem
import com.suzy.ai.data.HabitEntryItem
import com.suzy.ai.data.PlannerTaskItem
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary
import java.util.Calendar

@Composable
fun DailyBriefingScreen(
    settings: SuzySettings,
    batteryPercent: Int,
    isCharging: Boolean,
    tasks: List<PlannerTaskItem>,
    habits: List<HabitEntryItem>,
    financeEntries: List<FinanceEntryItem>,
    memoryCount: Int,
    onRunCommand: (String) -> Unit
) {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when {
        hour < 12 -> "Good Morning"
        hour < 17 -> "Good Afternoon"
        else -> "Good Evening"
    }

    val pendingTasks = tasks.count { !it.completed }
    val doneTasks = tasks.count { it.completed }
    val habitsDone = habits.count { it.doneToday }
    val totalHabits = habits.size.coerceAtLeast(1)
    val todayExpense = financeEntries.filter { it.kind == "EXPENSE" }.sumOf { it.amountInr }.toInt()
    val pendingUdhaar = financeEntries.filter { it.kind == "UDHAAR_LENA" && !it.settled }.sumOf { it.amountInr }.toInt()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$greeting, ${settings.ownerNickname}!", color = NeonCyan, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = "Active Persona: ${settings.activePersonaName} • Language: ${settings.conversationLanguage}",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = { onRunCommand("boss briefing do") },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPink),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Campaign, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("SPEAK LIVE VOICE BRIEFING", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            GlassCard(accentBorder = Color(0xFF34D399), modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(18.dp))
                    Text("BATTERY", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text("$batteryPercent%", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(if (isCharging) "Charging" else "On Battery", color = Color(0xFF34D399), fontSize = 10.sp)
                }
            }
            GlassCard(accentBorder = NeonPurple, modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(18.dp))
                    Text("TASKS", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text("$pendingTasks Pending", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("$doneTasks Completed", color = NeonCyan, fontSize = 10.sp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            GlassCard(accentBorder = Color(0xFFF59E0B), modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("EXPENSE TODAY", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text("₹$todayExpense", color = Color(0xFFF59E0B), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Udhaar Pending: ₹$pendingUdhaar", color = TextSecondary, fontSize = 10.sp)
                }
            }
            GlassCard(accentBorder = NeonPink, modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("MEMORY VAULT", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text("$memoryCount Facts", color = NeonPink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Bond Streak: ${settings.streakDays}d", color = TextSecondary, fontSize = 10.sp)
                }
            }
        }

        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("DAILY HABITS PROGRESS ($habitsDone / ${habits.size})", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                LinearProgressIndicator(
                    progress = { (habitsDone.toFloat() / totalHabits.toFloat()).coerceIn(0f, 1f) },
                    color = Color(0xFF34D399),
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { onRunCommand("good morning") },
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("MORNING", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { onRunCommand("night mode") },
                colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.NightlightRound, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("NIGHT MODE", fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
