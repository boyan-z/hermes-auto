# Building & Running Hermes Auto

Complete guide to build, install, and run the Hermes Auto Android app.

## Prerequisites

| Tool | Version | Check |
|------|---------|-------|
| Android Studio | Hedgehog (2023.1+) or Ladybug | `studio --version` |
| JDK | 17 | `java -version` |
| Android SDK | API 34 | In Android Studio SDK Manager |
| Android Device | 8.0+ (API 26) | Settings → About |

## Quick Build (APK)

```bash
# 1. Clone
git clone https://github.com/boyan-z/hermes-auto.git
cd hermes-auto

# 2. Build debug APK
./gradlew assembleDebug

# APK is at: app/build/outputs/apk/debug/app-debug.apk

# 3. Install on connected phone
adb install app/build/outputs/apk/debug/app-debug.apk

# Or build release (needs signing config)
./gradlew assembleRelease
```

## Android Studio Build

1. **Open** Android Studio → File → Open → select `hermes-auto/` folder
2. Wait for Gradle sync (first time: 2-5 minutes downloading dependencies)
3. **Connect phone** via USB with USB debugging enabled
4. Click **Run** (green triangle) or `Shift+F10`
5. Select your device → APK installs automatically

## Configuring the Hermes Server

The app needs your Hermes Agent API server to be reachable.

### On the Hermes server:

```bash
# Ensure API server is enabled
hermes config set api_server.enabled true
hermes config set api_server.host 0.0.0.0
hermes config set api_server.port 8642

# Get the API key
hermes config get api_server.key

# Restart gateway if running
hermes gateway restart
```

### On the phone (first launch):

1. Open Hermes Auto app
2. Tap the ⚙️ settings icon
3. Enter:
   - **API URL:** `http://<hermes-ip>:8642/v1/chat/completions`
   - **API Key:** (from `hermes config get api_server.key`)
   - **Model:** `hermes-agent` (uses your configured default)

### Network options:

| Method | URL Format | Best For |
|--------|-----------|----------|
| **Tailscale** (recommended) | `http://100.108.224.35:8642/...` | Anywhere, secure |
| **Local WiFi** | `http://192.168.1.100:8642/...` | Same network only |
| **SSH Tunnel** | `http://localhost:18642/...` (after `ssh -L`) | Manual, temporary |

## Android Auto Setup

### Enable Developer Mode (for testing)

1. Open Android Auto app on phone
2. Tap version number 10 times → Developer mode enabled
3. Tap ⋮ → Developer settings → enable "Unknown sources"

### Test with Desktop Head Unit (DHU)

No car needed — test on your computer:

```bash
# 1. Install DHU (part of Android SDK)
# In Android Studio: SDK Manager → SDK Tools → Android Auto Desktop Head Unit

# 2. Start DHU
cd ~/Android/Sdk/extras/google/auto/
./desktop-head-unit

# 3. Connect phone via USB
adb forward tcp:5277 tcp:5277

# 4. On phone: Android Auto app → Developer settings → Start head unit server
```

The DHU window shows the car screen. Voice input works via phone microphone.

### Test in a Real Car

1. Install app on phone (APK or Android Studio)
2. Connect phone to car via USB
3. Android Auto launches on car screen
4. Say "Hey Google, send a message to Hermes"
5. Speak your request → Hermes responds via audio

## Troubleshooting

### App doesn't appear in Android Auto

- Check Android Auto app → Customize launcher → Hermes Auto is checked
- In Developer settings → enable "Unknown sources"
- Reboot phone

### "Couldn't reach Hermes" error

```bash
# From phone browser, test the API URL:
# http://100.108.224.35:8642/

# From server, check API is listening:
ss -tlnp | grep 8642

# Check firewall:
sudo ufw status

# Check Tailscale status:
tailscale status
```

### TTS not working

- Ensure "Google Text-to-speech" is installed (Play Store)
- Check: Settings → Accessibility → Text-to-speech output
- Set language to English (US)

### Build fails with "SDK not found"

Create `local.properties` in project root:

```properties
sdk.dir=/home/YOUR_USER/Android/Sdk
```

Or set `ANDROID_HOME` environment variable.

## Project Structure

```
hermes-auto/
├── app/
│   ├── build.gradle                    # App dependencies
│   └── src/main/
│       ├── AndroidManifest.xml         # Permissions, services, Auto support
│       ├── java/com/hermes/auto/
│       │   ├── MainActivity.kt         # Phone UI
│       │   ├── HermesApiClient.kt      # HTTP client for Hermes API
│       │   ├── HermesMessagingService.kt # Android Auto voice integration
│       │   ├── HermesApiService.kt     # Connection keepalive
│       │   ├── TtsPlaybackService.kt   # TTS audio output
│       │   └── BootReceiver.kt         # Auto-start on boot
│       └── res/
│           ├── layout/activity_main.xml # Phone UI layout
│           ├── drawable/edit_text_bg.xml # Input field styling
│           ├── xml/automotive_app_desc.xml # Android Auto registration
│           └── values/strings.xml
├── build.gradle                        # Root Gradle config
├── settings.gradle
├── gradle.properties
├── .gitignore
└── README.md
```

## Voice Flow (Android Auto)

```
Driver: "Hey Google, send a message to Hermes: What's the weather?"
                    │
                    ▼
         Google Assistant transcribes
                    │
                    ▼
         HermesMessagingService receives text
                    │
                    ▼
         HermesApiClient.sendMessage(text)
                    │
                    ▼
         POST http://server:8642/v1/chat/completions
                    │
                    ▼
         Hermes (DeepSeek/Claude) processes
                    │
                    ▼
         Response text returned
                    │
                    ▼
         TTS speaks through car audio
         + Notification posted on Auto screen
```