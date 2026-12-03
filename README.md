# YTplayer

An ad-free, local-first Android video streaming client built with Kotlin, Jetpack Compose, Jetpack Media3, and NewPipeExtractor. No Google account or OAuth login is required—subscriptions, watch history, search history, and saved lists stay on-device.

## Tech Stack

- **Language & Async:** Kotlin, Coroutines & Flow
- **UI:** Jetpack Compose (Material 3, Dark theme by default)
- **Architecture:** Clean Architecture + MVVM (`UI -> ViewModel -> Repository -> Data Sources`)
- **Dependency Injection:** Hilt
- **Media Playback:** Jetpack Media3 (`ExoPlayer`, `MediaSessionService`, `MergingMediaSource`, `DefaultHttpDataSource`)
- **Stream Extraction:** `NewPipeExtractor` (`v0.26.5` via JitPack) + `OkHttp` (`4.12.0`)
- **Local Persistence:** Room (`subscribed_channels`, `watch_history`, `saved_videos`) & Jetpack DataStore (`search_history`)
- **Image Loading:** Coil (`coil-compose`) with app-wide memory and disk caching

## Features

- **Home & Instant Search:** Category/trending home feed with pull-to-refresh, expanding search bar with live suggestions, paginated video & channel search results, and local search history chips.
- **Smooth Adaptive Playback:** Merges adaptive video-only (`360p` / `720p` / `1080p` / `1440p` / `4K 2160p`) and highest-bitrate audio-only streams via `MergingMediaSource`, with HLS fallback for live streams and automatic recovery for expired URLs.
- **Background Audio & Lock-Screen Controls:** `PlaybackService` (`MediaSessionService`) hosts a singleton `ExoPlayer` with audio focus handling, fast-start buffering (`DefaultLoadControl`), and disables the video track while backgrounded to save data and battery.
- **YouTube-Style Gestures & Mini-Player:** Draggable `VideoPlayerSheet` docks above the bottom navigation bar; supports double-tap `-10s` / `+10s` seek with visual feedback, single-tap overlay toggle, landscape fullscreen mode, and mid-playback resolution (`360p`–`4K`) and speed (`1x`, `1.25x`, `1.5x`, `2x`) switching while preserving playback position.
- **Local-Only Personalization:**
  - Local subscriptions feed with channel filter chips
  - Offline subscription import from Google Takeout (`subscriptions.csv` / `subscriptions.json`) or NewPipe export JSON
  - Automatic watch progress tracking & resume
  - Watch Later and Favorites lists

## Project Structure

- `app/src/main/java/com/privatestream/app/`
  - `PrivateStreamApp.kt` — Initializes `NewPipe` (`OkHttpDownloader`) and Coil `ImageLoader` (memory + disk cache)
  - `MainActivity.kt` — Connects to `PlaybackService`, requests `POST_NOTIFICATIONS` on Android 13+, manages foreground video state
  - `core/` — `Result` and `StreamError` types
  - `di/` — Hilt modules (`DatabaseModule`, `NetworkModule`, `RepositoryModule`)
  - `domain/` — Domain models and `StreamRepository` interface
  - `data/remote/` — `NewPipeStreamRepository`, `OkHttpDownloader`, `ExtractorMappers`, `ErrorMapping`
  - `data/local/` — Room `AppDatabase`, entities, DAOs, and `SearchHistoryStore`
  - `data/importer/` — `SubscriptionImporter` (Takeout CSV/JSON & NewPipe JSON)
  - `data/repository/` — `LibraryRepository`
  - `playback/` — `PlaybackService`, `PlaybackConnection`, `PlaybackRequest`, `PlaybackCommands`, `StreamDataSource`
  - `ui/` — `AppRoot`, `home/`, `search/`, `subscriptions/`, `library/`, `player/`, `components/`, `theme/`, `util/`

## Build & Run

- **Requirements:** JDK 17+, Android SDK (`compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`)
- **Build Debug APK:**
  ```bash
  # Windows
  .\gradlew.bat assembleDebug

  # macOS / Linux
  ./gradlew assembleDebug
  ```
- Output APK: `app/build/outputs/apk/debug/YTplayer.apk`
