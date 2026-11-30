package com.suzy.ai.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val provider: String,
    val addressLine: String,
    val timestamp: String
)

object LocationHelper {

    fun hasFineLocation(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasCoarseLocation(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasAnyLocationPermission(context: Context): Boolean =
        hasFineLocation(context) || hasCoarseLocation(context)

    fun isLocationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return try {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) {
            false
        }
    }

    fun openLocationSettings(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(context: Context): Result<LocationSnapshot> = withContext(Dispatchers.IO) {
        if (!hasAnyLocationPermission(context)) {
            return@withContext Result.failure(SecurityException("Location permission not granted"))
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext Result.failure(IllegalStateException("LocationManager unavailable"))

        if (!isLocationEnabled(context)) {
            return@withContext Result.failure(IllegalStateException("Device Location (GPS) is turned OFF"))
        }

        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (p in providers) {
            val loc = try { lm.getLastKnownLocation(p) } catch (_: Exception) { null } ?: continue
            if (best == null || loc.accuracy < best.accuracy) {
                best = loc
            }
        }

        if (best == null) {
            return@withContext Result.failure(IllegalStateException("No recent GPS fix yet. Step near a window or open Maps briefly, then tap Refresh."))
        }

        val addr = reverseGeocode(context, best.latitude, best.longitude)
        val ts = SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault()).format(Date(best.time))
        Result.success(
            LocationSnapshot(
                latitude = best.latitude,
                longitude = best.longitude,
                accuracyMeters = best.accuracy,
                provider = best.provider ?: "unknown",
                addressLine = addr,
                timestamp = ts
            )
        )
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocode(context: Context, lat: Double, lon: Double): String {
        return try {
            if (!Geocoder.isPresent()) return "Geocoder unavailable on this device"
            val geocoder = Geocoder(context, Locale.getDefault())
            val list = geocoder.getFromLocation(lat, lon, 1)
            val a = list?.firstOrNull() ?: return "Address unavailable"
            listOfNotNull(a.subLocality, a.locality, a.adminArea, a.countryName)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(", ")
                .ifBlank { a.getAddressLine(0) ?: "Address unavailable" }
        } catch (_: Exception) {
            "Reverse geocoding offline/unavailable"
        }
    }

    fun openNearbyPlacesInMaps(context: Context, categoryQuery: String, snapshot: LocationSnapshot?) {
        val uri = if (snapshot != null) {
            Uri.parse("geo:${snapshot.latitude},${snapshot.longitude}?q=${Uri.encode(categoryQuery)}")
        } else {
            Uri.parse("geo:0,0?q=${Uri.encode(categoryQuery)}")
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) {
            try {
                val web = Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(categoryQuery)}")
                context.startActivity(Intent(Intent.ACTION_VIEW, web).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Exception) {
            }
        }
    }
}
