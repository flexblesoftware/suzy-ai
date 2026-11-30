package com.suzy.ai.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import com.suzy.ai.data.ChatMessageItem
import com.suzy.ai.data.FinanceEntryItem
import com.suzy.ai.data.MemoryItem
import com.suzy.ai.data.NoteVaultItem
import com.suzy.ai.data.PlannerTaskItem
import com.suzy.ai.tools.ToolRegistry
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

private data class UniversalHit(
    val category: String,
    val title: String,
    val detail: String,
    val tint: Color
)

@Composable
fun UniversalSearchScreen(
    chatMessages: List<ChatMessageItem>,
    memories: List<MemoryItem>,
    tasks: List<PlannerTaskItem>,
    notes: List<NoteVaultItem>,
    financeEntries: List<FinanceEntryItem>,
    onRunCommand: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filterCat by remember { mutableStateOf("All") }
    val categories = listOf("All", "Chat", "Memory", "Tasks", "Notes", "Finance", "Tools")

    val hits = remember(query, filterCat, chatMessages, memories, tasks, notes, financeEntries) {
        val q = query.trim()
        val list = mutableListOf<UniversalHit>()
        if (filterCat == "All" || filterCat == "Chat") {
            chatMessages.filter { q.isBlank() || it.text.contains(q, true) }.takeLast(12).forEach {
                list.add(UniversalHit("Chat", "${it.personaName} (${it.timestamp})", it.text.take(120), NeonCyan))
            }
        }
        if (filterCat == "All" || filterCat == "Memory") {
            memories.filter { q.isBlank() || it.content.contains(q, true) || it.category.contains(q, true) }.forEach {
                list.add(UniversalHit("Memory", it.category, it.content, NeonPink))
            }
        }
        if (filterCat == "All" || filterCat == "Tasks") {
            tasks.filter { q.isBlank() || it.title.contains(q, true) }.forEach {
                list.add(UniversalHit("Tasks", it.title, if (it.completed) "Completed" else "Pending • ${it.timeLabel}", NeonPurple))
            }
        }
        if (filterCat == "All" || filterCat == "Notes") {
            notes.filter { q.isBlank() || it.title.contains(q, true) || it.body.contains(q, true) }.forEach {
                list.add(UniversalHit("Notes", "${it.kind}: ${it.title}", it.body, Color(0xFF34D399)))
            }
        }
        if (filterCat == "All" || filterCat == "Finance") {
            financeEntries.filter { q.isBlank() || it.title.contains(q, true) || it.kind.contains(q, true) }.forEach {
                list.add(UniversalHit("Finance", "${it.kind} • ${it.title}", "₹${it.amountInr.toInt()} • ${it.dueDateOrNote}", Color(0xFFF59E0B)))
            }
        }
        if (filterCat == "All" || filterCat == "Tools") {
            ToolRegistry.allTools.filter { q.isBlank() || it.name.contains(q, true) || it.description.contains(q, true) }.forEach {
                list.add(UniversalHit("Tools", it.name, "${it.description} (${it.riskLevel})", NeonCyan))
            }
        }
        list
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search chats, memories, tasks, notes, finance, tools...", fontSize = 12.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = NeonCyan) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            categories.forEach { cat ->
                FilterChip(selected = filterCat == cat, onClick = { filterCat = cat }, label = { Text(cat, fontSize = 11.sp) })
            }
        }

        Text("RESULTS (${hits.size})", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)

        if (hits.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("No matching items found.", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(14.dp))
            }
        } else {
            hits.take(35).forEach { hit ->
                GlassCard(
                    shape = RoundedCornerShape(14.dp),
                    accentBorder = hit.tint,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (hit.category == "Tools") onRunCommand(hit.title)
                        }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("${hit.category.uppercase()} • ${hit.title}", color = hit.tint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(hit.detail, color = TextPrimary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
