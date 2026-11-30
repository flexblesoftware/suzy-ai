package com.suzy.ai.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.data.FavouriteContactItem
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

@Composable
fun EmergencySosScreen(
    medicalId: String,
    emergencyContacts: List<FavouriteContactItem>,
    onSaveMedical: (String) -> Unit,
    onToggleFlashlight: () -> Unit
) {
    val context = LocalContext.current
    var medEdit by remember(medicalId) { mutableStateOf(medicalId) }
    var confirmHelpline by remember { mutableStateOf(false) }

    if (confirmHelpline) {
        AlertDialog(
            onDismissRequest = { confirmHelpline = false },
            containerColor = Color(0xFF101226),
            title = { Text("Dial Emergency 112?", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold) },
            text = { Text("This will open the phone dialer with 112 (India National Emergency Helpline).", color = TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmHelpline = false
                        try {
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                        } catch (_: Exception) {}
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) { Text("DIAL 112", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmHelpline = false }) { Text("CANCEL", color = NeonCyan) }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(accentBorder = Color(0xFFEF4444), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("EMERGENCY SOS QUICK DECK", color = Color(0xFFEF4444), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { confirmHelpline = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("CALL 112", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    Button(
                        onClick = onToggleFlashlight,
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPink),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.FlashlightOn, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("TORCH SOS", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
            }
        }

        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocalHospital, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("PERSONAL MEDICAL ID CARD", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = medEdit,
                    onValueChange = { medEdit = it },
                    label = { Text("Blood Group, Allergies, Conditions, Emergency Contact") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onSaveMedical(medEdit)
                        Toast.makeText(context, "Medical ID saved!", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("SAVE MEDICAL ID", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
            }
        }

        val sosList = emergencyContacts.filter { it.isEmergency }
        Text("EMERGENCY CONTACTS (${sosList.size})", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        if (sosList.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Mark contacts as Emergency in Hub > Favourite Contacts to see them here.", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(14.dp))
            }
        } else {
            sosList.forEach { c ->
                GlassCard(accentBorder = Color(0xFFEF4444), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("${c.relationship} • ${c.phone}", color = NeonCyan, fontSize = 11.sp)
                        }
                        Button(
                            onClick = {
                                val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${c.phone}")).apply {
                                    putExtra("sms_body", "EMERGENCY SOS! Please contact me immediately. Medical ID: $medicalId")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                try { context.startActivity(smsIntent) } catch (_: Exception) {}
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                        ) {
                            Icon(Icons.Rounded.Sms, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("SOS SMS", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
