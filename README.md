# SAMIRA — Professional Premium Native Android Assistant

SAMIRA is an automated, responsive, intelligent AI companion app built as a **native Android (Kotlin)** application. Designed for production quality with Clean Architecture, Material 3 UI, on-device voice, cloud LLM integration, live web search, and full phone control.

## Features

### Core AI Companion
- **Multi-LLM Provider Support** — Choose from 8 providers:
  - **OpenAI** — GPT-4o, GPT-3.5, etc.
  - **Google Gemini** — Gemini 1.5 Flash, Pro, etc.
  - **OpenRouter** — Access to 100+ models via one API
  - **Ollama** — Run local models on your device (no API key needed)
  - **DeepSeek** — DeepSeek Chat, Coder, etc.
  - **Google AI** — PaLM and Google models
  - **Grok (xAI)** — Grok-beta and xAI models
  - **Custom** — Any OpenAI-compatible endpoint
- **Bilingual responses** — English + Hinglish (Hindi in Latin script)
- **Live web search** — SerpAPI-compatible search for current information
- **Persistent memory** — Remembers key-value facts about you
- **Chat history** — Full conversation persistence via Room database
- **Reminders & tasks** — Scheduled reminders with notifications

### Voice (On-Device)
- **Speech-to-Text** — Android `SpeechRecognizer` (mic → text)
- **Text-to-Speech** — Android `TextToSpeech` (text → audio)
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
2. Go to **Actions → Build SAMIRA Release APK → Run workflow**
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
2. Open SAMIRA and complete onboarding
3. Go to **Settings** and enter:
   - LLM API Key + Base URL (default: `https://api.openai.com/v1`)
   - LLM Model (default: `gpt-4o-mini`)
   - Web Search API Key + Base URL (default: SerpAPI)
4. Grant runtime permissions when prompted (microphone, SMS, phone)
5. Enable **Accessibility Service** for screen automation (tap/type)
6. Start chatting or tap the mic to speak

## Permissions

| Permission | Purpose |
|------------|---------|
| Microphone | Voice input (STT) |
| SMS | Send text messages |
| Phone | Make calls |
| Accessibility | Screen tap/type automation |
| Notifications | Reminder alerts |
| Internet | LLM API and web search |

## Project Structure

```
Samira/
├── app/src/main/java/com/samira/assistant/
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
- API keys are stored locally in encrypted DataStore preferences
