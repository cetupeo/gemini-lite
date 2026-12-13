# Gemini Lite — Ultra-Lightweight AI Chat & Vision Client for Android 7.0+

Zero-dependency native Android client for the official **Google Gemini API** (APK < 80 KB, RAM ~12–18 MB).

## Features
- AI Chat with conversation memory (`gemini-2.5-flash`, `gemini-2.5-pro`, `gemini-2.0-flash`).
- Photo attachment with automatic low-RAM downsampling (`RGB_565` JPEG ≤ 1024px) for multimodal vision questions.
- Hardened security: `usesCleartextTraffic="false"`, `allowBackup="false"`, API key sent exclusively via `x-goog-api-key` header and stored locally in `MODE_PRIVATE` preferences.
- Get your free or billed Gemini API key at https://aistudio.google.com/apikey.
