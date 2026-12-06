# Syncing profile stats between computers

StepMania can keep one profile's stats on several computers at once, with
play counts and high scores combined from all of them. You sync the
profile folder with any file sync tool (OneDrive, Dropbox, Syncthing,
Google Drive, a NAS...). StepMania itself does no networking.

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
```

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

## Setup

1. Close StepMania on every computer.
2. Put the `LocalProfiles` folder somewhere your sync tool syncs. On
   Windows, the simplest way is to move the folder and leave a directory
   junction in its place:

   ```powershell
   Move-Item "$env:APPDATA\StepMania 5.1\Save\LocalProfiles" "$env:OneDrive\StepMania\LocalProfiles"
   ```

   ```powershell
   cmd /c mklink /J "$env:APPDATA\StepMania 5.1\Save\LocalProfiles" "$env:OneDrive\StepMania\LocalProfiles"
   ```

   On the other computers, delete or rename their own `LocalProfiles` first
   (or merge any profiles you want to keep), then create the same junction.
   On Linux/macOS use a symlink (`ln -s`).
3. In `Save/Preferences.ini` on **every** computer, set:

   ```ini
   ProfileStatsPerMachine=1
   ```

4. Start StepMania and play. Each computer creates its own
   `Stats-<id>.xml` the first time it saves the profile.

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
