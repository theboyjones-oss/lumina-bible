# Lumina Bible — Android app

Native Android wrapper (WebView) around the single-file Lumina Bible Study app.

## Build the APK (GitHub Actions)
1. Create a new **private** GitHub repo and upload everything in this folder (keep the folder structure, including `.github/`).
2. The **Build APK** workflow runs automatically on push to `main` (or run it manually from the Actions tab).
3. Open the finished run → **Artifacts** → download `LuminaBible-apk` → unzip → `LuminaBible.apk`.
4. On the phone: open the APK and allow "Install unknown apps" for your browser/file manager.

## What's Android-specific
- App HTML lives in `app/src/main/assets/index.html` — edit it there and push to rebuild.
- `android-bridge.js` swaps the browser speech engine (which doesn't work in Android WebView) for Android's own Text-to-Speech, routes **Export JSON** to the Android save dialog, matches the status bar to the theme, and makes Back close open panels first.
- **Read-aloud voices:** uses Android's built-in neural voices (Speech Services by Google) — free, no API key, no limits, and offline once a voice is downloaded. Voice settings → *Download Voices* → **Open Google voice downloads** opens Google's voice-pack screen (download English (United Kingdom) for offline use); **Phone speech settings** opens Android's text-to-speech settings. The voice list refreshes automatically on return.
- **AI Meanings & studies:** powered by Lumina's own AI server — a Supabase Edge Function (`lumina-ai` in the letters-and-numbers project) that holds the Gemini key as the secret `GEMINI_API_KEY`, so no key is ever in the app. Daily caps: 40 requests per device, 600 overall. Order used: the user's own Gemini key (optional, Aa → Display) → Lumina server → Pollinations (backup; its keyless service broke in Dec 2026). Discussions are cached on the phone.
- **Lumina Pro (Stage 1 — test only, no payments yet):** Free keeps reading, listening, notes, highlights, bookmarks, plans, journal, Verse of the Day, the Quick chapter guide and 3 AI Meanings a day (already-opened Meanings stay free). Pro (shown as £4.99 one-off) unlocks Full & In-depth guides, Topic/People/Word studies, Ask and unlimited Meanings. Hidden test switch: Home → tap the version line at the bottom 7 times. Real payments need Google Play Billing (Stage 2).
- **Pre-written Meanings:** the app first loads a ready-made Meaning for each verse from the `content` branch (`meanings/<Book_Name>/<chapter>.json`) via jsDelivr, with raw GitHub as backup. These are free and unlimited for everyone; verses not yet written fall back to the live AI server (Free: 3 a day). To write more: Actions → **Generate Meanings** → Run workflow, e.g. `John`, `Psalms 1-30`, `NT` or `all` (re-run to continue; finished verses are skipped). Needs a repository secret: `MISTRAL_API_KEY` (free Experiment plan, ~10 hours for the whole Bible in two runs), or `DEEPSEEK_API_KEY` or `OPENROUTER_API_KEY`.
- **Home screen** (house button, top left): Continue reading, Verse of the Day (read in context / listen / copy), quick-access tiles (Books, Search, Study, Journal, Ask AI, Plans, Saved, Notes, Voices), progress (chapters studied, reading plans with next step), recently read chapters and recent studies. Android Back returns from Home to the reader.
- **Study centre** (Study button on each chapter): AI Chapter Guide (Quick / Full / In-depth: background, outline, themes, key verses, word studies, cross-references, interpretations, discussion questions, application, prayer), My Journal (S.O.A.P. method, autosaves, included in JSON backup), Ask (questions about the chapter), Topic, People and Word studies. Every Bible reference in AI text is tappable. Studies are cached on the phone and can be read aloud. Track chapters studied (of 1,189).
- Screen stays awake while a chapter is being read aloud.
- Releases are signed with `app/lumina-release.jks`, whose password exists only in the `KEYSTORE_PASSWORD` repository secret. Keep that password safe — the same key lets new builds install over old ones.
- Latest APK: https://github.com/theboyjones-oss/lumina-bible/releases/latest/download/LuminaBible.apk Bump `versionCode` in `app/build.gradle.kts` for each update.
