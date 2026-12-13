# Gemini Lite — Ultra-Lightweight AI Chat & Vision Client for Android 7.0+

Zero-dependency native Android client for the official **Google Gemini API** (**19.2 KB APK**, **~7 MB RAM**).

## Features
- **Models**: `gemini-4-hydrogen`, `gemini-4-neon`, `gemini-4-carbon`, `gemini-4-argon`, `gemini-3.8-flash`, `gemini-3.1-pro-preview`, `gemini-flash-latest`, `gemini-pro-latest`, plus custom model name input.
- **Persistent Chat History**: switch between conversations and manage history stored locally in app-private storage.
- **Readable Math & Markdown**: built-in Unicode & Span formatter converts LaTeX fractions (`\frac`), exponents (`^`), roots (`\sqrt`), and `**bold**` into clean readable text without WebView overhead.
- **Photo Upload**: attaches gallery photos with automatic low-RAM downsampling (`RGB_565` JPEG ≤ 1024px).
- **Hardened Security**: `usesCleartextTraffic="false"`, `allowBackup="false"`, API key sent exclusively via `x-goog-api-key` header and stored locally in `MODE_PRIVATE` preferences.

Get your Gemini API key at https://aistudio.google.com/apikey.
