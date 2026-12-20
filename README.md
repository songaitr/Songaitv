# SongAI Arena — Android project

A portrait-first quiz-show app starter project.

## Included in this source package
- Separate home, administration, question bank, AI center, settings, and live stage screens.
- A custom 9:16 cinematic arena background (`app/src/main/res/drawable-nodpi/arena_stage.webp`) used behind the live stage UI. Question text, countdown, and announcement remain dynamic overlays.
- SQLite-backed local question bank, manual question entry/deletion, and CSV import.
- Configurable timer and announcement text.
- Original synthesized audio assets: looping atmospheric bed, start sting, and answer-reveal cue (`app/src/main/res/raw/`). Countdown beeps remain generated on-device.
- GitHub Actions workflow for building a debug APK.

## Build
Open the repository's Actions tab and run the `SongAI Arena APK` workflow, or build with Gradle 8.9 and Java 17:

```bash
gradle assembleDebug --no-daemon
```

## Important limitations
- The AI Question Center is currently a UI placeholder. Real generation requires a separately deployed secure backend; never put an OpenAI API key in the APK. API usage is billed separately from a ChatGPT subscription.
- This source package has not been compiled in this environment because Gradle is not installed here. The GitHub Actions workflow should be used to perform the first actual build and reveal any build errors.
- Audio included here is original synthesized placeholder audio, not a professionally recorded orchestra or licensed commercial soundtrack. It can be replaced with commissioned or properly licensed tracks.
- TikTok live-comment ingestion, user identification/profile images, scoring automation, and server-side AI question generation are not implemented yet.
