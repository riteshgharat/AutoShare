package com.example.autoshare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.autoshare.ui.theme.AutoShareTheme

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AutoShareTheme {
                MainScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    
    var deviceName by remember { mutableStateOf(prefs.targetDeviceName) }
    var macAddress by remember { mutableStateOf(prefs.targetMacAddress) }
    var filePath by remember { mutableStateOf(prefs.filePath) }
    var isRunning by remember { mutableStateOf(prefs.isServiceRunning) }
    
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let {
                // Persist permission so the URI survives across app restarts
                try {
                    context.contentResolver.takePersistableUriPermission(
                        it, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (e: Exception) {
                    DebugLogger.e("Failed to persist URI permission", e)
                }
                filePath = it.toString()
                prefs.filePath = filePath
                DebugLogger.d("File selected: $filePath")
            }
        }
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    LaunchedEffect(Unit) {
        val permissions = mutableListOf(
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_ADMIN,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_SCAN)
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("AutoShare Control", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── Status Section ──
            StatusCard(
                title = "Accessibility Service",
                active = isAccessibilityServiceEnabled(context),
                icon = Icons.Default.Accessibility,
                onAction = {
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    context.startActivity(intent)
                }
            )

            HorizontalDivider()

            // ── Configuration Section (scrollable area) ──
            Column(
                modifier = Modifier.weight(0.4f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Target Device", style = MaterialTheme.typography.titleMedium)
                
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it; prefs.targetDeviceName = it },
                    label = { Text("Bluetooth Device Name") },
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Default.Bluetooth, contentDescription = null) },
                    singleLine = true
                )

                OutlinedTextField(
                    value = macAddress,
                    onValueChange = { macAddress = it; prefs.targetMacAddress = it },
                    label = { Text("MAC Address (Optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Default.Dns, contentDescription = null) },
                    singleLine = true
                )

                Text("Payload", style = MaterialTheme.typography.titleMedium)

                OutlinedTextField(
                    value = filePath,
                    onValueChange = { filePath = it; prefs.filePath = it },
                    label = { Text("Local File Path") },
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { filePickerLauncher.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Default.FileOpen, contentDescription = "Pick File")
                        }
                    },
                    singleLine = true,
                    readOnly = true
                )
            }

            // ── Live Debug Logs ──
            Text("Live Debug Logs", style = MaterialTheme.typography.titleSmall)
            val logs by DebugLogger.logs.collectAsState()
            val listState = rememberLazyListState()

            LaunchedEffect(logs.size) {
                if (logs.isNotEmpty()) {
                    listState.animateScrollToItem(logs.size - 1)
                }
            }
            
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.6f)
                    .background(MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small)
                    .padding(8.dp)
            ) {
                if (logs.isEmpty()) {
                    Text(
                        "No logs yet. Start automation to begin.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    LazyColumn(state = listState) {
                        items(logs) { log ->
                            Text(
                                text = log,
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                color = when {
                                    log.contains("[ERROR]") -> MaterialTheme.colorScheme.error
                                    log.contains("[INFO]") -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }

            // ── Action Button ──
            Button(
                onClick = { 
                    if (isRunning) {
                        // Full stop: kill service, clear state
                        context.stopService(Intent(context, AutoShareService::class.java))
                        prefs.cleanupOnStop()
                        isRunning = false
                        DebugLogger.i("Automation STOPPED by user.")
                    } else {
                        // Start: enable Bluetooth discoverability, then launch service
                        val discoverableIntent = Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                            putExtra(android.bluetooth.BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                        }
                        try {
                            context.startActivity(discoverableIntent)
                        } catch (e: Exception) {
                            DebugLogger.e("Discoverable request failed", e)
                        }

                        prefs.resetForNextTransfer() // Clean slate
                        prefs.isServiceRunning = true
                        checkAndStartService(context)
                        isRunning = true
                        DebugLogger.i("Automation STARTED. Listening for pairing requests...")
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                enabled = filePath.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(
                    if (isRunning) Icons.Default.Stop else Icons.Default.PlayArrow, 
                    contentDescription = null
                )
                Spacer(Modifier.width(8.dp))
                Text(if (isRunning) "Stop Automation" else "Start Automation", fontSize = 18.sp)
            }
        }
    }
}

@Composable
fun StatusCard(title: String, active: Boolean, icon: ImageVector, onAction: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (active) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(if (active) "Active" else "Inactive", fontSize = 12.sp)
            }
            TextButton(onClick = onAction) {
                Text(if (active) "Configure" else "Enable")
            }
        }
    }
}

fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val service = "${context.packageName}/${AutoAccessibilityService::class.java.canonicalName}"
    val accessibilityEnabled = Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
    if (accessibilityEnabled == 1) {
        val settingValue = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return settingValue?.contains(service) == true
    }
    return false
}

fun checkAndStartService(context: Context) {
    val intent = Intent(context, AutoShareService::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}