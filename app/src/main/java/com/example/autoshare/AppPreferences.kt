package com.example.autoshare

import android.content.Context
import android.content.SharedPreferences

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("AutoSharePrefs", Context.MODE_PRIVATE)

    // ── User-configured values (persisted across sessions, only changed by user in UI) ──

    var targetDeviceName: String
        get() = prefs.getString("target_device_name", "") ?: ""
        set(value) = prefs.edit().putString("target_device_name", value).apply()

    var targetMacAddress: String
        get() = prefs.getString("target_mac_address", "") ?: ""
        set(value) = prefs.edit().putString("target_mac_address", value).apply()

    var filePath: String
        get() = prefs.getString("file_path", "") ?: ""
        set(value) = prefs.edit().putString("file_path", value).apply()

    var isServiceRunning: Boolean
        get() = prefs.getBoolean("is_service_running", false)
        set(value) = prefs.edit().putBoolean("is_service_running", value).apply()

    // ── Runtime transient values (set during pairing/transfer, reset after each cycle) ──

    /** MAC address dynamically captured during pairing when Android didn't resolve the name */
    var runtimeMac: String
        get() = prefs.getString("runtime_mac", "") ?: ""
        set(value) = prefs.edit().putString("runtime_mac", value).apply()

    /** Device name resolved by Android after bonding completes */
    var runtimeDeviceName: String
        get() = prefs.getString("runtime_device_name", "") ?: ""
        set(value) = prefs.edit().putString("runtime_device_name", value).apply()

    /** Timestamp when a valid pairing request was detected */
    var pairingActiveTime: Long
        get() = prefs.getLong("pairing_active_time", 0L)
        set(value) = prefs.edit().putLong("pairing_active_time", value).apply()

    /** Timestamp when the file share intent was fired */
    var filePushTime: Long
        get() = prefs.getLong("file_push_time", 0L)
        set(value) = prefs.edit().putLong("file_push_time", value).apply()

    /** Guard flag to prevent concurrent pushFile() calls */
    var isPushInProgress: Boolean
        get() = prefs.getBoolean("is_push_in_progress", false)
        set(value) = prefs.edit().putBoolean("is_push_in_progress", value).apply()

    /**
     * Reset all transient state after a file transfer completes (or fails).
     * This prepares the system to accept the NEXT pairing request cleanly.
     */
    fun resetForNextTransfer() {
        prefs.edit()
            .putString("runtime_mac", "")
            .putString("runtime_device_name", "")
            .putLong("pairing_active_time", 0L)
            .putLong("file_push_time", 0L)
            .putBoolean("is_push_in_progress", false)
            .apply()
    }

    /**
     * Full cleanup when automation is stopped.
     * Clears all transient state but preserves user configuration.
     */
    fun cleanupOnStop() {
        resetForNextTransfer()
        isServiceRunning = false
    }
}
