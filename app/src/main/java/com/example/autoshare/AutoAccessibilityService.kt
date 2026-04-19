package com.example.autoshare

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AutoAccessibilityService : AccessibilityService() {

    private lateinit var prefs: AppPreferences

    private val pairingKeywords = listOf("PAIR", "OK", "CONNECT", "ALLOW", "ACCEPT", "YES")

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = AppPreferences(this)
        DebugLogger.i("Accessibility Service connected and ready.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // Hard gate: do nothing if automation is off
        if (!::prefs.isInitialized) return
        if (!prefs.isServiceRunning) return

        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return

        val rootNode = rootInActiveWindow ?: return

        try {
            handlePairingDialog(rootNode)
            handleBluetoothPicker(rootNode)
        } finally {
            // Don't recycle rootInActiveWindow — Android manages it
        }
    }

    /**
     * Auto-click the PAIR/OK/ALLOW button on system pairing dialogs.
     * Only active within 15 seconds of a verified pairing request.
     */
    private fun handlePairingDialog(rootNode: AccessibilityNodeInfo) {
        val timeSincePairing = System.currentTimeMillis() - prefs.pairingActiveTime
        if (timeSincePairing > 15_000) return

        for (keyword in pairingKeywords) {
            if (findAndClickByText(rootNode, keyword)) {
                DebugLogger.i("Clicked pairing button: '$keyword'")
                // Reset so we don't keep clicking after the dialog is dismissed
                prefs.pairingActiveTime = 0L
                break
            }
        }
    }

    /**
     * Auto-click the target device in the Bluetooth file picker.
     * Only active within 45 seconds of a file push attempt.
     * Searches for: runtimeDeviceName → targetDeviceName → runtimeMac → targetMacAddress
     */
    private fun handleBluetoothPicker(rootNode: AccessibilityNodeInfo) {
        val timeSincePush = System.currentTimeMillis() - prefs.filePushTime
        if (timeSincePush > 45_000) return

        // If we're in a generic share sheet, click "Bluetooth" first
        if (findAndClickByText(rootNode, "Bluetooth")) {
            DebugLogger.d("Clicked 'Bluetooth' in share sheet.")
            return // Let the next event handle the device picker
        }

        // Search order: runtime name (most accurate) → user config name → runtime MAC → user MAC
        val runtimeName = prefs.runtimeDeviceName
        val userTargetName = prefs.targetDeviceName
        val runtimeMac = prefs.runtimeMac
        val userMac = prefs.targetMacAddress

        when {
            runtimeName.isNotEmpty() && findAndClickByText(rootNode, runtimeName) -> {
                DebugLogger.i("Clicked device by runtime name: '$runtimeName'")
            }
            userTargetName.isNotEmpty() && findAndClickByText(rootNode, userTargetName) -> {
                DebugLogger.i("Clicked device by user name: '$userTargetName'")
            }
            runtimeMac.isNotEmpty() && findAndClickByText(rootNode, runtimeMac) -> {
                DebugLogger.i("Clicked device by runtime MAC: '$runtimeMac'")
            }
            userMac.isNotEmpty() && findAndClickByText(rootNode, userMac) -> {
                DebugLogger.i("Clicked device by user MAC: '$userMac'")
            }
        }
    }

    private fun findAndClickByText(rootNode: AccessibilityNodeInfo, targetText: String): Boolean {
        val nodes = rootNode.findAccessibilityNodeInfosByText(targetText)
        for (node in nodes) {
            if (node.isClickable) {
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                node.recycle()
                return true
            }
            // Walk up the tree to find a clickable parent
            var parent = node.parent
            var depth = 0
            while (parent != null && depth < 5) {
                if (parent.isClickable) {
                    parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    parent.recycle()
                    node.recycle()
                    return true
                }
                val oldParent = parent
                parent = parent.parent
                oldParent.recycle()
                depth++
            }
            parent?.recycle()
            node.recycle()
        }
        return false
    }

    override fun onInterrupt() {
        DebugLogger.e("Accessibility Service interrupted by system.")
    }
}
