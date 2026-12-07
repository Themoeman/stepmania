# Backing up StepMania (Windows)

`Backup-StepMania.ps1` keeps dated copies of everything you'd lose if a
profile got corrupted, a bad build was installed, or a disk failed.

Syncing profiles through Google Drive isn't a backup on its own: a
corrupted or deleted file syncs to every computer. These are separate,
dated snapshots.

## What it backs up

| What | How |
| --- | --- |
| **Profiles and settings**: `%APPDATA%\StepMania\Save` (profiles, including a `LocalProfiles` junction into Google Drive, `Preferences.ini`, key mappings, machine profile) and `Screenshots` | A dated zip every run, e.g. `StepMania-profiles-2026-12-07_031500.zip`. The newest 30 are kept. |
| **The game build**: `Program` and `Themes` in the install folder | A zip named after a fingerprint of those files, made only when they've changed. The newest 5 are kept. CI downloads expire after 30 days, so this keeps the exact build you were running. |
| **Songs** (optional, `-MirrorSongs`) | A mirror of the install's `Songs` folder that copies only new or changed files. It isn't versioned, and files deleted from `Songs` are deleted from the mirror. |

Each destination gets its own copy, plus a running `backup-log.txt`. By
default:

- `E:\StepMania Backups`, a separate USB drive
- `G:\My Drive\StepMania Backups`, Google Drive (off-site)

A destination whose drive isn't connected is skipped with a note, not an
error. The script exits with code 1 only if no destination could be
backed up.

## Running it

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\Backup-StepMania.ps1
```

Options:

| Option | Default |
| --- | --- |
| `-Destinations` | `'E:\StepMania Backups', 'G:\My Drive\StepMania Backups'` |
| `-GamePath` | `C:\Games\StepMania` |
| `-DataPath` | `%APPDATA%\StepMania` |
| `-Keep` | `30` profile zips |
| `-KeepBuilds` | `5` build zips |
| `-MirrorSongs` | off |

It works in Windows PowerShell 5.1 (what Task Scheduler uses) and
PowerShell 7. Every zip is checked after writing: it must open and hold
the same number of files as the folder it came from. Paths inside use `/`,
so any unzip tool reads them.

It's safe to run while StepMania is open; the log notes it, since a
profile being saved at that exact moment could be caught half-written.

## Restoring

Close StepMania first.

- **Profiles:** open the profile zip you want and copy
  `Save\LocalProfiles\<profile id>\` over the same folder in
  `G:\My Drive\StepMania\LocalProfiles\`. With per-machine stats, restore
  only the `Stats-<this machine's id>.xml` and `Workouts-<id>.jsonl` files
  for the computer that went wrong, so other computers' plays stay intact.
- **Settings:** copy `Save\Preferences.ini` (and `Keymaps.ini`) into
  `%APPDATA%\StepMania\Save\`.
- **A previous build:** unzip the build zip over the install folder
  (`Program` and `Themes`).

## Running it automatically

Use Task Scheduler to run it daily, for example:

```powershell
$action  = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument '-NoProfile -ExecutionPolicy Bypass -File "C:\Games\StepMania-Backup\Backup-StepMania.ps1"'
$trigger = New-ScheduledTaskTrigger -Daily -At 3am
$options = New-ScheduledTaskSettingsSet -StartWhenAvailable
Register-ScheduledTask -TaskName 'StepMania Backup' -Action $action -Trigger $trigger -Settings $options
```

`-StartWhenAvailable` runs a missed backup the next time the PC is on.
Point it at a copy of the script outside the source checkout, as above.
