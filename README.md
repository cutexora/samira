# SIA — Professional Premium Native Android Assistant

SIA is an automated, responsive, intelligent AI companion app built as a **native Android (Kotlin)** application. Designed for production quality with Clean Architecture, Material 3 UI, on-device voice, cloud LLM integration, live web search, and full phone control.

## Features

### Core AI Companion
- **Multi-LLM Provider Support** — 19 providers:
  - **OpenAI** — GPT-4o, GPT-4.1, o-series...
  - **Anthropic Claude** — Claude Sonnet / Opus / Haiku (native Messages API)
  - **Google Gemini** — Gemini 2.5 Flash/Pro (native API)
  - **OpenRouter** — 100+ models via one key
  - **Groq** — ultra-fast Llama / Mixtral / Gemma
  - **DeepSeek** — DeepSeek Chat / Reasoner
  - **Grok (xAI)**
  - **Mistral AI**
  - **Cerebras**
  - **Together AI**
  - **Fireworks AI**
  - **Perplexity**
  - **SambaNova**
  - **Nebius AI**
  - **Hyperbolic**
  - **GitHub Models**
  - **Ollama (Local)** — no API key needed
  - **LM Studio (Local)** — no API key needed
  - **Custom** — Any OpenAI-compatible endpoint
- **Fetch Models** — paste your API key, tap **Fetch Models** and every model of that provider (free + paid) is fetched. Search the list and pick any model.
- **Bilingual responses** — English + Hinglish (Hindi in Latin script)
- **Live web search** — SerpAPI-compatible search for current information
- **Persistent memory** — Remembers key-value facts about you
- **Chat history** — Full conversation persistence via Room database
- **Reminders & tasks** — Scheduled reminders with notifications

### Voice (Natural Female Neural Voice)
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
3. Go to **Settings** and configure:
   - Pick an **LLM Provider** (19 providers, e.g. OpenAI, Anthropic Claude, Gemini, Groq, OpenRouter, DeepSeek...)
   - Paste your **LLM API Key** → tap **Fetch Models** → all models (free + paid) are listed → search & pick your model
   - Pick **Sia Voice** (natural female neural voice: Neerja / Swara / Ava / Aria / Sonia)
   - Optional: Web Search API Key + Base URL (default: SerpAPI)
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
- API keys are stored locally in encrypted DataStore preferences
