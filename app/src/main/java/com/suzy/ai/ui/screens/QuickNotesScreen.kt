package com.suzy.ai.ui.screens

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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.suzy.ai.data.NoteVaultItem
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

@Composable
fun QuickNotesScreen(
    notes: List<NoteVaultItem>,
    onAddNote: (kind: String, title: String, body: String) -> Unit,
    onToggleNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit
) {
    val context = LocalContext.current
    val kinds = listOf("MEMO", "SHOPPING", "MEDICINE", "JOURNAL")
    var selectedKind by remember { mutableStateOf("MEMO") }
    var filterKind by remember { mutableStateOf("ALL") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }

    val filtered = remember(notes, filterKind, search) {
        notes.filter { n ->
            (filterKind == "ALL" || n.kind.equals(filterKind, true)) &&
                (search.isBlank() || n.title.contains(search, true) || n.body.contains(search, true))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(accentBorder = NeonPurple, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CREATE QUICK NOTE / REMINDER", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    kinds.forEach { k ->
                        FilterChip(selected = selectedKind == k, onClick = { selectedKind = k }, label = { Text(k, fontSize = 10.sp) })
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Details / Time / Notes") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (title.isNotBlank()) {
                            onAddNote(selectedKind, title, body)
                            title = ""
                            body = ""
                            Toast.makeText(context, "Note saved!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("SAVE TO VAULT", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search notes, shopping, medicine...", fontSize = 12.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = NeonCyan) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            (listOf("ALL") + kinds).forEach { k ->
                FilterChip(selected = filterKind == k, onClick = { filterKind = k }, label = { Text(k, fontSize = 10.sp) })
            }
        }

        Text("SAVED ITEMS (${filtered.size})", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)

        if (filtered.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("No notes found in this category.", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(14.dp))
            }
        } else {
            filtered.forEach { item ->
                GlassCard(
                    shape = RoundedCornerShape(14.dp),
                    accentBorder = if (item.checked) Color(0xFF34D399) else NeonCyan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleNote(item.id) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("${item.kind} • ${item.timestamp}", color = NeonPink, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(item.title, color = if (item.checked) TextSecondary else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            if (item.body.isNotBlank()) {
                                Text(item.body, color = TextSecondary, fontSize = 11.sp)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Toggle",
                                tint = if (item.checked) Color(0xFF34D399) else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            IconButton(onClick = { onDeleteNote(item.id) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
