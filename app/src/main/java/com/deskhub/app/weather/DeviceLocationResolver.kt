package com.deskhub.app.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ResolvedLocation(
    val cityLabel: String,
    val latitude: Double,
    val longitude: Double
)

/**
 * Resolves the user's current city/district using Android LocationManager + Geocoder
 * when ACCESS_COARSE_LOCATION is granted, and gracefully falls back to IP geolocation
 * so weather works automatically even before location permission is granted.
 */
class DeviceLocationResolver(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    suspend fun resolveLocation(): Result<ResolvedLocation> = withContext(Dispatchers.IO) {
        // 1. Try Android device location first when permission is granted
        if (hasLocationPermission()) {
            val deviceLoc = getBestLastKnownLocation()
            if (deviceLoc != null) {
                val label = reverseGeocodeDistrict(deviceLoc.latitude, deviceLoc.longitude)
                    ?: "目前位置"
                return@withContext Result.success(
                    ResolvedLocation(
                        cityLabel = label,
                        latitude = deviceLoc.latitude,
                        longitude = deviceLoc.longitude
                    )
                )
            }
        }

        // 2. Graceful network IP geolocation fallback (no API key required)
        runCatching {
            val req = Request.Builder().url("https://ipwho.is/").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("網路定位失敗 (${resp.code})")
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val lat = root["latitude"]?.jsonPrimitive?.doubleOrNull ?: error("無座標")
                val lon = root["longitude"]?.jsonPrimitive?.doubleOrNull ?: error("無座標")
                val city = root["city"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                    ?: root["region"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                    ?: "目前位置"
                val localized = reverseGeocodeDistrict(lat, lon) ?: city
                ResolvedLocation(cityLabel = localized, latitude = lat, longitude = lon)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownLocation(): Location? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (p in providers) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) {
                best = loc
            }
        }
        return best
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocodeDistrict(lat: Double, lon: Double): String? {
        return runCatching {
            if (!Geocoder.isPresent()) return null
            val geocoder = Geocoder(context, Locale.TRADITIONAL_CHINESE)
            val list = geocoder.getFromLocation(lat, lon, 1)
            val addr = list?.firstOrNull() ?: return null
            // Prefer district (e.g. "東區", "信義區") like iOS Weather, fallback to locality/adminArea
            addr.subLocality?.takeIf { it.isNotBlank() }
                ?: addr.locality?.takeIf { it.isNotBlank() }
                ?: addr.subAdminArea?.takeIf { it.isNotBlank() }
                ?: addr.adminArea?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
