package com.example.arlocationanchors

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat

/**
 * Android GPS adapter for the AR-independent LocationZoneManager.
 *
 * Only this class sees LocationManager or Android Location. AR screens receive
 * ZoneEngine events and POI IDs. Stale/inaccurate positions never grant permission
 * to place an object. A heartbeat expires the location even if Android stops
 * publishing location callbacks.
 */
class AndroidZoneEventSource(
    context: Context,
    private val zones: LocationZoneManager,
    private val onResult: (ZoneEngine.Result) -> Unit
) : LocationListener {
    companion object {
        private const val MAX_FIX_AGE_NANOS = 15_000_000_000L
        private const val MAX_ACCURACY_METERS = 50f
        private const val NEAREST_COUNT = 10
        private const val VISIBLE_METERS = 600.0
    }

    private val appContext = context.applicationContext
    private val gps = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private val registeredProviders = LinkedHashSet<String>()
    private var lastFix: Location? = null
    private val heartbeat = object : Runnable {
        override fun run() {
            if (!running) return
            refresh()
            handler.postDelayed(this, 1000L)
        }
    }

    fun pois(): List<GeoAnchor> = zones.all()

    /** Called from the UI thread. */
    fun start() {
        if (running) return
        running = true
        zones.reload()
        registerAvailableProviders()
        refresh()
        handler.removeCallbacks(heartbeat)
        handler.postDelayed(heartbeat, 1000L)
    }

    /** Stops GPS work and revokes permissions; never modifies stored POIs. */
    fun stop() {
        running = false
        handler.removeCallbacks(heartbeat)
        if (registeredProviders.isNotEmpty()) {
            try { gps.removeUpdates(this) } catch (_: SecurityException) { }
        }
        registeredProviders.clear()
        lastFix = null
        onResult(zones.locationUnavailable())
    }

    private fun registerAvailableProviders() {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) return
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (provider in registeredProviders) continue
            try {
                if (!gps.isProviderEnabled(provider)) continue
                gps.requestLocationUpdates(provider, 1000L, 0.75f, this, Looper.getMainLooper())
                registeredProviders.add(provider)
                gps.getLastKnownLocation(provider)?.let { fix ->
                    if (lastFix == null || fix.elapsedRealtimeNanos > lastFix!!.elapsedRealtimeNanos)
                        lastFix = fix
                }
            } catch (_: SecurityException) { /* permission may be revoked in Settings */ }
              catch (_: IllegalArgumentException) { /* provider may disappear */ }
        }
    }

    fun refresh() {
        if (!running) return
        // A provider disabled when the AR screen opened may be enabled later.
        registerAvailableProviders()
        val permission = ContextCompat.checkSelfPermission(appContext,
            Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val enabled = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) gps.isLocationEnabled
            else gps.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                gps.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) { false }
        val fix = lastFix?.takeIf { location ->
            permission && enabled && location.hasAccuracy() &&
                location.accuracy.isFinite() && location.accuracy <= MAX_ACCURACY_METERS &&
                SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos in 0L..MAX_FIX_AGE_NANOS &&
                location.latitude.isFinite() && location.longitude.isFinite() &&
                location.latitude in -90.0..90.0 && location.longitude in -180.0..180.0
        }
        onResult(if (fix == null) zones.locationUnavailable()
            else zones.updateLocation(fix.latitude, fix.longitude, VISIBLE_METERS, NEAREST_COUNT))
    }

    override fun onLocationChanged(location: Location) {
        if (!running) return
        if (lastFix == null || location.elapsedRealtimeNanos >= lastFix!!.elapsedRealtimeNanos)
            lastFix = location
        refresh()
    }

    override fun onProviderEnabled(provider: String) { refresh() }
    override fun onProviderDisabled(provider: String) { refresh() }
}
