package com.suzy.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

private data class VoiceCommandEntry(
    val category: String,
    val phrase: String,
    val description: String,
    val tint: Color
)

@Composable
fun CommandCheatSheetScreen(
    onRunCommand: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCat by remember { mutableStateOf("All") }

    val commands = remember {
        listOf(
            VoiceCommandEntry("Hardware", "flashlight on karo", "Turn rear camera torch ON", NeonCyan),
            VoiceCommandEntry("Hardware", "flashlight off karo", "Turn rear camera torch OFF", NeonCyan),
            VoiceCommandEntry("Hardware", "dnd on karo", "Enable Do Not Disturb mode", NeonCyan),
            VoiceCommandEntry("Hardware", "brightness 70% karo", "Set system screen brightness to 70%", NeonCyan),
            VoiceCommandEntry("Hardware", "media volume 80% karo", "Set media volume to 80%", NeonCyan),
            VoiceCommandEntry("Connectivity", "wifi toggle karo", "Toggle Wi-Fi via Accessibility/Panel", Color(0xFF34D399)),
            VoiceCommandEntry("Connectivity", "mobile data toggle karo", "Toggle Mobile Data", Color(0xFF34D399)),
            VoiceCommandEntry("Connectivity", "hotspot toggle karo", "Toggle Personal Hotspot", Color(0xFF34D399)),
            VoiceCommandEntry("Accessibility", "screenshot lo", "Capture instant screenshot", Color(0xFFF59E0B)),
            VoiceCommandEntry("Accessibility", "lock screen", "Lock phone screen immediately", Color(0xFFF59E0B)),
            VoiceCommandEntry("Accessibility", "scroll down", "Scroll active screen downwards", Color(0xFFF59E0B)),
            VoiceCommandEntry("Personas & UI", "vikram persona lagao", "Switch to Vikram South Hero persona", NeonPink),
            VoiceCommandEntry("Personas & UI", "arc reactor lagao", "Morph 3D Orb to Arc Reactor", NeonPink),
            VoiceCommandEntry("Personas & UI", "amoled theme lagao", "Apply Pure AMOLED Black skin", NeonPink),
            VoiceCommandEntry("Protocols", "good morning", "Run Morning Jarvis Protocol", NeonPurple),
            VoiceCommandEntry("Protocols", "focus mode", "Run Deep Focus & 25m Timer Protocol", NeonPurple),
            VoiceCommandEntry("Protocols", "night mode", "Run Night Sleep Sanctuary Protocol", NeonPurple),
            VoiceCommandEntry("Protocols", "boss briefing do", "Speak live Battery, Tasks & Storage briefing", NeonPurple)
        )
    }

    val categories = listOf("All", "Hardware", "Connectivity", "Accessibility", "Personas & UI", "Protocols")
    val filtered = remember(query, selectedCat) {
        commands.filter { c ->
            (selectedCat == "All" || c.category == selectedCat) &&
                (query.isBlank() || c.phrase.contains(query, true) || c.description.contains(query, true))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search voice commands (torch, wifi, morning, orb...)", fontSize = 12.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = NeonCyan) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            categories.forEach { cat ->
                FilterChip(selected = selectedCat == cat, onClick = { selectedCat = cat }, label = { Text(cat, fontSize = 10.sp) })
            }
        }

        Text("TAP ANY COMMAND TO RUN LIVE (${filtered.size})", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)

        filtered.forEach { cmd ->
            GlassCard(
                shape = RoundedCornerShape(14.dp),
                accentBorder = cmd.tint,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onRunCommand(cmd.phrase) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(cmd.category.uppercase(), color = cmd.tint, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text("\"${cmd.phrase}\"", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(cmd.description, color = TextSecondary, fontSize = 11.sp)
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(cmd.tint)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("RUN", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
