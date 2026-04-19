package com.example.autoshare

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Static manifest receiver — only handles PAIRING_REQUEST as a safety net.
 * 
 * The primary BT handling is done by the dynamic receiver inside AutoShareService.
 * This static receiver exists purely because PAIRING_REQUEST is one of the few
 * implicit broadcasts Android still delivers to manifest-registered receivers,
 * and can serve as a wake-up signal if the dynamic receiver somehow missed it.
 *
 * It does NOT handle BOND_STATE_CHANGED — that broadcast is unreliable for
 * static receivers on Android 8+ and is handled exclusively by the dynamic receiver.
 */
class BluetoothReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_PAIRING_REQUEST) return

        val device: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        val prefs = AppPreferences(context)

        DebugLogger.d("Static receiver: PAIRING_REQUEST from ${device?.name ?: "Unknown"} (${device?.address})")

        if (!prefs.isServiceRunning) {
            DebugLogger.d("Static receiver: Service not running — ignoring.")
            return
        }

        // The dynamic receiver inside AutoShareService will handle the actual logic.
        // This static receiver just ensures the service is alive.
        // If the service died for some reason, restart it.
        try {
            val serviceIntent = Intent(context, AutoShareService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
            DebugLogger.d("Static receiver: Ensured service is alive.")
        } catch (e: Exception) {
            DebugLogger.e("Static receiver: Failed to ensure service", e)
        }
    }
}
