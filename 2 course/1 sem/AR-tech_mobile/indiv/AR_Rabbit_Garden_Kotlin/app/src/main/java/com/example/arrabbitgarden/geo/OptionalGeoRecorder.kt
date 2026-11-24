package com.example.arrabbitgarden.geo

import com.example.arrabbitgarden.core.*

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat

/** GPS из Android LocationManager без Google Play Services; НЕ управляет AR-якорями. */
class OptionalGeoRecorder(private val context: Context) : LocationListener {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var latest: Location? = null
    private var listening = false

    fun start() {
        if (listening || !hasPermission()) return
        try {
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                if (!manager.isProviderEnabled(provider)) continue
                @Suppress("MissingPermission")
                manager.getLastKnownLocation(provider)?.let { accept(it) }
                @Suppress("MissingPermission")
                manager.requestLocationUpdates(provider, 2200L, 1f, this, Looper.getMainLooper())
            }
            listening = true
        } catch (_: Exception) { /* Датчик недоступен: AR без GPS продолжает работу. */ }
    }

    fun stop() {
        if (listening) try { manager.removeUpdates(this) } catch (_: Exception) { }
        listening = false
    }

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun accept(value: Location) {
        // Не заменяем хороший свежий fix старым неточным lastKnownLocation.
        if (latest == null || value.time > latest!!.time ||
            (value.time == latest!!.time && value.accuracy < latest!!.accuracy)) latest = value
    }

    override fun onLocationChanged(location: Location) { accept(location) }
    override fun onProviderDisabled(provider: String) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    @Deprecated("Legacy LocationListener API")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    /** Возвращает только свежий, обоснованно пригодный fix; иначе null. */
    fun currentFix(): Location? = latest?.takeIf { fix ->
        fix.hasAccuracy() && fix.accuracy in 0f..80f &&
            (System.currentTimeMillis() - fix.time) in 0L..120_000L
    }
}
