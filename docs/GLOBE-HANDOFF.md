# Globe: handoff for Codex / ChatGPT

Goal: a Google-Earth-like spinning globe in TAIGA. Day/night is live, the Sun and Moon sit overhead, you can fly between places. Built on a pure, tested core that already exists. What is left is the screen.

## Already done (this branch, `feature/globe-core`, tested)
- `Globe.kt` pure maths, radius-1 sphere, degrees. `GlobeView(lat, lon, heading)` is the camera.
  - `project(lat, lon, view)` -> `Disc(x, y, near)`, x right, y up, -1..1, `near=false` on the far side.
  - `unproject(x, y, view)` -> lat/lon or null outside the disc. Use it for taps and to build the texture.
  - `drag(view, dx, dy)` with disc units, `distanceKm`, `bearing`, `between(a, b, f)` (great circle, for fly-to),
    `sunAltitude(lat, lon, subLat, subLon)` (degrees, negative is night), `terminator(subLat, subLon)`.
- `Heavens.subpoint(Body.SUN | Body.MOON, utcMillis)` -> (lat, lon) where that body is overhead.
- `GlobeTest.kt` 13 tests. Do not change semantics without updating them.

## To build: `GlobeScreen.kt` (Compose, no new dependencies)
1. `@Composable fun GlobeScreen(onDismiss: () -> Unit)` as a full-screen `Dialog`, copied from `OrreryScreen.kt`
   (same `DialogProperties`, `AutoStatusIcons()`, black ground, `sans()`, `Paper`, `Orange`).
2. Render the Earth with no GL: draw into an `ImageBitmap` of about 320x320 (480 at rest). For each pixel, `unproject` to lat/lon, sample the
   equirectangular texture, multiply by day/night from `sunAltitude` (smooth twilight from -6 to +6 degrees; night side shows
   `earth_night.jpg` city lights if present, else dark blue), then draw the bitmap scaled up with the atmosphere rim on top.
   Do the per-pixel work on `Dispatchers.Default`, and render at low resolution while a finger is down. Keep one reused `IntArray`.
3. Textures in `app/src/main/assets/`: `earth_day.jpg` 2048x1024 (NASA Blue Marble, public domain), optional `earth_night.jpg` (NASA Black Marble).
   Bundled so it works offline. Decode once with `BitmapFactory` into an `IntArray`.
4. Gestures: drag turns the globe (`Globe.drag`), pinch zooms (scale the disc 1x..4x, re-`unproject` with the scaled coordinates), a
   two-finger twist changes `heading`, a fling decays. Double tap flies to that spot.
5. Time: reuse the Run/drag pattern from `OrreryScreen.kt` so the terminator sweeps. Subsolar point from `Heavens.subpoint(Body.SUN, t)`.
   Mark the Sun and Moon subpoints (small orange circle, small paper circle). A line of caption: place, local sun altitude, distance.
6. Fly-to: animate `GlobeView` along `Globe.between` over 900 ms with an ease-in-out.
7. Measure: tap two places, draw the great circle (sample `between` at 64 points, drop segments where `near=false`), show km and bearing.
8. Pins: the "Our Ground" spot (see `StreetMap.kt` for how its coordinates are stored). Tapping it when zoomed at 4x offers "Survey this ground", opening the existing street map.
9. Entry point: one plain text link, not a new tab. Put "The Earth, turning" under the Orrery link in `Extras.kt` (`SkyThatNight`).
10. Tests: put new maths in `Globe.kt` with a test in `GlobeTest.kt`. Do not put maths inside the composable.

## Rules (from `.claude/skills/taiga/SKILL.md`, the short version)
- `git pull --ff-only` first. Branch off `main`. Never force-push, never tag, never edit `main` directly. Only a `v*` tag reaches phones.
- Do not edit `whatsnew.json`; put `News: <one plain sentence>` in the commit message.
- Do not touch `firestore.rules`, `android.yml`, the updater, `applicationId`, or pinned tool versions. No secrets.
- Copy is plain and understated, no exclamation marks. Look is editorial: huge type, hairlines, hard orange, black.
- No new libraries (no Google Maps, no Mapbox, no osmdroid): the APK is public and small.
- Build check is GitHub Actions only: it runs on pushes to `main`, tags, and `workflow_dispatch`. It does not run on PRs.
- minSdk 26. Anything that needs Android 13 (AGSL) must fall back cleanly.

## Do not
Do not reimplement the maths in the UI. Do not add network calls for imagery. Do not touch other screens beyond the one entry link.

## Prompt to paste into Codex
> Read `docs/GLOBE-HANDOFF.md` and `app/src/main/java/app/taiga/{Globe,OrreryScreen}.kt` only. Implement `GlobeScreen.kt` exactly as step 2 to 9 describe, using the existing `Globe` and `Heavens` APIs. Make the smallest change that works, in one commit on a new branch off `feature/globe-core`. Run `./gradlew :app:testDebugUnitTest` if the sandbox can; otherwise say it could not run. Do not claim a test passed unless you ran it. List anything you could not verify.
