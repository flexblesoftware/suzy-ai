package com.suzy.ai.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

@Composable
fun FavouriteContactsScreen(
    contacts: List<FavouriteContactItem>,
    onAddContact: (String, String, String, Boolean) -> Unit,
    onDeleteContact: (String) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var relation by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var isEmergency by remember { mutableStateOf(false) }

    var pendingActionLabel by remember { mutableStateOf<String?>(null) }
    var pendingActionIntent by remember { mutableStateOf<Intent?>(null) }

    if (pendingActionLabel != null && pendingActionIntent != null) {
        AlertDialog(
            onDismissRequest = { pendingActionLabel = null; pendingActionIntent = null },
            containerColor = Color(0xFF101226),
            title = { Text("Confirm Action", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Proceed to ${pendingActionLabel}?", color = TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        val intent = pendingActionIntent
                        pendingActionLabel = null
                        pendingActionIntent = null
                        if (intent != null) {
                            try {
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                Toast.makeText(context, "No app available for this action", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan)
                ) { Text("CONFIRM", color = Color.Black, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingActionLabel = null; pendingActionIntent = null }) {
                    Text("CANCEL", color = TextSecondary)
                }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ADD FAVOURITE CONTACT", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Contact Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = relation, onValueChange = { relation = it }, label = { Text("Relationship / Tag") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone (+91...)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Mark as Emergency Contact", color = TextPrimary, fontSize = 12.sp)
                    Switch(checked = isEmergency, onCheckedChange = { isEmergency = it })
                }
                Button(
                    onClick = {
                        if (name.isNotBlank() && phone.isNotBlank()) {
                            onAddContact(name, relation, phone, isEmergency)
                            name = ""; relation = ""; phone = ""; isEmergency = false
                            Toast.makeText(context, "Contact saved!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("SAVE CONTACT", fontWeight = FontWeight.Bold, fontSize = 11.sp) }
            }
        }

        Text("SAVED CONTACTS (${contacts.size})", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)

        contacts.forEach { c ->
            GlassCard(
                shape = RoundedCornerShape(14.dp),
                accentBorder = if (c.isEmergency) Color(0xFFEF4444) else NeonPink,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (c.isEmergency) {
                                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text("${c.name} (${c.relationship})", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(c.phone, color = NeonCyan, fontSize = 11.sp)
                        }
                        IconButton(onClick = { onDeleteContact(c.id) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                pendingActionLabel = "dial ${c.name} (${c.phone})"
                                pendingActionIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${c.phone}")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("CALL", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                pendingActionLabel = "open SMS for ${c.name}"
                                pendingActionIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${c.phone}")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Sms, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("SMS", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                val clean = c.phone.filter { it.isDigit() }
                                pendingActionLabel = "open WhatsApp chat with ${c.name}"
                                pendingActionIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$clean")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Chat, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("WA", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
