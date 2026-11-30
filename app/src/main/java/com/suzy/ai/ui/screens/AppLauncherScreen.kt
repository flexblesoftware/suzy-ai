package com.suzy.ai.ui.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary

private data class LaunchableAppEntry(
    val packageName: String,
    val label: String
)

@Composable
fun AppLauncherScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("suzy_pinned_apps_v7", Context.MODE_PRIVATE) }

    var pinnedSet by remember {
        mutableStateOf(prefs.getStringSet("pinned_pkgs", emptySet())?.toSet() ?: emptySet())
    }
    var query by remember { mutableStateOf("") }
    var showPinnedOnly by remember { mutableStateOf(false) }

    val installedApps = remember {
        try {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = pm.queryIntentActivities(mainIntent, 0)
            resolved
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val lbl = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                    LaunchableAppEntry(pkg, lbl)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun togglePin(pkg: String) {
        val next = if (pinnedSet.contains(pkg)) pinnedSet - pkg else pinnedSet + pkg
        pinnedSet = next
        prefs.edit().putStringSet("pinned_pkgs", next).apply()
    }

    fun launchApp(entry: LaunchableAppEntry) {
        try {
            val launch = context.packageManager.getLaunchIntentForPackage(entry.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
            } else {
                Toast.makeText(context, "Unable to open ${entry.label}", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(context, "Failed to launch ${entry.label}", Toast.LENGTH_SHORT).show()
        }
    }

    val filtered = remember(installedApps, query, showPinnedOnly, pinnedSet) {
        installedApps
            .filter { app ->
                (!showPinnedOnly || pinnedSet.contains(app.packageName)) &&
                    (query.isBlank() || app.label.contains(query, true) || app.packageName.contains(query, true))
            }
            .sortedWith(compareByDescending<LaunchableAppEntry> { pinnedSet.contains(it.packageName) }.thenBy { it.label.lowercase() })
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search ${installedApps.size} installed apps...", fontSize = 12.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = NeonCyan) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !showPinnedOnly,
                onClick = { showPinnedOnly = false },
                label = { Text("All Apps (${installedApps.size})", fontSize = 11.sp) }
            )
            FilterChip(
                selected = showPinnedOnly,
                onClick = { showPinnedOnly = true },
                label = { Text("Pinned (${pinnedSet.size})", fontSize = 11.sp) }
            )
        }

        Text("TAP ANY APP TO LAUNCH • PIN FAVOURITES (${filtered.size})", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)

        if (filtered.isEmpty()) {
            GlassCard(accentBorder = NeonPurple, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (showPinnedOnly) "No pinned apps yet. Tap the pin icon on any app to save it here." else "No matching apps found.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            filtered.take(60).forEach { app ->
                val isPinned = pinnedSet.contains(app.packageName)
                GlassCard(
                    shape = RoundedCornerShape(14.dp),
                    accentBorder = if (isPinned) NeonPink else NeonCyan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { launchApp(app) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background((if (isPinned) NeonPink else NeonCyan).copy(alpha = 0.18f))
                            ) {
                                Icon(
                                    Icons.Rounded.Apps,
                                    contentDescription = null,
                                    tint = if (isPinned) NeonPink else NeonCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, color = TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { togglePin(app.packageName) }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    Icons.Rounded.PushPin,
                                    contentDescription = "Pin App",
                                    tint = if (isPinned) NeonPink else TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Icon(Icons.Rounded.OpenInNew, contentDescription = "Launch", tint = NeonCyan, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
