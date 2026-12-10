# Parc Stream TV

A native Fire TV app for Stremio-style streaming: Kotlin, Jetpack Compose for TV and Media3 ExoPlayer. No WebView.

- **Sign in with your Stremio account** (or add add-on links as a guest). Your Comet and Torrentio debrid add-ons, library and watch progress come along.
- **Smart stream picker:** ranks cached, fast-enough, HDR-showable streams first and starts the best one after a short countdown. 1080p by default, 4K optional. Backup stream switching on errors and stalls.
- **Player:** hardware decoding on a SurfaceView, audio/subtitle menus (embedded and add-on subtitles), speed, sleep timer, "Are you still watching?", next-episode countdown, frame-rate matching, HDR/surround checks and per-show audio/subtitle memory.
- **Skip intro and next episode:** Netflix-style prompts from SkipDB and what you skip yourself; optional automatic intro skipping. The start of the next episode is downloaded ahead so it begins instantly.
- **Home:** Continue Watching, Up next (new episodes, with a badge), Because you watched, My List, Movies, Series and search, with a silent trailer behind the hero.
- **Add-on manager:** reorder, add by link and remove add-ons, saved to your Stremio account.
- **Speed-aware picking:** the app measures your real connection while playing (and can test it) so files too big for it move down the list.
- **Profiles:** "Who's watching?" with separate settings and remembered tracks, and an optional separate Stremio account (own list and Continue watching) per profile.
- **Watched marks:** long-press any poster or episode to mark it watched/unwatched, remove it from Continue watching, resume or start over. Watched films get an eye badge and move to a "Watched" row in My List.
- **Cast and collections:** cast and crew on every title, a page per person, and "More in the ... collection" found from sequel names.
- **New tab:** episodes of shows you follow that came out this week or are coming next week.
- **Search:** recent searches, trending when empty, and voice search where the TV supports it.
- **Sync:** audio delay and subtitle delay in the player menu, saved per show.
- **In-app updates** from GitHub Releases.

## Build

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

The APK lands in `app/build/outputs/apk/release/`. CI builds it on every push; pushing a tag such as `v0.2.0` publishes it at
`https://github.com/samparchao/Parc-Stream-TV/releases/latest/download/parc-stream.apk` (a handy Downloader link).

Optional secrets `PARC_KEYSTORE_BASE64`, `PARC_KEYSTORE_PASSWORD`, `PARC_KEY_ALIAS`, `PARC_KEY_PASSWORD` give a stable signing key so updates install over the previous version.

## Updating the app

Every push to `main` builds a signed APK and publishes it as a release. Other branches only upload the APK as a build artifact.
On the TV open **Settings → Check for updates** and install; the first time, Fire OS asks to allow the app to install apps.
All builds use the same signing key, so updates install over the old version and keep you signed in.
