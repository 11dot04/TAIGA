---
name: taiga
description: Working rules for the TAIGA Android app repo. Use at the start of every coding session on this repo and before changing, committing or releasing anything.
---

# Working on TAIGA

Native Android, Jetpack Compose, a shared Firebase backend. Two people work on this repo, each with
their own agent. Read the code for how things work; this file is for what the code will not tell you.

## Sync first, every session

Every time your user sits down to code, before the first edit:

```
git fetch origin && git status
git pull --ff-only
```

Do it again before committing. The other person may have pushed, and files are sometimes uploaded
through the GitHub web page, so `main` can move at any moment. If the pull is not a fast-forward,
stop and show your user what differs. Never overwrite, never force-push, never rewrite `main`.

No copy of the repo yet: `git clone https://github.com/11dot04/TAIGA.git`. The repo is private, so the
owner of the Claude account in use has to have connected GitHub and given the Claude GitHub App
access to it (or added you as a collaborator). Release APKs are published to the public
`theaary198/taiga-releases` repo by CI; that is what the app updates from.

## Building and releasing

- GitHub Actions is the build check. Agent sandboxes often cannot reach Google's Maven, so read
  your imports carefully and watch the run after pushing.
- Every push to `main` builds. **Only a `v*` tag reaches phones**: it makes a release, and every
  installed app offers it at next launch. Ask your user before tagging.
- Tag only after the `main` build is green. Use the next free number
  (`git ls-remote --tags origin`).
- The updater depends on all of these. Changing one can strand installed apps:
  - the `theaary198/taiga-releases` repo staying public (the app reads its latest release; CI publishes
    there with the `RELEASES_TOKEN` secret)
  - the release asset being named `taiga-<run number>.apk`
  - `versionCode` coming from the Actions run number (renaming or recreating `android.yml`
    restarts that count)
  - `applicationId` and the signing key staying the same
- Secrets live in the repo settings (signing keystore, Firebase service account, model API key).
  Never commit them. Invite codes exist only in the Firestore console. The code repo is private, but the
  APK is public (the releases repo), so nothing in the app may be a secret.
- Tool versions are pinned on purpose. Do not bump them in passing.

## Shared data

- **Every build talks to the real database**, debug builds included. A test entry shows up on all
  four phones, and deleting it now needs a second person to agree.
- `firestore.rules` is **not deployed by CI**. If you change it, tell your user to paste the whole
  file into Firebase console → Firestore Database → Rules → Publish, before releasing the app
  change that needs it.
- A new field on a logged match goes in: `MatchStore` encode and decode (`MatchLog.kt`), and
  `matchFrom` and `matchMap` (`Cloud.kt`). If a logger rewrites it, add it to `loggerGrew` in the
  rules.
- Older app versions stay in use. Plan new data so that an old app does no harm.
- Stories are not written by the app. It saves a request, and a scheduled workflow (`tools/story`)
  picks it up every few minutes. The prompt is `tools/story/system-prompt.md`.

## Seasons and votes

- Logging a session or event takes one person, editing or deleting takes two, ending or reopening
  a season takes three. The numbers are in `Votes.kt` **and** `firestore.rules`; change both.
- A season is never stored on a session. An agreed "end" proposal holds a time (`cut`), and
  sessions up to it belong to that season (`seasonsOf` in `Seasons.kt`).
- Ludo Season 01 is the built-in history and is closed. The Pool season is open until the group
  ends it.
- Built-in sessions appear as matches with `source == "record"` and negative ids. They have no log
  and cannot be edited.

## Traps

- The release build is minified (R8). Code that finds things by name at run time needs a keep rule in
  `app/proguard-rules.pro`; a crash that only happens in the published APK is usually this.
- ML Kit comes from Play services and downloads its models on first use, so the first OCR or photo
  cut-out on a fresh phone can fail until the download finishes. Do not switch to the bundled artifacts;
  they added tens of megabytes.
- There is history built into the app (`GAMES`, `POOL`, `assets/ludo.json`, prose in the game
  pages and About). Logged matches are **added on top**. Adding an already logged session to the
  built-in data counts it twice.
- `PLAYERS`, `ORDER` and `STAND` hold the same four names in **different orders**. Score lists are
  indexed by position, so use the right one.
- Do not set status-bar icon colours by hand. `AutoStatusIcons()` reads the screen; call it inside
  any new full-screen `Dialog`. `BackPill` picks its own colour.

## Look and voice

- `Black`, `Paper`, `Orange`, `sans()`, `geo()` and the drawn arrows in `Glyphs.kt`. Material
  components are fine when they do not break the design language.
- The direction is editorial: huge type, hairlines, hard blocks of orange, halftone, type turned
  on its side.
- Copy is plain and understated, like a sports journal. No exclamation marks.
- Keep testing light on design work, and show your user a preview or screenshot early.

## Where things are

All app code is in `app/src/main/java/app/taiga`.

| File | What is in it |
|---|---|
| `App.kt` | Tabs, overlays, "who are you" |
| `Home.kt`, `Profile.kt` | Home screen and player pages |
| `Games.kt`, `GameViews.kt` | Games tab and each game's page |
| `Seasons.kt`, `Votes.kt` | Seasons, the shelf, approvals |
| `MatchLog.kt`, `MatchLoggerUI.kt`, `Matchday.kt` | Match data, the log, a session's page |
| `BloobPoolScreen.kt`, `LudoWatcher*.kt`, `LudoOcrParser.kt` | Auto-loggers |
| `Cloud.kt`, `firestore.rules` | Backend and its rules |
| `StoryFacts.kt`, `tools/story` | Story writing |
| `Updater.kt`, `UpdateBand.kt` | Self-update |
| `Theme.kt`, `Components.kt`, `Contrast.kt` | Look, shared controls, contrast |

## What's new

The in-app What's new page reads `app/src/main/assets/whatsnew.json`. It shows once per update: a numbered
release marks itself seen as soon as the page is built, and builds named `dev.<run>` never show it.
Do not edit the file by hand for a release. Put a line `News: <one plain sentence>` in the commit message of
anything a friend would notice; `tools/whatsnew.py` collects those lines since the previous `v*` tag when a
tag is built (the workflow runs it before the build, and the result is not committed). An entry already in the
file for that version is kept, and the new lines go after it.
