package com.example.autoshare

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import java.io.File

class AutoShareService : Service() {

    companion object {
        const val ACTION_PUSH_FILE = "com.example.autoshare.ACTION_PUSH_FILE"
        const val ACTION_STOP_SERVICE = "com.example.autoshare.ACTION_STOP_SERVICE"
        const val CHANNEL_ID = "AutoShareServiceChannel"
        const val NOTIFICATION_ID = 1
        const val COUNTDOWN_SECONDS = 30
    }

    private lateinit var prefs: AppPreferences
    private var bluetoothReceiver: BroadcastReceiver? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var countdownRunnable: Runnable? = null

    // ───────────────────────── Lifecycle ─────────────────────────

    override fun onCreate() {
        super.onCreate()
        prefs = AppPreferences(this)
        createNotificationChannel()
        registerDynamicBluetoothReceiver()
        DebugLogger.i("Service created. Dynamic BT receiver registered. Ready for pairing events.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        DebugLogger.d("onStartCommand: action=$action")

        if (action == ACTION_STOP_SERVICE) {
            DebugLogger.i("Stop command received. Full shutdown.")
            fullShutdown()
            return START_NOT_STICKY
        }

        // Start as foreground service
        val notification = createNotification("Monitoring for Bluetooth pairing requests...")
        startForeground(NOTIFICATION_ID, notification)
        DebugLogger.i("Foreground service started. Listening for BT events.")

        if (action == ACTION_PUSH_FILE) {
            DebugLogger.d("ACTION_PUSH_FILE received in onStartCommand")
            pushFile()
        }

        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelCountdown()
        unregisterDynamicReceiver()
        prefs.cleanupOnStop()
        DebugLogger.i("Service destroyed. All resources released.")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ───────────────────────── Full Shutdown ─────────────────────────

    private fun fullShutdown() {
        cancelCountdown()
        unregisterDynamicReceiver()
        prefs.cleanupOnStop()
        stopForeground(true)
        stopSelf()
        DebugLogger.i("Full shutdown complete.")
    }

    // ───────────────────────── Dynamic Bluetooth Receiver ─────────────────────────

    private fun registerDynamicBluetoothReceiver() {
        bluetoothReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val action = intent.action ?: return
                val device: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)

                DebugLogger.d("BT Event: $action | Name=${device?.name ?: "null"} | MAC=${device?.address ?: "null"}")

                if (!prefs.isServiceRunning) {
                    DebugLogger.d("Service not running — ignoring.")
                    return
                }

                when (action) {
                    BluetoothDevice.ACTION_PAIRING_REQUEST -> handlePairingRequest(device)
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> handleBondStateChanged(intent, device)
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(bluetoothReceiver, filter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(bluetoothReceiver, filter)
        }
    }

    private fun unregisterDynamicReceiver() {
        try {
            bluetoothReceiver?.let {
                unregisterReceiver(it)
                DebugLogger.d("Dynamic BT receiver unregistered.")
            }
        } catch (e: Exception) {
            DebugLogger.e("Error unregistering BT receiver", e)
        }
        bluetoothReceiver = null
    }

    // ───────────────────────── Pairing Request Handler ─────────────────────────

    private fun handlePairingRequest(device: BluetoothDevice?) {
        if (prefs.isPushInProgress) {
            DebugLogger.d("Push already in progress — ignoring new pairing request.")
            return
        }

        val userTargetName = prefs.targetDeviceName
        val userTargetMac = prefs.targetMacAddress
        val devName = device?.name ?: ""
        val devMac = device?.address ?: ""

        DebugLogger.d("PAIRING_REQUEST → userTarget='$userTargetName' | incoming='$devName' ($devMac)")

        val isNameMatch = userTargetName.isNotEmpty() && devName.contains(userTargetName, ignoreCase = true)
        val isMacMatch = userTargetMac.isNotEmpty() && devMac.equals(userTargetMac, ignoreCase = true)

        when {
            isNameMatch || isMacMatch -> {
                DebugLogger.i("✓ Pairing MATCHED target (name=$isNameMatch, mac=$isMacMatch)")
                prefs.pairingActiveTime = System.currentTimeMillis()
                if (devMac.isNotEmpty()) {
                    prefs.runtimeMac = devMac
                    DebugLogger.d("Captured runtime MAC: $devMac")
                }
                updateNotificationState("Pairing with ${devName.ifEmpty { devMac }}...")
            }
            // Universal capture: name field is empty (Android didn't resolve it yet)
            devName.isEmpty() && devMac.isNotEmpty() -> {
                DebugLogger.i("✓ Universal Capture: name not resolved. Locking MAC: $devMac")
                prefs.runtimeMac = devMac
                prefs.pairingActiveTime = System.currentTimeMillis()
                updateNotificationState("Pairing with $devMac...")
            }
            else -> {
                DebugLogger.d("✗ Pairing IGNORED — no match for '$devName' ($devMac)")
            }
        }
    }

    // ───────────────────────── Bond State Handler ─────────────────────────

    private fun handleBondStateChanged(intent: Intent, device: BluetoothDevice?) {
        val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
        val devName = device?.name ?: ""
        val devMac = device?.address ?: ""
        val stateStr = when (bondState) {
            BluetoothDevice.BOND_NONE -> "BOND_NONE"
            BluetoothDevice.BOND_BONDING -> "BOND_BONDING"
            BluetoothDevice.BOND_BONDED -> "BOND_BONDED"
            else -> "UNKNOWN($bondState)"
        }
        DebugLogger.d("BOND_STATE → $stateStr | '$devName' ($devMac)")

        if (bondState != BluetoothDevice.BOND_BONDED) return

        if (prefs.isPushInProgress) {
            DebugLogger.d("Push already in progress — ignoring bond event.")
            return
        }

        val userTargetName = prefs.targetDeviceName
        val userTargetMac = prefs.targetMacAddress
        val runtimeMac = prefs.runtimeMac

        val isNameMatch = userTargetName.isNotEmpty() && devName.contains(userTargetName, ignoreCase = true)
        val isUserMacMatch = userTargetMac.isNotEmpty() && devMac.equals(userTargetMac, ignoreCase = true)
        val isRuntimeMacMatch = runtimeMac.isNotEmpty() && devMac.equals(runtimeMac, ignoreCase = true)
        val recentPairing = (System.currentTimeMillis() - prefs.pairingActiveTime) < 60_000

        DebugLogger.d("BOND_BONDED check: nameMatch=$isNameMatch, userMac=$isUserMacMatch, runtimeMac=$isRuntimeMacMatch, recentPairing=$recentPairing")

        if (isNameMatch || isUserMacMatch || isRuntimeMacMatch || recentPairing) {
            // Save the resolved device name for the Bluetooth picker
            if (devName.isNotEmpty()) {
                prefs.runtimeDeviceName = devName
                DebugLogger.d("Resolved runtime device name: $devName")
            }
            DebugLogger.i("✓ Device bonded. Triggering file push.")
            pushFile()
        } else {
            DebugLogger.d("✗ BOND_BONDED but no match — skipping.")
        }
    }

    // ───────────────────────── File Push Logic ─────────────────────────

    private fun pushFile() {
        if (prefs.isPushInProgress) {
            DebugLogger.d("pushFile() called but push already in progress — skipping.")
            return
        }
        prefs.isPushInProgress = true
        DebugLogger.i("pushFile() starting...")

        mainHandler.post {
            android.widget.Toast.makeText(this, "Target paired! File push in ${COUNTDOWN_SECONDS}s...", android.widget.Toast.LENGTH_LONG).show()
        }

        val rawPath = prefs.filePath
        DebugLogger.d("File path: '$rawPath'")

        if (rawPath.isEmpty()) {
            DebugLogger.e("File path is EMPTY!")
            updateNotificationState("ERROR: No file selected!")
            prefs.isPushInProgress = false
            return
        }

        // Resolve the URI
        val contentUri: Uri = if (rawPath.startsWith("content://")) {
            DebugLogger.d("Using content:// URI directly.")
            Uri.parse(rawPath)
        } else {
            val file = File(rawPath)
            DebugLogger.d("File path: exists=${file.exists()}")
            if (!file.exists()) {
                DebugLogger.e("File not found: ${file.absolutePath}")
                updateNotificationState("ERROR: File not found!")
                prefs.isPushInProgress = false
                return
            }
            try {
                FileProvider.getUriForFile(this, "${packageName}.fileprovider", file).also {
                    DebugLogger.d("FileProvider URI: $it")
                }
            } catch (e: Exception) {
                DebugLogger.e("FileProvider failed", e)
                updateNotificationState("ERROR: FileProvider failed!")
                prefs.isPushInProgress = false
                return
            }
        }

        // Build the share intent
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = android.content.ClipData.newRawUri("", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        }

        DebugLogger.d("Share intent built. Starting ${COUNTDOWN_SECONDS}s countdown...")

        // Start the countdown
        var countdown = COUNTDOWN_SECONDS
        countdownRunnable = object : Runnable {
            override fun run() {
                if (!prefs.isServiceRunning) {
                    DebugLogger.d("Service stopped during countdown — aborting push.")
                    prefs.isPushInProgress = false
                    return
                }

                if (countdown > 0) {
                    updateNotificationState("Pushing file in $countdown seconds...")
                    if (countdown % 5 == 0 || countdown <= 5) {
                        DebugLogger.d("Countdown: $countdown...")
                    }
                    countdown--
                    mainHandler.postDelayed(this, 1000)
                } else {
                    launchShareIntent(shareIntent)
                }
            }
        }
        mainHandler.post(countdownRunnable!!)
    }

    private fun launchShareIntent(shareIntent: Intent) {
        DebugLogger.i("Countdown complete. Launching share intent.")
        prefs.filePushTime = System.currentTimeMillis()
        updateNotificationState("Sending file via Bluetooth...")

        mainHandler.post {
            android.widget.Toast.makeText(this, "Pushing file now...", android.widget.Toast.LENGTH_SHORT).show()
        }

        try {
            DebugLogger.d("startActivity() with com.android.bluetooth package...")
            startActivity(shareIntent)
            DebugLogger.i("Share intent launched successfully.")
            updateNotificationState("File sent! Waiting for picker interaction...")

            // Schedule reset after the accessibility service window (45 seconds)
            mainHandler.postDelayed({
                DebugLogger.i("Transfer cycle complete. Resetting for next device.")
                prefs.resetForNextTransfer()
                updateNotificationState("Monitoring for Bluetooth pairing requests...")
            }, 45_000)

        } catch (e: Exception) {
            DebugLogger.e("Direct Bluetooth intent failed", e)
            try {
                // Fallback: use chooser without package restriction
                val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_STREAM, shareIntent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
                    clipData = shareIntent.clipData
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val chooser = Intent.createChooser(fallbackIntent, "Share File via Bluetooth")
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(chooser)
                DebugLogger.i("Fallback chooser launched.")
                updateNotificationState("File sent via chooser. Select Bluetooth.")

                mainHandler.postDelayed({
                    prefs.resetForNextTransfer()
                    updateNotificationState("Monitoring for Bluetooth pairing requests...")
                }, 45_000)

            } catch (e2: Exception) {
                DebugLogger.e("Fallback chooser also failed", e2)
                updateNotificationState("ERROR: Could not share file!")
                prefs.resetForNextTransfer()
            }
        }
    }

    // ───────────────────────── Countdown Management ─────────────────────────

    private fun cancelCountdown() {
        countdownRunnable?.let {
            mainHandler.removeCallbacks(it)
            DebugLogger.d("Countdown cancelled.")
        }
        countdownRunnable = null
    }

    // ───────────────────────── Notification ─────────────────────────

    private fun createNotification(text: String): Notification {
        val stopIntent = Intent(this, AutoShareService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPendingIntent = android.app.PendingIntent.getService(
            this, 0, stopIntent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AutoShare")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPendingIntent)
            .build()
    }

    private fun updateNotificationState(text: String) {
        try {
            val notification = createNotification(text)
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            DebugLogger.e("Notification update failed", e)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "AutoShare Service",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            serviceChannel.description = "Shows automation status and file transfer countdown"
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }
}
