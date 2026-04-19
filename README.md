# AutoShare 🚀

**AutoShare** is a production-grade Android utility designed for autonomous Bluetooth automation. It enables hands-free file transfers by programmatically bypassing system pairing dialogs and automating the "Share via Bluetooth" workflow using Android's Accessibility and Background Services.

---

## ✨ Key Features

- **Autonomous Pairing**: Uses `AccessibilityService` to automatically click "Pair", "OK", or "Allow" on system pairing dialogs.
- **Universal Target Capture**: Dynamically locks onto incoming pairing requests even if the device name hasn't been resolved by Android yet.
- **Smart File Picker Automation**: Automatically identifies and clicks your target device within the system Bluetooth file picker.
- **Background Persistence**: Runs as a `ForegroundService` with a live notification to ensure the process isn't killed by the OS.
- **Live Debug Console**: In-app log viewer to monitor Bluetooth events, bond states, and automation steps in real-time.
- **Advanced Security**: Uses `FileProvider` and persistable URI permissions to securely handle file sharing across process boundaries.

---

## 🛠 How to Use

### 1. Initial Setup (Permissions)
To function correctly, AutoShare requires several critical permissions:
- **Accessibility Service**: Go to `Settings > Accessibility > AutoShare` and turn it **ON**. This allows the app to interact with system dialogs.
- **Notifications**: Allow notifications to see the live countdown and automation status.
- **Bluetooth & Location**: Grant these when prompted to enable device scanning and pairing.

### 2. Configure the Automation
1. **Target Device**: 
   - Enter the **Name** of the receiver device (e.g., "Galaxy S23").
   - *Optional*: Enter the **MAC Address** for higher precision.
   - *Note*: You can leave the name blank if you want the app to lock onto the **first** device that attempts to pair with you.
2. **Payload**: Click the file icon to pick the local file you want to share automatically.

### 3. Start the Flow
1. Tap **"Start Automation"**.
2. The app will request to make your device **Discoverable** for 300 seconds. Accept this so the receiver can find you.
3. The Status Card for "Accessibility Service" should show **Active**.

### 4. Initiate Pairing
- From the **Receiver Device**, scan for Bluetooth devices and tap on your Sender's name.
- **AutoShare handles the rest**:
  - It detects the pairing request.
  - Accessibility clicks "Pair" automatically.
  - A **30-second countdown** begins in the notification tray.
  - Once the countdown ends, the share intent launches.
  - Accessibility clicks the target device in the Bluetooth picker.
  - **Success!** The process resets automatically to wait for the next transfer.

---

## 🔍 How It Works (Internal Logic)

1. **Monitoring**: `AutoShareService` (Foreground Service) registers a dynamic `BroadcastReceiver` to listen for `ACTION_PAIRING_REQUEST` and `ACTION_BOND_STATE_CHANGED`.
2. **Detection**: When a pairing request matches your criteria (or a "Universal Capture" occurs), a 15-second "Pairing Window" is opened.
3. **UI Interaction**: `AutoAccessibilityService` scans the screen. If it finds a pairing keyword (like "PAIR") within that 15s window, it clicks it.
4. **Handoff**: Once bonded, the Service starts a 30s countdown. This gives the Bluetooth stack time to stabilize.
5. **Payload Push**: The app fires an `ACTION_SEND` intent specifically targeted at the Bluetooth subsystem (`com.android.bluetooth`).
6. **Selection**: The Accessibility Service watches for the Bluetooth device picker and clicks the device matching your target name or MAC address.
7. **Cleanup**: State is reset, and the app returns to a monitoring state.

---

## ⚠️ Important Notes

- **Battery Optimization**: For best results, disable "Battery Optimization" for AutoShare in system settings to prevent background pauses.
- **Discoverability**: Android restricts discoverability to a maximum of 300 seconds. If your receiver takes longer than 5 minutes to find you, you may need to restart the automation.
- **OEM Variations**: While the app is designed for universal compatibility, some highly customized Android skins (MIUI, ColorOS) may require "Display pop-up windows while running in the background" to be enabled manually.

---

## 👨‍💻 Developer Notes

Built with **Kotlin** and **Jetpack Compose**.
- `AutoShareService.kt`: Core background logic and receiver management.
- `AutoAccessibilityService.kt`: UI automation and screen scraping.
- `DebugLogger.kt`: Reactive log stream for the UI console.
- `AppPreferences.kt`: State management and persistence.
