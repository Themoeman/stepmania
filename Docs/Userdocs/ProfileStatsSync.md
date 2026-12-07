# Syncing profile stats between computers

StepMania can keep one profile's stats on several computers at once, with
play counts and high scores combined from all of them. You keep the
profile folder in a synced folder; this guide uses **Google Drive for
desktop**, but any tool that syncs a folder between computers works.
StepMania itself does no networking.

## How it works

Normally a profile has one `Stats.xml`, and every save rewrites the whole
file. If two computers sync that file, the last one to save overwrites the
other's plays.

With `ProfileStatsPerMachine=1`, each computer writes only its own file:

```
LocalProfiles/00000000/
    Editable.ini
    Stats.xml                  <- old shared file, now only read
    Stats-3f9a1c2b7d0e4a11.xml <- written only by computer A
    Stats-a07be55c19f2d834.xml <- written only by computer B
    Workouts-3f9a1c2b7d0e4a11.jsonl <- workout log, also one per computer
```

(The `Workouts-*.jsonl` files are for syncing to Health Connect on your
phone; see `Utils/HealthConnectSync/README.md`.)

When the profile loads, all of these files are combined:

| Data | How it's combined |
| --- | --- |
| Play counts, total songs, taps/jumps/holds, sessions, time played, calories, dance points, per-difficulty/meter/grade/style counts | Added together |
| High scores (songs, courses, ranking categories) | Merged, duplicates removed, best grade kept |
| Unlocks, screenshots list | Union |
| Last song/course/difficulty, sort order, default modifiers, goals, current combo, theme user table | Taken from the most recently saved file |
| Name, weight, character (`Editable.ini`) | Shared file, so the last save wins, as before |

Because each computer writes only its own file, sync tools never see
conflicting edits, and syncing the same files over and over never double
counts plays.

An existing `Stats.xml` is kept and read as one more contributor, so no
history is lost when you turn this on. It is never written again by
computers that have the option on.

## Setup (Windows, Google Drive)

StepMania keeps its save data in `%APPDATA%\StepMania\Save`. The idea is
to put `LocalProfiles` inside Google Drive and leave a directory junction
in its old place, so StepMania keeps using the usual path.

Before you start:

- Install **Google Drive for desktop** on every computer and sign in with
  the same Google account. By default it shows up as drive **G:** with a
  `My Drive` folder; if yours has another letter, use that below.
- Close StepMania on every computer.

### First computer (the one whose profiles you want to keep)

1. Move the profiles into Google Drive:

   ```powershell
   New-Item -ItemType Directory -Force "G:\My Drive\StepMania" | Out-Null
   ```

   ```powershell
   Move-Item "$env:APPDATA\StepMania\Save\LocalProfiles" "G:\My Drive\StepMania\LocalProfiles"
   ```

   If you have no profiles yet, create an empty
   `G:\My Drive\StepMania\LocalProfiles` folder instead.
2. Leave a junction where the folder used to be:

   ```powershell
   cmd /c mklink /J "$env:APPDATA\StepMania\Save\LocalProfiles" "G:\My Drive\StepMania\LocalProfiles"
   ```

   A junction works on Google Drive's `G:` drive and doesn't need admin
   rights (a symbolic link would).
3. In File Explorer, right-click `My Drive\StepMania` and choose
   **Offline access → Available offline**. Google Drive streams files on
   demand by default; this keeps the profiles on the PC so StepMania can
   always read them at startup, even without internet.

### Every other computer

1. Wait until Google Drive has finished syncing `My Drive\StepMania` from
   the first computer.
2. If this computer has its own `LocalProfiles` with profiles you want to
   keep, copy those profile folders into `G:\My Drive\StepMania\LocalProfiles`
   first. Then rename the old folder out of the way:

   ```powershell
   Rename-Item "$env:APPDATA\StepMania\Save\LocalProfiles" "LocalProfiles.old"
   ```

3. Create the junction and make the folder available offline, as in steps
   2 and 3 above.

### Every computer

In `%APPDATA%\StepMania\Save\Preferences.ini`, under `[Options]`, set:

```ini
ProfileStatsPerMachine=1
```

(If the file doesn't exist yet, start StepMania once and quit, or create
it with just those two lines.) Then start StepMania and play. Each
computer creates its own `Stats-<id>.xml` the first time it saves the
profile.

### Don't use "Back up folders from your computer"

Google Drive for desktop can also back up folders from your PC. Those
appear under **Other computers**, separately for each PC, and are never
merged, so the computers wouldn't see each other's stats. The profiles
must live inside **My Drive**.

On Linux/macOS, use any sync tool and a symlink (`ln -s`) instead of a
junction.

### Important: sync only `LocalProfiles`

The machine id defaults to the machine profile's GUID, which is stored in
`Save/MachineProfile`. If you sync the whole `Save` folder, or copy it to a
new computer, both computers will have the same id and overwrite each
other's file. Either sync only `LocalProfiles`, or give each computer its
own name in `Preferences.ini`:

```ini
ProfileStatsMachineId=LivingRoomPC
```

Use letters, digits, `-` and `_` only.

## Limits and caveats

- **Changes appear when profiles are loaded.** Plays from another computer
  show up after StepMania restarts. Local profiles are read once at
  startup.
- **All computers should have the option on.** A computer with it off
  keeps using the shared `Stats.xml`. Its plays still count everywhere
  else, because `Stats.xml` is read as a contributor, but it won't see
  the other computers' plays.
- **Signing is skipped.** `SignProfileData` signatures (`DontShare.sig`)
  can't cover files written by different computers, so per-machine files
  aren't signed or checked.
- **If this computer's own file can't be read** (corrupt, or locked by the
  sync tool at startup), the profile's stats aren't saved for that session.
  That way they can't overwrite your history. An error is shown. Restart
  once the file is readable.
- **Another computer's file that can't be read is skipped.** Its plays are
  left out until it can be read again. This computer's file is unaffected.
- **Clearing stats** resets the combined counters to zero. This computer's
  file stores negative counts to cancel out the others. Other computers'
  files still hold their high scores, though, so those come back on the
  next load.
- **Memory cards** work the same way: a card carried between computers
  ends up with one file per computer.
