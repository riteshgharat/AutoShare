package com.example.autoshare

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DebugLogger {
    private const val TAG = "AutoShare"
    private const val MAX_LOGS = 100

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val dateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun d(message: String) {
        Log.d(TAG, message)
        appendLog("[DEBUG] $message")
    }

    fun e(message: String, throwable: Throwable? = null) {
        val fullMsg = if (throwable != null) "$message: ${throwable.message}" else message
        Log.e(TAG, fullMsg, throwable)
        appendLog("[ERROR] $fullMsg")
    }

    fun i(message: String) {
        Log.i(TAG, message)
        appendLog("[INFO] $message")
    }

    private fun appendLog(log: String) {
        val timestamp = dateFormat.format(Date())
        val newLog = "[$timestamp] $log"
        _logs.value = (_logs.value + newLog).takeLast(MAX_LOGS)
    }
    
    fun clear() {
        _logs.value = emptyList()
    }
}
