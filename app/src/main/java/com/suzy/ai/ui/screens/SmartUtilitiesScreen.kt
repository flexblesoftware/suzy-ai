package com.suzy.ai.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.pow

private fun generateSecurePassword(length: Int, includeNumbers: Boolean, includeSymbols: Boolean): String {
    val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    val digits = "0123456789"
    val symbols = "@#%&*!_-+="
    val pool = buildString {
        append(letters)
        if (includeNumbers) append(digits)
        if (includeSymbols) append(symbols)
    }
    val rng = SecureRandom()
    return buildString {
        for (i in 0 until length.coerceIn(6, 32)) {
            append(pool[rng.nextInt(pool.length)])
        }
    }
}

private fun generateSecurePin(digitsCount: Int): String {
    val rng = SecureRandom()
    return buildString {
        for (i in 0 until digitsCount.coerceIn(4, 10)) {
            append(rng.nextInt(10))
        }
    }
}

@Composable
fun SmartUtilitiesScreen() {
    val context = LocalContext.current

    // 0. Password & PIN Generator state [NEW]
    var pwLength by remember { mutableIntStateOf(14) }
    var useNumbers by remember { mutableStateOf(true) }
    var useSymbols by remember { mutableStateOf(true) }
    var generatedSecret by remember { mutableStateOf(generateSecurePassword(14, true, true)) }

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
        // Password & PIN Generator [NEW]
        GlassCard(accentBorder = Color(0xFF34D399), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PASSWORD & PIN GENERATOR  [NEW]", color = Color(0xFF34D399), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(generatedSecret, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                Text("Password Length: $pwLength chars", color = TextSecondary, fontSize = 11.sp)
                Slider(
                    value = pwLength.toFloat(),
                    onValueChange = {
                        pwLength = it.toInt()
                        generatedSecret = generateSecurePassword(pwLength, useNumbers, useSymbols)
                    },
                    valueRange = 8f..24f
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = useNumbers,
                        onClick = {
                            useNumbers = !useNumbers
                            generatedSecret = generateSecurePassword(pwLength, useNumbers, useSymbols)
                        },
                        label = { Text("Numbers", fontSize = 10.sp) }
                    )
                    FilterChip(
                        selected = useSymbols,
                        onClick = {
                            useSymbols = !useSymbols
                            generatedSecret = generateSecurePassword(pwLength, useNumbers, useSymbols)
                        },
                        label = { Text("Symbols", fontSize = 10.sp) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = { generatedSecret = generateSecurePin(6) },
                        label = { Text("6-Digit PIN", fontSize = 10.sp) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { generatedSecret = generateSecurePassword(pwLength, useNumbers, useSymbols) },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("NEW PASS", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("SuzySecret", generatedSecret))
                            Toast.makeText(context, "Copied to clipboard!", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("COPY", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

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
