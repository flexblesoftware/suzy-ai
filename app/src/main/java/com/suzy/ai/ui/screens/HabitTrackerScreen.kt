package com.suzy.ai.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.data.HabitEntryItem
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

@Composable
fun HabitTrackerScreen(
    habits: List<HabitEntryItem>,
    onToggleHabit: (String) -> Unit,
    onAddHabit: (String) -> Unit
) {
    val context = LocalContext.current
    var newHabitName by remember { mutableStateOf("") }

    val doneCount = habits.count { it.doneToday }
    val totalCount = habits.size.coerceAtLeast(1)
    val pct = (doneCount * 100) / totalCount
    val bestStreak = habits.maxOfOrNull { it.streak } ?: 0

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(accentBorder = NeonPink, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("DAILY HABIT SCORE: $pct%", color = NeonPink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Best: ${bestStreak}d", color = Color(0xFFF59E0B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                LinearProgressIndicator(
                    progress = { (doneCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f) },
                    color = Color(0xFF34D399),
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                )
                Text("$doneCount of ${habits.size} habits completed today", color = TextSecondary, fontSize = 11.sp)
            }
        }

        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ADD NEW DAILY HABIT", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newHabitName,
                        onValueChange = { newHabitName = it },
                        placeholder = { Text("e.g. Read 10 pages, 20 pushups...", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newHabitName.isNotBlank()) {
                                onAddHabit(newHabitName)
                                newHabitName = ""
                                Toast.makeText(context, "Habit added!", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                        modifier = Modifier.height(54.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add")
                    }
                }
            }
        }

        Text("YOUR HABITS (${habits.size}) — TAP TO CHECK IN", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)

        habits.forEach { habit ->
            GlassCard(
                shape = RoundedCornerShape(14.dp),
                accentBorder = if (habit.doneToday) Color(0xFF34D399) else NeonPurple,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleHabit(habit.id) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(habit.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Streak: ${habit.streak} days • ${if (habit.doneToday) "Completed Today" else "Pending"}",
                            color = if (habit.doneToday) Color(0xFF34D399) else TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Check",
                        tint = if (habit.doneToday) Color(0xFF34D399) else TextSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}
