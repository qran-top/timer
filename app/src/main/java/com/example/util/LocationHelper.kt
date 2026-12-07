package com.example.util

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.model.LocationPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

object LocationHelper {

    private const val FRESH_CACHE_MAX_AGE_MS = 60_000L
    private const val FRESH_CACHE_MAX_ACCURACY_M = 80f
    private const val SINGLE_FIX_TIMEOUT_MS = 5_000L

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarse = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        return fine || coarse
    }

    /**
     * Reads only the OS last-known cached location WITHOUT activating the GPS radio.
     * Returns null if no recent (<= 60s) accurate cached fix exists.
     */
    @SuppressLint("MissingPermission")
    suspend fun getRecentCachedLocationWithoutGps(context: Context): LocationPoint? =
        withContext(Dispatchers.IO) {
            if (!hasLocationPermission(context)) return@withContext null
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return@withContext null

            val lastKnown = getBestLastKnownLocation(lm) ?: return@withContext null
            val age = System.currentTimeMillis() - lastKnown.time
            val accurateEnough = !lastKnown.hasAccuracy() || lastKnown.accuracy <= FRESH_CACHE_MAX_ACCURACY_M
            if (age > FRESH_CACHE_MAX_AGE_MS || !accurateEnough) return@withContext null

            val address = withTimeoutOrNull(1500L) {
                getAddressText(context, lastKnown.latitude, lastKnown.longitude)
            } ?: ""

            LocationPoint(
                latitude = lastKnown.latitude,
                longitude = lastKnown.longitude,
                accuracy = lastKnown.accuracy,
                timestamp = lastKnown.time,
                addressName = address
            )
        }

    /**
     * Strictly on-demand single location fix.
     * Reuses a fresh cached fix if available (unless [forceFreshFix] is true), otherwise wakes
     * location hardware for a SINGLE fix and immediately releases/cancels it upon completion
     * or coroutine cancellation.
     */
    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(
        context: Context,
        forceFreshFix: Boolean = false
    ): LocationPoint? = withContext(Dispatchers.IO) {
        if (!hasLocationPermission(context)) return@withContext null

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext null

        val lastKnown = getBestLastKnownLocation(lm)
        val isFreshEnough = !forceFreshFix &&
            lastKnown != null &&
            (System.currentTimeMillis() - lastKnown.time) < FRESH_CACHE_MAX_AGE_MS &&
            (!lastKnown.hasAccuracy() || lastKnown.accuracy <= FRESH_CACHE_MAX_ACCURACY_M)

        val rawLocation: Location? = if (isFreshEnough) {
            lastKnown
        } else {
            fetchSingleLocation(context, lm) ?: lastKnown
        }

        if (rawLocation == null) return@withContext null

        val address = withTimeoutOrNull(1800L) {
            getAddressText(context, rawLocation.latitude, rawLocation.longitude)
        } ?: ""

        LocationPoint(
            latitude = rawLocation.latitude,
            longitude = rawLocation.longitude,
            accuracy = rawLocation.accuracy,
            timestamp = rawLocation.time,
            addressName = address
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchSingleLocation(
        context: Context,
        lm: LocationManager
    ): Location? = withTimeoutOrNull(SINGLE_FIX_TIMEOUT_MS) {
        val provider = pickBestProvider(lm) ?: return@withTimeoutOrNull null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation {
                    try { signal.cancel() } catch (_: Exception) {}
                }
                try {
                    lm.getCurrentLocation(
                        provider,
                        signal,
                        context.mainExecutor
                    ) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                } catch (_: Exception) {
                    try { signal.cancel() } catch (_: Exception) {}
                    if (cont.isActive) cont.resume(null)
                }
            }
        } else {
            suspendCancellableCoroutine { cont ->
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        try { lm.removeUpdates(this) } catch (_: Exception) {}
                        if (cont.isActive) cont.resume(location)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                cont.invokeOnCancellation {
                    try { lm.removeUpdates(listener) } catch (_: Exception) {}
                }
                try {
                    @Suppress("DEPRECATION")
                    lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                } catch (_: Exception) {
                    try { lm.removeUpdates(listener) } catch (_: Exception) {}
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun pickBestProvider(lm: LocationManager): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            lm.allProviders.contains(LocationManager.FUSED_PROVIDER) &&
            lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)
        ) {
            return LocationManager.FUSED_PROVIDER
        }
        return when {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> null
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownLocation(lm: LocationManager): Location? {
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        var best: Location? = null
        for (p in providers) {
            val loc = try { lm.getLastKnownLocation(p) } catch (_: Exception) { null }
            if (loc != null && (best == null || loc.time > best.time)) {
                best = loc
            }
        }
        return best
    }

    private fun getAddressText(context: Context, lat: Double, lng: Double): String {
        return try {
            val geocoder = Geocoder(context, Locale("ar"))
            @Suppress("DEPRECATION")
            val list: List<Address>? = geocoder.getFromLocation(lat, lng, 1)
            if (!list.isNullOrEmpty()) {
                val addr = list[0]
                val street = addr.thoroughfare ?: addr.featureName ?: ""
                val locality = addr.subLocality ?: addr.locality ?: ""
                listOf(street, locality).filter { it.isNotBlank() }.distinct().joinToString("، ")
            } else {
                ""
            }
        } catch (_: Exception) {
            ""
        }
    }
}
