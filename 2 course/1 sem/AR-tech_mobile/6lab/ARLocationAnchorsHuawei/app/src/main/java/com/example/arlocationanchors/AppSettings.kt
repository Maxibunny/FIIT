package com.example.arlocationanchors

import android.content.Context

/** Настройки, которые должны сохраняться даже после перезапуска приложения. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("geo_ar_settings", Context.MODE_PRIVATE)
    var cutoffMeters: Int
        get() = prefs.getInt("cutoff", 600).coerceIn(25, 2000)
        set(v) = prefs.edit().putInt("cutoff", v.coerceIn(25, 2000)).apply()
    /** Only the compass HUD selects this target; other latest-five markers still render. */
    var guideTargetId: Long
        get() = prefs.getLong("guide_target_id", -1L)
        set(v) = prefs.edit().putLong("guide_target_id", v).apply()
    /** Off by default: keep the recognized surface visible but unobtrusive. */
    var showPlaneGrid: Boolean
        get() = prefs.getBoolean("show_plane_grid", false)
        set(v) = prefs.edit().putBoolean("show_plane_grid", v).apply()
    /** Heavy ArUco ImageAnalysis starts only when the user explicitly selects it. */
    var precisionModeEnabled: Boolean
        get() = prefs.getBoolean("precision_mode_enabled", false)
        set(v) = prefs.edit().putBoolean("precision_mode_enabled", v).apply()
    /** По умолчанию только кролики: GPS-пины показываются отдельно по запросу. */
    var showGpsMarkers: Boolean
        get() = prefs.getBoolean("show_gps_markers", false)
        set(v) = prefs.edit().putBoolean("show_gps_markers", v).apply()
    /** Default ON: render every saved POI and relocalize all nearby ORB references. */
    var showAllArMarkers: Boolean
        get() = prefs.getBoolean("show_all_ar_markers", true)
        set(value) = prefs.edit().putBoolean("show_all_ar_markers", value).apply()
    var show3d: Boolean
        get() = prefs.getBoolean("show_3d", true)
        set(v) = prefs.edit().putBoolean("show_3d", v).apply()
    var selectedId: Long
        get() = prefs.getLong("selected_id", -1L)
        set(v) = prefs.edit().putLong("selected_id", v).apply()
    /** Persistent link to physical ArUco #0 (not a persistent ARCore world anchor). */
    var precisionAnchorId: Long
        get() = prefs.getLong("precision_anchor_id", -1L)
        set(v) = prefs.edit().putLong("precision_anchor_id", v).apply()
    var precisionU: Float
        get() = prefs.getFloat("precision_u", 0.5f).coerceIn(0f, 1f)
        set(v) = prefs.edit().putFloat("precision_u", v.coerceIn(0f, 1f)).apply()
    var precisionV: Float
        get() = prefs.getFloat("precision_v", 0.5f).coerceIn(0f, 1f)
        set(v) = prefs.edit().putFloat("precision_v", v.coerceIn(0f, 1f)).apply()
}

