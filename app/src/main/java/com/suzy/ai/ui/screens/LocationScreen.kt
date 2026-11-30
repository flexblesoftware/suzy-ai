package com.suzy.ai.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary
import com.suzy.ai.util.LocationHelper
import com.suzy.ai.util.LocationSnapshot
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun LocationScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasFine by remember { mutableStateOf(LocationHelper.hasFineLocation(context)) }
    var hasCoarse by remember { mutableStateOf(LocationHelper.hasCoarseLocation(context)) }
    var gpsEnabled by remember { mutableStateOf(LocationHelper.isLocationEnabled(context)) }
    var isLoading by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<LocationSnapshot?>(null) }
    var errorMsg by remember { mutableStateOf("") }

    fun refreshLocation() {
        hasFine = LocationHelper.hasFineLocation(context)
        hasCoarse = LocationHelper.hasCoarseLocation(context)
        gpsEnabled = LocationHelper.isLocationEnabled(context)
        if (!hasFine && !hasCoarse) {
            errorMsg = "Location permission is not granted."
            return
        }
        isLoading = true
        errorMsg = ""
        scope.launch {
            val res = LocationHelper.fetchCurrentLocation(context)
            isLoading = false
            res.fold(
                onSuccess = { snapshot = it },
                onFailure = { errorMsg = it.message ?: "Unable to fetch location" }
            )
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshLocation()
    }

    val nearbyPlaces = listOf(
        "Hospitals" to "hospital near me",
        "Pharmacies" to "pharmacy near me",
        "Petrol Pumps" to "petrol pump near me",
        "Restaurants" to "restaurants near me",
        "ATMs" to "ATM near me",
        "Metro / Bus" to "transit station near me"
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(accentBorder = NeonCyan, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("LOCATION & LOCAL INTELLIGENCE", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                val permLabel = when {
                    hasFine -> "Precise Location Granted"
                    hasCoarse -> "Approximate Location Granted"
                    else -> "Permission Not Granted"
                }
                Text("Status: $permLabel • GPS: ${if (gpsEnabled) "ON" else "OFF"}", color = TextSecondary, fontSize = 11.sp)
                Text("Privacy: Foreground-only on demand. No background tracking or location history saved.", color = Color(0xFF34D399), fontSize = 10.sp)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            if (!hasFine && !hasCoarse) {
                                permLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            } else {
                                refreshLocation()
                            }
                        },
                        enabled = !isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = Color.Black)
                        } else {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (hasFine || hasCoarse) "GET CURRENT LOCATION" else "GRANT LOCATION", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                        }
                    }

                    Button(
                        onClick = { LocationHelper.openLocationSettings(context) },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPurple)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = "GPS Settings", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        if (errorMsg.isNotBlank()) {
            GlassCard(accentBorder = Color(0xFFEF4444), modifier = Modifier.fillMaxWidth()) {
                Text(errorMsg, color = Color(0xFFEF4444), fontSize = 12.sp, modifier = Modifier.padding(12.dp))
            }
        }

        snapshot?.let { snap ->
            GlassCard(accentBorder = Color(0xFF34D399), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("CURRENT LOCATION FIX", color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(snap.addressLine, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Lat: ${String.format(Locale.US, "%.5f", snap.latitude)}  •  Lon: ${String.format(Locale.US, "%.5f", snap.longitude)}",
                        color = NeonCyan,
                        fontSize = 11.sp
                    )
                    Text("Accuracy: ±${snap.accuracyMeters.toInt()}m (${snap.provider}) • ${snap.timestamp}", color = TextSecondary, fontSize = 10.sp)
                    Button(
                        onClick = {
                            val mapsLink = "https://maps.google.com/?q=${snap.latitude},${snap.longitude}"
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("MyLocation", "${snap.addressLine}\n$mapsLink"))
                            Toast.makeText(context, "Location link copied!", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("COPY LOCATION LINK", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                    }
                }
            }
        }

        Text("NEARBY PLACES (OPENS IN MAPS)", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        nearbyPlaces.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { (label, queryStr) ->
                    GlassCard(
                        shape = RoundedCornerShape(14.dp),
                        accentBorder = NeonPink,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { LocationHelper.openNearbyPlacesInMaps(context, queryStr, snapshot) }
                    ) {
                        Text(
                            text = label,
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}
