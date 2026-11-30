package com.suzy.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.ui.components.GlassBackground
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

@Composable
fun AppLockScreen(
    expectedPin: String,
    ownerName: String,
    onUnlocked: () -> Unit
) {
    val targetPin = expectedPin.ifBlank { "1234" }
    var entered by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    fun pushDigit(d: String) {
        if (entered.length >= targetPin.length) return
        val next = entered + d
        entered = next
        errorMsg = ""
        if (next.length == targetPin.length) {
            if (next == targetPin) {
                onUnlocked()
            } else {
                errorMsg = "Incorrect PIN — please try again"
                entered = ""
            }
        }
    }

    GlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(NeonPurple.copy(alpha = 0.25f))
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = NeonCyan, modifier = Modifier.size(32.dp))
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text("SUZY AI PRIVACY LOCK", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Text("Enter Master PIN for $ownerName", color = TextSecondary, fontSize = 12.sp)

            Spacer(modifier = Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (i in 0 until targetPin.length) {
                    val filled = i < entered.length
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (filled) NeonCyan else TextSecondary.copy(alpha = 0.25f))
                    )
                }
            }

            if (errorMsg.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(errorMsg, color = Color(0xFFEF4444), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(28.dp))

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("C", "0", "DEL")
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { key ->
                            GlassCard(
                                shape = CircleShape,
                                accentBorder = if (key == "DEL" || key == "C") NeonPink else NeonPurple,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clickable {
                                        when (key) {
                                            "C" -> { entered = ""; errorMsg = "" }
                                            "DEL" -> if (entered.isNotEmpty()) entered = entered.dropLast(1)
                                            else -> pushDigit(key)
                                        }
                                    }
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    if (key == "DEL") {
                                        Icon(Icons.Rounded.Backspace, contentDescription = "Delete", tint = NeonPink, modifier = Modifier.size(22.dp))
                                    } else {
                                        Text(key, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
