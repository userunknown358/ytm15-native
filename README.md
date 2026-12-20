# YouTube Mobile 2015 / YTm15 — native Android edition

A fully native (Kotlin, Android Views, Media3 ExoPlayer) port of the YTm15 web client.
There is no WebView, no HTML/JS/CSS and no `index.html`. The dematerialized (2013) UI is native too:
Settings → *Dematerialized UI (2013 look)*.

## Build
- Open this folder in Android Studio (Ladybug or newer) and press Run, or
- `gradle :app:assembleDebug` (Gradle 8.10+, JDK 17, Android SDK 35). A GitHub Actions workflow is included.

## Backends
Invidious (`inv.nadeko.net` by default) and the yt-api RapidAPI service, as in the web version.
Both can be changed in Settings. The RapidAPI key is the one that shipped in the original source — replace it with your own.

## Not ported
Captions, community posts, hashtag pages, account features (likes/comments posting), the web install page and the iOS/web-only flags.
