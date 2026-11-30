package com.suzy.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import kotlin.math.pow

@Composable
fun SmartUtilitiesScreen() {
    // 1. EMI Calculator state
    var principalStr by remember { mutableStateOf("100000") }
    var rateStr by remember { mutableStateOf("10.5") }
    var monthsStr by remember { mutableStateOf("12") }

    val p = principalStr.toDoubleOrNull() ?: 0.0
    val annualRate = rateStr.toDoubleOrNull() ?: 0.0
    val n = (monthsStr.toIntOrNull() ?: 1).coerceAtLeast(1)
    val r = (annualRate / 12.0) / 100.0
    val emi = if (r > 0.0) {
        val factor = (1.0 + r).pow(n.toDouble())
        (p * r * factor) / (factor - 1.0)
    } else {
        p / n.toDouble()
    }
    val totalPayable = emi * n
    val totalInterest = (totalPayable - p).coerceAtLeast(0.0)

    // 2. Bill Split state
    var billStr by remember { mutableStateOf("1200") }
    var peopleStr by remember { mutableStateOf("4") }
    var tipStr by remember { mutableStateOf("5") }

    val billAmt = billStr.toDoubleOrNull() ?: 0.0
    val people = (peopleStr.toIntOrNull() ?: 1).coerceAtLeast(1)
    val tipPct = tipStr.toDoubleOrNull() ?: 0.0
    val billWithTip = billAmt * (1.0 + tipPct / 100.0)
    val perPerson = billWithTip / people.toDouble()

    // 3. Unit Converter state
    var unitValStr by remember { mutableStateOf("10") }
    val uVal = unitValStr.toDoubleOrNull() ?: 0.0

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("LOAN & EMI CALCULATOR (₹)", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = principalStr, onValueChange = { principalStr = it }, label = { Text("Loan Amount (₹)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, label = { Text("Interest % / yr") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = monthsStr, onValueChange = { monthsStr = it }, label = { Text("Months") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Monthly EMI: ₹${String.format(Locale.US, "%.2f", emi)}", color = Color(0xFF34D399), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text("Total Interest: ₹${String.format(Locale.US, "%.0f", totalInterest)}  •  Total: ₹${String.format(Locale.US, "%.0f", totalPayable)}", color = TextSecondary, fontSize = 11.sp)
            }
        }

        GlassCard(accentBorder = NeonPink, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("INSTANT BILL SPLITTER", color = NeonPink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = billStr, onValueChange = { billStr = it }, label = { Text("Bill (₹)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = peopleStr, onValueChange = { peopleStr = it }, label = { Text("People") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = tipStr, onValueChange = { tipStr = it }, label = { Text("Tip %") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Per Person: ₹${String.format(Locale.US, "%.2f", perPerson)}  (Total: ₹${String.format(Locale.US, "%.0f", billWithTip)})", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        GlassCard(accentBorder = NeonPurple, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("QUICK UNIT CONVERTER", color = NeonPurple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = unitValStr, onValueChange = { unitValStr = it }, label = { Text("Enter Value") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("${uVal} km = ${String.format(Locale.US, "%.2f", uVal * 0.621371)} miles", color = TextPrimary, fontSize = 12.sp)
                Text("${uVal} kg = ${String.format(Locale.US, "%.2f", uVal * 2.20462)} lbs", color = TextPrimary, fontSize = 12.sp)
                Text("${uVal} °C = ${String.format(Locale.US, "%.1f", (uVal * 9.0 / 5.0) + 32.0)} °F", color = NeonCyan, fontSize = 12.sp)
            }
        }
    }
}
