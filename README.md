# Taiga (Android, Jetpack Compose)

Native port of the Taiga Home prototype. This first cut is **Home only**: the leading screen with the
docking wordmark, four silhouettes, name labels, segmented story rings, stories, and pull quotes.
Games, Plans and Archive are placeholders.

## Build it with GitHub Actions
1. Create a new empty GitHub repo.
2. On the repo page choose **Add file → Upload files** and drop in the *contents* of this folder
   (including the hidden `.github` folder; if the web uploader skips it, create the file
   `.github/workflows/android.yml` by hand and paste it in).
3. Open the **Actions** tab, pick **Build APK**, press **Run workflow** (it also runs on every push).
4. When it finishes, open the run and download the **taiga-apk** artifact. Unzip it and install
   `app-release.apk` on your phone (allow "install unknown apps" for your browser/files app).
5. If the build fails, open the failed step, copy the red lines and send them back.

Tag a commit `v0.1.0` and the release APK is attached to a GitHub Release, which is easier to
download on a phone.

## Updates
The app updates itself from the latest GitHub Release. To ship one, push a new tag (say `v0.4.0`):
CI builds it, attaches `taiga-<build>.apk`, and installed apps offer it at next launch (or from
About). This needs the signing secrets set, so every build carries the same key.

## Layout
- `app/src/main/assets/sil.json` – wordmark and silhouette paths (SVG path data, composite space).
- `Home.kt` – leading screen; the scroll value drives wordmark travel, shrink and fades.
- `Stories.kt` – story viewer (segments, tap zones, hold to pause).
- `Quote.kt` – pull-quote component.
- `Data.kt` – stories, quotes, achievements. Everything here moves to a database later.
- `res/font` – Inter Tight and Fraunces (variable), Mr Dafoe.

Versions are pinned on purpose: AGP 9.5.3, Kotlin 2.4.10 (via the Compose compiler plugin; AGP 9 has built-in Kotlin), Compose BOM 2026.11.01, Gradle 9.6.0, JDK 17.
