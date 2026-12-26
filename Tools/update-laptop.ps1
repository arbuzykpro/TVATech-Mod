<#
    update-laptop.ps1 - replace the source on this PC with the newest from GitHub.

    -Install   pick the folders, then run the update at every Windows login
    (nothing)  update the picked folders now

    Nothing happens when GitHub has nothing new, so unpushed work survives a
    restart. When there is something new, changed files are first copied to
    TVATech-backups in the user folder, and unpushed commits are kept on a
    backup/laptop-... branch. Files GitHub does not know about (jars, notes)
    are left alone.

    To turn it off, delete TVATech-update.cmd from the shell:startup folder.
#>
[CmdletBinding()]
param([switch] $Install)

# Git writes normal progress to stderr, which "Stop" would treat as a crash.
$ErrorActionPreference = 'Continue'
$url       = 'https://github.com/arbuzykpro/TVATech-Mod.git'
$appDir    = Join-Path $env:LOCALAPPDATA 'TVATech-update'
$listFile  = Join-Path $appDir 'folders.txt'
$stamp     = Get-Date -Format 'yyyyMMdd-HHmmss'
$backupDir = Join-Path (Join-Path $HOME 'TVATech-backups') $stamp
$script:needsAttention = $false

function Invoke-Git([string] $folder, [string[]] $arguments) {
    $out = & git -C $folder -c core.quotepath=off -c core.longpaths=true @arguments
    if ($LASTEXITCODE -ne 0) { throw "git $($arguments[0]) failed" }
    return $out
}

function Update-Folder([string] $folder, [int] $index) {
    if (-not (Test-Path -LiteralPath $folder)) { throw 'this folder does not exist' }

    $fresh = -not (Test-Path -LiteralPath (Join-Path $folder '.git'))
    if ($fresh) {
        Invoke-Git $folder @('init', '-q')
        Invoke-Git $folder @('remote', 'add', 'origin', $url)
    }

    # Wi-Fi is often not up yet right after login.
    $fetched = $false
    foreach ($try in 1..6) {
        & git -C $folder fetch -q $url '+refs/heads/main:refs/remotes/origin/main'
        if ($LASTEXITCODE -eq 0) { $fetched = $true; break }
        if ($try -lt 6) { Start-Sleep -Seconds 10 }
    }
    if (-not $fetched) { throw 'could not reach GitHub' }
    $new = Invoke-Git $folder @('rev-parse', 'refs/remotes/origin/main')

    & git -C $folder rev-parse -q --verify HEAD | Out-Null
    $hasHead = $LASTEXITCODE -eq 0
    if ($hasHead) {
        & git -C $folder merge-base --is-ancestor $new HEAD
        if ($LASTEXITCODE -eq 0) { Write-Host '    already up to date'; return }
        $changed = @(Invoke-Git $folder @('diff', '--name-only', '--no-renames', 'HEAD'))
        # New files on GitHub may land on top of local files git does not track.
        $changed += @(Invoke-Git $folder @('diff', '--name-only', '--no-renames', '--diff-filter=A', 'HEAD', $new))
    } else {
        # Not a git folder before: compare its files with the newest version.
        Invoke-Git $folder @('read-tree', $new)
        $changed = @(Invoke-Git $folder @('diff', '--name-only', '--no-renames'))
    }

    $saved = 0
    foreach ($file in ($changed | Where-Object { $_ } | Select-Object -Unique)) {
        $from = Join-Path $folder $file
        if (-not (Test-Path -LiteralPath $from -PathType Leaf)) { continue }
        $to = Join-Path (Join-Path $backupDir "$index") $file
        New-Item -ItemType Directory -Force -Path (Split-Path $to) -ErrorAction Stop | Out-Null
        Copy-Item -LiteralPath $from -Destination $to -ErrorAction Stop
        $saved++
    }
    if ($saved) {
        Write-Host "    saved $saved local file(s) to $(Join-Path $backupDir "$index")" -ForegroundColor Yellow
        $script:needsAttention = $true
    }
    if ($hasHead) {
        & git -C $folder merge-base --is-ancestor HEAD $new
        if ($LASTEXITCODE -ne 0) {
            Invoke-Git $folder @('branch', "backup/laptop-$stamp", 'HEAD')
            Write-Host "    kept unpushed commits on branch backup/laptop-$stamp" -ForegroundColor Yellow
            $script:needsAttention = $true
        }
    }

    Invoke-Git $folder @('checkout', '-q', '-f', '--no-track', '-B', 'main', $new)
    Write-Host "    updated: $(Invoke-Git $folder @('log', '-1', '--format=%h %s'))" -ForegroundColor Green
}

function Install-Update {
    $found = @()
    if (Test-Path 'C:\Projects\TVATech-Mod') { $found += 'C:\Projects\TVATech-Mod' }
    if ($env:OneDrive -and (Test-Path -LiteralPath $env:OneDrive)) {
        Write-Host 'Looking for the mod in OneDrive...'
        $tail = '\src\main\java\com\tvatech\TVATech.java'
        $found += @(Get-ChildItem -LiteralPath $env:OneDrive -Recurse -File -Filter 'TVATech.java' -ErrorAction SilentlyContinue |
            Where-Object { $_.FullName.EndsWith($tail) -and $_.FullName -notmatch '\\ports\\|backup' } |
            ForEach-Object { $_.FullName.Substring(0, $_.FullName.Length - $tail.Length) })
    }
    $picked = @($found | Select-Object -Unique | Where-Object { (Read-Host "Keep this folder updated? $_ (y/n)") -match '^\s*y' })
    if (-not $picked) {
        $typed = (Read-Host 'No folder picked. Paste the mod folder path, or press Enter to cancel').Trim().Trim('"')
        if (-not $typed) { return $false }
        if (-not (Test-Path -LiteralPath (Join-Path $typed 'src\main\java\com\tvatech\TVATech.java'))) {
            Write-Host 'That is not the TVA Tech folder. Nothing installed.' -ForegroundColor Red
            return $false
        }
        $picked = @($typed)
    }

    New-Item -ItemType Directory -Force -Path $appDir -ErrorAction Stop | Out-Null
    Copy-Item -Force -LiteralPath $PSCommandPath -Destination (Join-Path $appDir 'update.ps1') -ErrorAction Stop
    $picked | Set-Content -LiteralPath $listFile -Encoding UTF8 -ErrorAction Stop
    $startup = Join-Path ([Environment]::GetFolderPath('Startup')) 'TVATech-update.cmd'
    '@powershell -NoProfile -ExecutionPolicy Bypass -File "%LOCALAPPDATA%\TVATech-update\update.ps1"' |
        Set-Content -LiteralPath $startup -Encoding ASCII -ErrorAction Stop
    Write-Host 'Installed. It now runs at every login.' -ForegroundColor Green
    return $true
}

if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    Write-Host 'Git is not installed.' -ForegroundColor Red
    $script:needsAttention = $true
} elseif (-not $Install -or (Install-Update)) {
    $index = 0
    foreach ($folder in @(Get-Content -LiteralPath $listFile -Encoding UTF8 | Where-Object { $_ })) {
        $index++
        Write-Host "TVA Tech: $folder" -ForegroundColor Cyan
        try { Update-Folder $folder $index }
        catch {
            Write-Host "    not updated: $_" -ForegroundColor Red
            $script:needsAttention = $true
        }
    }
}

# At login the window closes by itself unless there is something to read.
if ($script:needsAttention -and -not $Install) { Read-Host 'Press Enter to close' | Out-Null }
