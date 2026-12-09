# Parc Stream TV

A native Fire TV app for Stremio-style streaming: Kotlin, Jetpack Compose for TV and Media3 ExoPlayer. No WebView.

- **Sign in with your Stremio account** (or add add-on links as a guest). Your Comet and Torrentio debrid add-ons, library and watch progress come along.
- **Smart stream picker:** ranks cached, fast-enough, HDR-showable streams first and starts the best one after a short countdown. 1080p by default, 4K optional. Backup stream switching on errors and stalls.
- **Player:** hardware decoding on a SurfaceView, audio/subtitle menus (embedded and add-on subtitles), speed, sleep timer, "Are you still watching?", next-episode countdown, frame-rate matching, HDR/surround checks and per-show audio/subtitle memory.
- **Home:** Continue Watching, Up next, Because you watched, My List, Movies, Series and search.
- **In-app updates** from GitHub Releases.

## Build

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

The APK lands in `app/build/outputs/apk/release/`. CI builds it on every push; pushing a tag such as `v0.2.0` publishes it at
`https://github.com/samparchao/Parc-Stream-TV/releases/latest/download/parc-stream.apk` (a handy Downloader link).

Optional secrets `PARC_KEYSTORE_BASE64`, `PARC_KEYSTORE_PASSWORD`, `PARC_KEY_ALIAS`, `PARC_KEY_PASSWORD` give a stable signing key so updates install over the previous version.
