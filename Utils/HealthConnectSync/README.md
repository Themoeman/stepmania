# StepMania Health Sync (Android)

A small Android app that adds the songs you play in StepMania to
**Health Connect** as dancing workouts, with the calories StepMania
calculated. Any fitness app that reads Health Connect (Google Fit, Fitbit,
Samsung Health, …) can then show them.

Health Connect only exists on Android phones and has no PC or web API, so
the game can't write to it directly. Instead:

1. **StepMania** (this fork) adds a line to a workout log after each song,
   for players on a saved profile: start and end time, calories, arrows
   stepped on, title, difficulty and grade. The log is written when the
   profile is saved, to `Workouts-<machine id>.jsonl` in the profile
   folder. Each computer writes its own file, like the per-machine stats
   files.
2. **Google Drive** (or whichever tool syncs your profile folder; see
   `Docs/Userdocs/ProfileStatsSync.md`) makes those files reachable from
   your phone.
3. **This app** reads those logs through Android's file picker and writes
   each song to Health Connect as:
   - an **exercise session** of type *Dancing*, titled "StepMania: <song>"
   - **active calories burned** for that session
   - optionally **steps** (off by default: these are arrow presses, not
     walking steps, and would inflate your daily step count)

Each record has a fixed ID based on the song's log entry, so syncing the
same songs again never creates duplicates.

## Log format

One JSON object per line:

```json
{"id":"1a2b3c4d5e6f7081-1796603460-P1","machine":"1a2b3c4d5e6f7081","start":1796603340,"end":1796603460,"zoneOffset":-28800,"calories":5.264,"steps":96,"title":"Orenai Heart","difficulty":"Easy","meter":3,"grade":"Failed"}
```

`start` and `end` are Unix times in seconds; `zoneOffset` is the local
UTC offset in seconds when the song ended. Songs played with autoplay, or
with no arrows stepped on, aren't logged.

## Install

1. **Health Connect:** built into Android 14 and newer. On Android 8–13,
   install "Health Connect" from the Play Store (the app offers a button).
2. **The app:** download `StepMania-HealthSync-apk-<commit>` from a CI run on
   the repo's **Actions** tab, unzip it, and open the `.apk` on your phone.
   Android will ask you to allow installing apps from that source once.

   CI builds are signed with a temporary debug key, so installing a newer
   build over an older one can fail with "App not installed". If so,
   uninstall the old one first. What's already in Health Connect stays.
3. **The Google Drive app** must be installed on the phone and signed in
   with the same account as your PCs, so its folders show up in the file
   picker.

## Use

1. **Choose StepMania folder:** in the picker, open **Google Drive** and
   pick `My Drive/StepMania/LocalProfiles`, or a single profile folder
   inside it, then tap **Use this folder**. (Not yet confirmed: if Google
   Drive can't be chosen as a folder here, the app needs a "choose files"
   option instead; please report it.)
2. **Allow Health Connect access:** approve sessions and active calories
   (and steps, if you ticked that box).
3. **Sync now.** The screen shows how many songs, calories and minutes were
   added.
4. Optionally turn on **Sync automatically every 6 hours**.

The log is written when your profile is saved, so press Start past the
results screen before quitting StepMania.

## Build locally

Needs JDK 17 and the Android SDK (API 36):

```sh
cd Utils/HealthConnectSync
gradle assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`.
