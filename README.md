# LANV AI — media downloader for Android + web

Paste a link (or tap **Share → LANV AI** in any app) and save videos, photos and MP3s from YouTube, Instagram, TikTok, X, Facebook, Reddit, Pinterest, Threads, LinkedIn and more.

Built by **Faizan Hashmi** ([@FaizanHashmi3](https://github.com/FaizanHashmi3) · [LinkedIn](https://www.linkedin.com/in/faizan-hashmi03)).

## What's in this repo

| Path | What it is |
| --- | --- |
| `app/` | Android app (Kotlin, Jetpack Compose, on-device yt-dlp + FFmpeg) |
| `docs/` | The website — **edit only this copy** |
| `website/`, `website/docs/` | Auto-synced copies of `docs/` (for older Netlify settings). Never edit by hand |
| `scripts/` | Helper scripts (sync website, set domain, create signing key) |
| `tests/web/` | End-to-end browser tests for the website |

## How downloading works

**Android app** — everything runs on the phone, no server:

- The chat checks the link, shows a preview and quality options (1080p / 720p / 480p / MP3 / photo).
- `DownloadService` downloads one job at a time in the background with a notification (Cancel button), shows live progress in the chat, and saves to **Downloads/LANV AI** (visible in the gallery).
- If a site changes, the app updates its yt-dlp engine automatically (daily, and after a failed download).

**Website** — static, free to host, no backend:

- On **Android**, *Download* opens the LANV AI app with the link and quality filled in (`lanvai://download?url=…&quality=…`). If the app isn't installed, the APK downloads instead.
- On **desktop / iPhone**, *Download* opens [cobalt.tools](https://cobalt.tools) (free, open-source) with the link prefilled, and the download starts there. Threads/LinkedIn need the app.
- Direct image links download right in the browser.

## Website hosting (GitHub Pages)

Live at **https://faizanhashmi3.github.io/BlinkCatch/**, served from the `docs/` folder of `main`.
Every push to `main` redeploys it automatically. The old Netlify address forwards here.

To use your own domain:
1. Repo → Settings → Pages → *Custom domain* → enter it, then add the DNS records GitHub shows you at your domain provider.
2. Run once, then commit and push:
   ```bash
   node scripts/set-domain.js https://your-domain.com
   ```
   This fills in the canonical URL, social-share image, sitemap, robots.txt and 404 links.

After editing anything in `docs/`, run `node scripts/sync-website.js` (CI fails if you forget).

Handy short links (in `docs/_redirects`): `your-domain.com/download` and `/LANVAI.apk` always serve the newest APK.

## Building the app

Every push to `main` runs the tests, builds the APK and publishes it as a GitHub Release tagged `v<versionName>`.
The website always links to `releases/latest/download/LANVAI.apk`, so new builds go live automatically.

**Before each new release**, bump `versionCode` (+1) and `versionName` in `app/build.gradle.kts`.

### Release signing (do this once — important)

Android only installs an update if it's signed with the same key as the installed app. Without a fixed key,
every CI build gets a random debug key and users have to uninstall to update.

1. Create the key (needs a JDK):
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\create-signing-key.ps1
   ```
2. Open `%USERPROFILE%\LanvAI-signing\SECRETS.txt` and add the 4 secrets to GitHub (repo → Settings → Secrets and variables → Actions).
3. **Back up that folder.** Lose it and you can never update the app for existing users.

Note: people who installed an older debug build (v1.0.0) must uninstall it once before installing the first signed release.

### Local build

```bash
gradle testDebugUnitTest assembleDebug     # Gradle 8.5, JDK 17, Android SDK 34
cd tests/web && npm install && node e2e.js  # website tests (needs Google Chrome)
```

## Legal

Only download content you own or have permission to save. DRM/paid platforms (Netflix, Prime Video, Disney+, Hotstar, Spotify, …) are blocked on purpose.
