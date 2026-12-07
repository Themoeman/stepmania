<#
.SYNOPSIS
    Backs up StepMania profiles, settings and the game build.

.DESCRIPTION
    Each run writes to every destination that is available (a missing USB
    drive is skipped, not an error):

      profiles  A dated zip of %APPDATA%\StepMania\Save (profiles, including
                a LocalProfiles junction into Google Drive, Preferences.ini,
                key mappings, machine profile) and Screenshots. The newest
                -Keep zips are kept.
      build     A zip of the game's Program and Themes folders, made only
                when they've changed since the last build backup. The newest
                -KeepBuilds are kept.
      songs     With -MirrorSongs, a mirror of the game's Songs folder,
                copying only new or changed files. Not versioned.

    Works in Windows PowerShell 5.1 and PowerShell 7, so Task Scheduler can
    run it with powershell.exe.

.EXAMPLE
    .\Backup-StepMania.ps1

.EXAMPLE
    .\Backup-StepMania.ps1 -MirrorSongs -Destinations 'G:\My Drive\StepMania Backups'
#>
[CmdletBinding()]
param(
    # Folders to back up to. Each gets its own copy.
    [string[]] $Destinations = @('E:\StepMania Backups', 'G:\My Drive\StepMania Backups'),
    # Where the game is installed (the folder holding Program, Themes, Songs).
    [string] $GamePath = 'C:\Games\StepMania',
    # StepMania's user data folder (holds Save and Screenshots).
    [string] $DataPath = (Join-Path $env:APPDATA 'StepMania'),
    # How many profile zips to keep in each destination.
    [int] $Keep = 30,
    # How many build zips to keep in each destination.
    [int] $KeepBuilds = 5,
    # Also mirror the Songs folder. Can take a long time the first run.
    [switch] $MirrorSongs
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$stamp = Get-Date -Format 'yyyy-MM-dd_HHmmss'
$messages = New-Object System.Collections.Generic.List[string]
function Write-Note([string] $text) {
    $line = "{0}  {1}" -f (Get-Date -Format 's'), $text
    $messages.Add($line)
    Write-Host $line
}

# Copies a folder with robocopy (follows junctions). Throws on real failures.
function Copy-Tree([string] $from, [string] $to, [string[]] $extra = @()) {
    $rcArgs = @($from, $to, '/E', '/R:2', '/W:2', '/NP', '/NFL', '/NDL', '/NJH', '/NJS') + $extra
    & robocopy @rcArgs | Out-Null
    # Robocopy exit codes 0-7 mean success (with or without files copied).
    if ($LASTEXITCODE -ge 8) { throw "robocopy failed ($LASTEXITCODE) copying $from" }
}

# Zips a folder's files and checks the zip opens with the same number of
# files. Entries are added one by one so paths use "/", as the zip format
# requires; Windows PowerShell 5.1's ZipFile.CreateFromDirectory writes "\",
# which other unzip tools and phones don't treat as folders.
function New-CheckedZip([string] $folder, [string] $zipPath) {
    $tmp = "$zipPath.partial"
    if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Force }
    $files = @(Get-ChildItem -LiteralPath $folder -Recurse -File -Force)
    $base = $folder.TrimEnd('\') + '\'
    $stream = [IO.File]::Open($tmp, [IO.FileMode]::CreateNew)
    try {
        $archive = New-Object IO.Compression.ZipArchive($stream, [IO.Compression.ZipArchiveMode]::Create)
        try {
            foreach ($file in $files) {
                $entryName = $file.FullName.Substring($base.Length).Replace('\', '/')
                [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                    $archive, $file.FullName, $entryName, [IO.Compression.CompressionLevel]::Optimal)
            }
        } finally { $archive.Dispose() }
    } finally { $stream.Dispose() }
    $expected = $files.Count
    $zip = [IO.Compression.ZipFile]::OpenRead($tmp)
    try { $actual = @($zip.Entries | Where-Object { $_.Name -ne '' -and $_.FullName -notmatch '\\' }).Count } finally { $zip.Dispose() }
    if ($actual -ne $expected) {
        Remove-Item -LiteralPath $tmp -Force
        throw "zip check failed for $zipPath ($actual of $expected files)"
    }
    Move-Item -LiteralPath $tmp -Destination $zipPath -Force
    return $actual
}

# Deletes all but the newest $count files matching $pattern in $folder.
function Remove-OldFiles([string] $folder, [string] $pattern, [int] $count) {
    Get-ChildItem -LiteralPath $folder -Filter $pattern -File |
        Sort-Object LastWriteTime -Descending |
        Select-Object -Skip $count |
        ForEach-Object { Remove-Item -LiteralPath $_.FullName -Force; Write-Note "  removed old $($_.Name)" }
}

# A short fingerprint of a set of folders, from file names, sizes and times.
function Get-Fingerprint([string[]] $folders) {
    $sb = New-Object System.Text.StringBuilder
    foreach ($f in $folders) {
        Get-ChildItem -LiteralPath $f -Recurse -File -Force | Sort-Object FullName | ForEach-Object {
            [void]$sb.Append($_.FullName.Substring($f.Length)).Append('|').Append($_.Length).Append('|').Append($_.LastWriteTimeUtc.Ticks).Append("`n")
        }
    }
    $sha = [Security.Cryptography.SHA256]::Create()
    $hash = $sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($sb.ToString()))
    return (-join ($hash[0..5] | ForEach-Object { $_.ToString('x2') }))
}

Write-Note "StepMania backup started"
if (Get-Process -Name StepMania -ErrorAction SilentlyContinue) {
    Write-Note "Note: StepMania is running; a profile being saved right now may be caught mid-save."
}

$save = Join-Path $DataPath 'Save'
if (-not (Test-Path -LiteralPath $save)) { throw "StepMania save folder not found: $save" }

# Stage profiles and settings once, then zip once and copy the zip out.
$temp = [IO.Path]::GetTempPath()
$staging = Join-Path $temp "StepManiaBackup-$stamp"
$buildStage = Join-Path $temp "StepManiaBuild-$stamp"
$profileZip = Join-Path $temp "StepMania-profiles-$stamp.zip"
$buildZip = $null
$done = New-Object System.Collections.Generic.List[string]
$failed = 0
try {
    New-Item -ItemType Directory -Path $staging | Out-Null
    Copy-Tree $save (Join-Path $staging 'Save')
    $shots = Join-Path $DataPath 'Screenshots'
    if (Test-Path -LiteralPath $shots) { Copy-Tree $shots (Join-Path $staging 'Screenshots') }
    $n = New-CheckedZip $staging $profileZip
    Write-Note ("Profiles and settings: {0} files, {1:N0} KB" -f $n, ((Get-Item -LiteralPath $profileZip).Length / 1KB))

    $buildFolders = @('Program', 'Themes') | ForEach-Object { Join-Path $GamePath $_ } | Where-Object { Test-Path -LiteralPath $_ }
    $fingerprint = if ($buildFolders) { Get-Fingerprint $buildFolders } else { $null }

    foreach ($dest in $Destinations) {
        $root = [IO.Path]::GetPathRoot($dest)
        if (-not (Test-Path -LiteralPath $root)) {
            Write-Note "Skipped $dest (drive not connected)"
            continue
        }
        try {
            New-Item -ItemType Directory -Force -Path $dest | Out-Null

            Copy-Item -LiteralPath $profileZip -Destination (Join-Path $dest (Split-Path $profileZip -Leaf)) -Force
            Remove-OldFiles $dest 'StepMania-profiles-*.zip' $Keep

            if ($fingerprint) {
                $name = "StepMania-build-$fingerprint.zip"
                if (Test-Path -LiteralPath (Join-Path $dest $name)) {
                    Write-Note "  build unchanged ($fingerprint), not copied again"
                } else {
                    if (-not $buildZip) {
                        New-Item -ItemType Directory -Path $buildStage | Out-Null
                        foreach ($f in $buildFolders) { Copy-Tree $f (Join-Path $buildStage (Split-Path $f -Leaf)) }
                        $buildZip = Join-Path $temp $name
                        $bn = New-CheckedZip $buildStage $buildZip
                        Write-Note ("Game build {0}: {1} files, {2:N1} MB" -f $fingerprint, $bn, ((Get-Item -LiteralPath $buildZip).Length / 1MB))
                    }
                    Copy-Item -LiteralPath $buildZip -Destination (Join-Path $dest $name) -Force
                    Remove-OldFiles $dest 'StepMania-build-*.zip' $KeepBuilds
                }
            }

            if ($MirrorSongs) {
                $songs = Join-Path $GamePath 'Songs'
                if (Test-Path -LiteralPath $songs) {
                    Write-Note "  mirroring Songs (only new or changed files)..."
                    Copy-Tree $songs (Join-Path $dest 'Songs') @('/MIR')
                }
            }

            Write-Note "Backed up to $dest"
            $done.Add($dest)
        } catch {
            Write-Note "FAILED for ${dest}: $($_.Exception.Message)"
            $failed++
        }
    }
} finally {
    foreach ($p in @($staging, $buildStage, $profileZip, $buildZip)) {
        if ($p -and (Test-Path -LiteralPath $p)) { Remove-Item -LiteralPath $p -Recurse -Force }
    }
}

Write-Note "Done: $($done.Count) destination(s) backed up, $failed failed"
# Keep a running log next to the backups in each destination that worked.
foreach ($dest in $done) {
    Add-Content -LiteralPath (Join-Path $dest 'backup-log.txt') -Value (@($messages) + '')
}
if ($done.Count -eq 0) { exit 1 }
exit 0
