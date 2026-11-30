package com.suzy.ai.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

private data class ReplyTemplate(
    val category: String,
    val title: String,
    val body: String,
    val tint: Color
)

@Composable
fun QuickTemplatesScreen() {
    val context = LocalContext.current
    var selectedCat by remember { mutableStateOf("All") }
    var customDraft by remember { mutableStateOf("") }

    val templates = remember {
        listOf(
            ReplyTemplate("Quick Reply", "On My Way (10m)", "Hey! Main 10 minute mein pahunch raha hoon.", NeonCyan),
            ReplyTemplate("Quick Reply", "In a Meeting", "Abhi main ek meeting mein hoon, thodi der mein call/reply karta hoon.", NeonCyan),
            ReplyTemplate("Quick Reply", "Driving Safe", "Abhi drive kar raha hoon, ruk kar baat karta hoon.", NeonCyan),
            ReplyTemplate("Work & Status", "Build & Release Update", "Latest build push kar diya hai, testing & release check chal raha hai.", NeonPurple),
            ReplyTemplate("Work & Status", "Need Quick Clarification", "Ek chhota sa doubt hai — kya hum is flow par confirm kar sakte hain?", NeonPurple),
            ReplyTemplate("Polite & Care", "Take Care & Rest", "Apna khayal rakho aur thoda rest kar lo, sab manage ho jayega.", NeonPink),
            ReplyTemplate("Polite & Care", "Thank You Note", "Bahut-bahut shukriya madad ke liye!", NeonPink)
        )
    }

    val categories = listOf("All", "Quick Reply", "Work & Status", "Polite & Care")
    val filtered = remember(templates, selectedCat) {
        if (selectedCat == "All") templates else templates.filter { it.category == selectedCat }
    }

    fun copyMsg(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("SuzyTemplate", text))
        Toast.makeText(context, "Template copied!", Toast.LENGTH_SHORT).show()
    }

    fun shareMsg(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share Template"))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            categories.forEach { cat ->
                FilterChip(selected = selectedCat == cat, onClick = { selectedCat = cat }, label = { Text(cat, fontSize = 10.sp) })
            }
        }

        filtered.forEach { tpl ->
            GlassCard(
                shape = RoundedCornerShape(14.dp),
                accentBorder = tpl.tint,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { customDraft = tpl.body }
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${tpl.category.uppercase()} • ${tpl.title}", color = tpl.tint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(tpl.body, color = TextPrimary, fontSize = 12.sp, lineHeight = 17.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { copyMsg(tpl.body) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy", color = NeonCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { shareMsg(tpl.body) }) {
                            Icon(Icons.Rounded.Share, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share", color = TextSecondary, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("EDIT & SHARE CUSTOM DRAFT", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = customDraft,
                    onValueChange = { customDraft = it },
                    placeholder = { Text("Tap any template above or type a message...") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { if (customDraft.isNotBlank()) copyMsg(customDraft) },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                        modifier = Modifier.weight(1f)
                    ) { Text("COPY DRAFT", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
                    Button(
                        onClick = { if (customDraft.isNotBlank()) shareMsg(customDraft) },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                        modifier = Modifier.weight(1f)
                    ) { Text("SHARE DRAFT", fontWeight = FontWeight.Bold, fontSize = 10.sp) }
                }
            }
        }
    }
}
