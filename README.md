SAMIRA
=====

An automated, responsive, intelligent assistant companion app (native Android, Kotlin).

Features
- Cloud LLM chat (OpenAI-compatible chat/completions endpoint) with your API key.
- Live web search enrichment for current info.
- On-device voice: Android SpeechRecognizer (mic -> text) + TextToSpeech (text -> audio).
- Persistent memory (SQLite/Room) and tasks/reminders (notifications + alarms).
- Phone control: SMS, calls, open apps, volume, settings, and screen automation
  (tap/type) via an Accessibility Service.
- Bilingual UI/replies: English + Hinglish.

Build (GitHub Actions)
----------------------
1. Push this repo to GitHub.
2. Add repository secrets/vars if needed, or set keys in the app Settings screen.
3. Actions -> "Build SAMIRA APK" -> Run. The debug APK is uploaded as an artifact.

The workflow installs the Android SDK and Gradle and runs `./gradlew assembleDebug`.

Local build (Android Studio / PC with Android SDK)
--------------------------------------------------
- Open the folder in Android Studio and Run, or:
  ./gradlew assembleDebug

Setup
-----
1. Install the app.
2. Open Settings and enter:
   - LLM API Key + Base URL (default https://api.openai.com/v1) + Model (default gpt-4o-mini).
   - Web Search API Key + Base URL (default SerpAPI: https://api.serpapi.com/search).
3. For screen automation (tap/type): Settings > Accessibility > SAMIRA > Enable.
4. Grant runtime permissions (SMS/calls) when prompted for phone actions.

Notes
-----
- Screen automation and some phone actions require the Accessibility Service and/or
  special permissions; the OS may show warnings. Only use on devices/accounts you own.
- The accessibility service can read/perform actions on the screen if enabled.
