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
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.data.SuzySettings
import com.suzy.ai.network.WebSearchClient
import com.suzy.ai.network.WebSearchResponse
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun WebSearchScreen(
    settings: SuzySettings,
    onSpeakSummary: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    var response by remember { mutableStateOf<WebSearchResponse?>(null) }

    fun runSearch(bypassCache: Boolean = false) {
        if (!settings.webSearchEnabled) {
            errorMsg = "Web Search is disabled in Settings > Web Search Studio."
            return
        }
        val clean = query.trim()
        if (clean.isBlank()) return
        isLoading = true
        errorMsg = ""
        scope.launch {
            val res = WebSearchClient.search(
                query = clean,
                provider = settings.webSearchProvider,
                apiKey = settings.webSearchApiKey,
                bypassCache = bypassCache
            )
            isLoading = false
            res.fold(
                onSuccess = { response = it },
                onFailure = { errorMsg = it.message ?: "Network or provider error" }
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Public, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("LIVE WEB SEARCH & RESEARCH", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "Provider: ${settings.webSearchProvider.uppercase()} • Web results are treated as untrusted external content.",
                    color = TextSecondary,
                    fontSize = 10.sp
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Ask current news, tech, weather, facts...", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = NeonCyan) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { runSearch(false) },
                        enabled = !isLoading && query.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = Color.Black)
                        } else {
                            Text("SEARCH WEB", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                    if (response != null) {
                        Button(
                            onClick = { runSearch(true) },
                            enabled = !isLoading,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPurple)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        if (errorMsg.isNotBlank()) {
            GlassCard(accentBorder = Color(0xFFEF4444), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("SEARCH ERROR", color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(errorMsg, color = TextPrimary, fontSize = 12.sp)
                }
            }
        }

        response?.let { resp ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SOURCES (${resp.results.size})${if (resp.fromCache) " • CACHED" else " • LIVE"}",
                    color = NeonPink,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                if (resp.results.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable {
                            val brief = resp.results.take(2).joinToString(". ") { "${it.title}: ${it.snippet}" }
                            onSpeakSummary(brief.take(350))
                        }
                    ) {
                        Icon(Icons.Rounded.VolumeUp, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("SPEAK SUMMARY", color = NeonCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (resp.results.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No instant results found for \"${resp.query}\". Try a broader query or switch to Tavily/Serper in Settings > Web Search Studio.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                resp.results.forEach { item ->
                    GlassCard(
                        shape = RoundedCornerShape(14.dp),
                        accentBorder = NeonPurple,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    })
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
                                }
                            }
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Text(
                                    text = item.title,
                                    color = NeonCyan,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                                )
                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Open Source", tint = NeonCyan, modifier = Modifier.size(15.dp))
                            }
                            Text(item.snippet, color = TextPrimary, fontSize = 12.sp, lineHeight = 16.sp)
                            Text(
                                text = "${item.source}${if (item.publishedDate.isNotBlank()) " • ${item.publishedDate}" else ""} • ${item.url}",
                                color = TextSecondary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
