# TAIGA

The record book of four friends, ARYR, ARYK, NIKK and AYUR: what they played, who won, and when
they are meeting next. A native Android app built with Jetpack Compose.

It is made for those four. You are welcome to look around, but the shared records open only to
members with an invite.

## What is in it

**Home.** Four silhouettes, a page for each player, stories and lines worth quoting.

**Games.** Eleven games on file, from Ludo and Cutthroat Pool to pen fights from school days, with
the standings for each. Ludo and Pool are played in seasons: the running one is up front and the
finished ones stand on a shelf below it.

**A page for every session.** The winner in halftone, the number of the day, the result and whatever
happened in it. Sessions can be logged by hand, picked up from a game of pool on bloob.io, or read
off the screen during a game of Ludo King. A logged session can also be written up as a short story.

**Plans.** Mark the days you are free, see who else is, and pitch the next game night.

**Museum.** The group icons over the years, the trophy shelf, head to head between any two players,
the playlist and the story of one particular hangout.

## Agreeing on the record

Logging a session takes one person. Changing or deleting one takes two, and ending a season takes
three of the four.

## Getting it

Download the APK from the [latest release](https://github.com/theaary198/taiga-releases/releases/latest) and
allow your browser or file manager to install unknown apps. Android 8 or newer. After that the app
tells you when there is an update and installs it itself.

## Building it

GitHub Actions builds every push to `main`; a `v*` tag publishes a release. To build elsewhere you
need JDK 17 and Gradle 9.6.0, and your own Firebase project for anything shared.
