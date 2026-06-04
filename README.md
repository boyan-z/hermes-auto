# Hermes Auto — Android Auto Voice Assistant for Hermes Agent

Voice-first Android Auto app that connects to your Hermes Agent API server. Speak tasks while driving, get spoken responses — all hands-free.

## How It Works

```
┌──────────────┐     Voice      ┌──────────────────┐     HTTP      ┌──────────────────┐
│ Android Auto │ ──────────────→ │  Hermes Auto App  │ ────────────→ │  Hermes API       │
│  (car screen)│ ←────────────── │  (phone)          │ ←──────────── │  (your server)    │
└──────────────┘   TTS audio    └──────────────────┘   JSON       └──────────────────┘
```

1. **Driver speaks**: "Hey Google, send a message to Hermes: What's the weather in Sofia?"
2. **Google Assistant** transcribes speech → text
3. **Hermes Auto** receives the text via Android Auto messaging intent
4. **Hermes API** processes the request (your DeepSeek/Claude/etc.)
5. **Response** is spoken through car speakers via TTS + posted as Android Auto notification

## Features

- 🎤 **Voice input** via Google Assistant on Android Auto
- 🔊 **TTS output** — Hermes speaks back through car audio
- 📱 **Phone UI** — Text fallback when not connected to Auto
- 🔒 **Tailscale-ready** — Connects to your Hermes server over Tailscale VPN
- 🚗 **Auto-start** — Service restarts on boot

## Requirements

| Component | Requirement |
|-----------|-------------|
| Android | 8.0+ (API 26) |
| Android Auto | installed on phone |
| Hermes Agent | running with API server enabled |
| Network | Phone must reach Hermes server (Tailscale recommended) |

## Setup

### 1. Hermes Server Side

Ensure the API server is running:

```bash
# Enable API server (if not already)
hermes config set api_server.enabled true
hermes config set api_server.host 0.0.0.0
hermes config set api_server.port 8642

# Restart gateway
hermes gateway restart
```

### 2. Android App

```bash
# Clone
git clone https://github.com/boyan-z/hermes-auto.git
cd hermes-auto

# Open in Android Studio, build, install on phone
# OR build APK:
./gradlew assembleRelease
```

### 3. Configure Connection

On first launch, set your Hermes API URL:

- **Tailscale** (recommended): `http://100.108.224.35:8642/v1/chat/completions`
- **Local network**: `http://192.168.x.x:8642/v1/chat/completions`
- **API Key**: Set `b406007b07b1e9ce27c54a0ad07435b6dea9717c52875181d0f9291cb065ad60` (from Hermes config)

### 4. Android Auto

The app auto-registers as an Android Auto communication app. In the car:
1. Say "Hey Google, send a message to Hermes"
2. Speak your request
3. Hermes responds via audio

## Architecture

```
app/src/main/java/com/hermes/auto/
├── MainActivity.kt              ← Phone UI (text + voice input)
├── HermesApiClient.kt           ← HTTP client for Hermes API
├── HermesMessagingService.kt    ← Android Auto voice integration
├── HermesApiService.kt          ← Connection keepalive
├── TtsPlaybackService.kt        ← TTS audio output
└── BootReceiver.kt              ← Auto-start on boot
```

## API Compatibility

Uses Hermes Agent's OpenAI-compatible endpoint:
- `POST /v1/chat/completions`
- Model: `hermes-agent` (routes to your configured default)
- Handles streaming and non-streaming responses

## Voice Commands

| Command | Example |
|---------|---------|
| General query | "What's the weather today?" |
| Code help | "How do I fix a merge conflict?" |
| System info | "What's the server CPU usage?" |
| Reminders | "Remind me to check email when I park" |
| Navigation | "Find the nearest gas station" |

## Known Limitations

- **Google Play review required** — Android Auto communication apps need approval
- **Response latency** — 3-8 seconds depending on model
- **No persistent context** — Each message is a fresh session (can be extended with session IDs)
- **Single message** — No multi-turn conversation in Auto mode (phone UI supports it)

## Roadmap

- [ ] Persistent session IDs for multi-turn
- [ ] Streaming TTS (speak as response arrives)
- [ ] Wake word detection ("Hey Hermes")
- [ ] Bluetooth button integration
- [ ] Home screen widget for quick access
- [ ] Wear OS companion app

## License

MIT
