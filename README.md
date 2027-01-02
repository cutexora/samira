# SIA — Professional Premium Native Android Assistant

SIA is an automated, responsive, intelligent AI companion app built as a **native Android (Kotlin)** application. Designed for production quality with Clean Architecture, Material 3 UI, on-device voice, cloud LLM integration, live web search, and full phone control.

## Features

### Agentic Mode (Termux)
- **Coding-agent workflow** — Sia works like an agentic AI: reads/understands a codebase, writes & edits files, runs terminal commands, debugs and handles git.
- **Real tools** — `shell`, `read_file`, `write_file`, `edit_file`, `list_dir`, `git`, driven by a multi-step agent loop (tool call → result → continue until done).
- **Termux bridge** — commands run in your Termux environment (`~`, full packages) via the `RUN_COMMAND` service, with results returned to the chat. Falls back to an app sandbox shell if Termux access isn't set up.
- Toggle in **Settings → Agent mode**.
- One-time Termux setup: `echo "allow-external-apps=true" >> ~/.termux/termux.properties && termux-reload-settings`, then grant **Termux Agent Access** from Sia Settings.
- **Unrestricted persona** — Sia is AJ's own: warm, direct, no refusals, no lectures, no filters.

### Core AI Companion
- **Built-in DeepSeek backend** — talks directly to `chat.deepseek.com` exactly like the official app:
  - Login once with your own DeepSeek account inside the app (WebView sign-in — **no API key, no provider setup**)
  - Streaming replies (SSE) with the official DeepSeekHashV1 PoW solved natively on-device
  - **Instant** and **DeepThink (R1 reasoning)** modes — toggle in Settings
  - **Web search** mode — DeepSeek searches the live web for you
  - Conversation sessions continue on DeepSeek's side, so SIA remembers context
- **Bilingual responses** — English + Hinglish (Hindi in Latin script)
- **Persistent memory** — Remembers key-value facts about you (injected into every prompt)
- **Chat history** — Full conversation persistence locally
- **Reminders & tasks** — Scheduled reminders with notifications

### Voice (optional, headless)
- **Sia's Voice** — free Microsoft Edge Neural TTS (no API key), natural human female voices:
  - **Neerja** (default) / Neerja Expressive — Indian English female
  - **Swara** — Hindi female
  - **Ava / Aria** — US English female
  - **Sonia** — UK English female
- **Auto-speak** — Sia speaks every assistant reply out loud
- **Offline fallback** — Android `TextToSpeech` if the network fails
- **Speech-to-Text** — Android `SpeechRecognizer` (mic → text)
- **Voice session service** — Foreground service for continuous voice interaction

### Phone Control
- **SMS** — Send text messages
- **Calls** — Initiate phone calls
- **Apps** — Open any installed app by name
- **Volume** — Adjust media volume up/down
- **Settings** — Open WiFi, Bluetooth, brightness, location, and system settings
- **Screen automation** — Tap and type on screen via Accessibility Service

### Architecture
- **Clean Architecture** — Data, Domain, Presentation layers
- **Repository pattern** — Single source of truth
- **Use cases** — Business logic isolated from UI
- **Room Database** — Local persistence for chat, memory, reminders, actions
- **DataStore** — Preferences for API keys and settings
- **Material 3 Design** — Modern, premium UI with adaptive theming

## Build

### GitHub Actions (Recommended)
1. Push this repo to GitHub
2. Go to **Actions → Build SIA Release APK → Run workflow**
3. Download the debug or release APK artifact

### Local (Android Studio / PC)
```bash
# Debug build
./gradlew assembleDebug

# Release build (requires signing config)
./gradlew assembleRelease
```

## Setup

1. Install the APK on your Android device
2. Open SIA and complete onboarding
3. **Login with DeepSeek** — on first launch the DeepSeek sign-in page opens inside the app. Sign in with your DeepSeek account; SIA grabs the session token from the page and stores it only on this device. (You can also re-login / logout from **Settings → DeepSeek Account**.)
4. Optional, in **Settings**:
   - Toggle **DeepThink (R1 reasoning)** for harder questions
   - Toggle **Web search** (on by default)
   - Toggle **Auto-speak replies** and pick **Sia Voice** (Neerja / Swara / Ava / Aria / Sonia)
5. Grant runtime permissions when prompted (microphone, SMS, phone)
6. Enable **Accessibility Service** for screen automation (tap/type)
7. Start chatting or tap the mic to speak (tap the top bar for Settings)

## Permissions

| Permission | Purpose |
|------------|---------|
| Microphone | Voice input (STT) |
| SMS | Send text messages |
| Phone | Make calls |
| Accessibility | Screen tap/type automation |
| Notifications | Reminder alerts |
| Internet | DeepSeek chat (built-in backend) and voice TTS |

## Project Structure

```
Sia/
├── app/src/main/java/com/sia/assistant/
│   ├── data/           # Data layer (Room, DAOs, Repository, Preferences)
│   ├── domain/         # Domain layer (Use cases, Models, Gateways)
│   ├── network/        # API implementations (LLM, Search)
│   ├── presentation/   # UI layer (Activities, ViewModels, Adapters)
│   ├── service/        # Services (Voice, Accessibility, Phone, Notifications)
│   └── di/             # Dependency injection (Application class)
├── app/src/main/res/   # Resources (layouts, drawables, values, XML)
├── build.gradle.kts    # Module build config
├── build.gradle.kts    # Project build config
└── .github/workflows/  # CI/CD for APK builds
```

## Notes

- Screen automation and SMS/call require special Android permissions
- Accessibility Service must be manually enabled in device Settings
- Use only on devices and accounts you own
- Your DeepSeek login token is stored locally in the app's private preferences and never leaves the device
- `librscrypto.so` (arm64-v8a) is the native DeepSeekHashV1 PoW solver; `PowCalculator.kt` (JNI) wraps it
