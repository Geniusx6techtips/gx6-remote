# GX6 Remote — Windows user-space installer (PowerShell)
# Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
# Free, unlimited, open-source remote desktop. No account, no session cap.
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File .\install.ps1   # from a checkout
#   $env:GX6_REMOTE_ZIP_URL = "https://…/gx6-remote.zip"; .\install.ps1
#
# Installs into %LOCALAPPDATA%\GX6Remote with a gx6-remote.cmd launcher in
# %LOCALAPPDATA%\GX6Remote\bin (added to your user PATH). No admin rights,
# no system changes, safe to re-run (idempotent).
#
# Uninstall: delete %LOCALAPPDATA%\GX6Remote and remove its bin folder
# from your user PATH.
#
# STATUS: untested — written without a Windows machine. Review before use.

$ErrorActionPreference = "Stop"

$InstallDir = if ($env:GX6_REMOTE_HOME) { $env:GX6_REMOTE_HOME }
              else { Join-Path $env:LOCALAPPDATA "GX6Remote" }
$BinDir = Join-Path $InstallDir "bin"
$Launcher = Join-Path $BinDir "gx6-remote.cmd"

function Say($msg) { Write-Host $msg }
function Die($msg) { Write-Error "gx6-remote install: $msg"; exit 1 }

# --- work out where the source files are ----------------------------------
$SrcDir = $null
$ScriptDir = if ($PSScriptRoot) { $PSScriptRoot } else { (Get-Location).Path }
if ((Test-Path (Join-Path $ScriptDir "gx6remote")) ) {
    $SrcDir = $ScriptDir
}

$TmpDir = $null
try {
    if (-not $SrcDir) {
        if (-not $env:GX6_REMOTE_ZIP_URL) {
            Die @"
no local checkout found and GX6_REMOTE_ZIP_URL is not set.
Either clone the repo and run .\install.ps1 from inside it, or set
GX6_REMOTE_ZIP_URL to a gx6-remote release .zip and re-run.
"@
        }
        $TmpDir = Join-Path ([System.IO.Path]::GetTempPath()) `
            ("gx6-remote-" + [System.Guid]::NewGuid().ToString("N"))
        New-Item -ItemType Directory -Force -Path $TmpDir | Out-Null
        $ZipPath = Join-Path $TmpDir "gx6-remote.zip"
        Say "Downloading GX6 Remote..."
        Invoke-WebRequest -Uri $env:GX6_REMOTE_ZIP_URL -OutFile $ZipPath
        Expand-Archive -Path $ZipPath -DestinationPath (Join-Path $TmpDir "src")
        $Extracted = Join-Path $TmpDir "src"
        if (Test-Path (Join-Path $Extracted "gx6remote")) {
            $SrcDir = $Extracted
        } else {
            $inner = Get-ChildItem $Extracted -Directory |
                     Where-Object { Test-Path (Join-Path $_.FullName "gx6remote") } |
                     Select-Object -First 1
            if ($inner) { $SrcDir = $inner.FullName }
        }
        if (-not $SrcDir) { Die "zip did not contain a gx6remote package/binary" }
    }

    $Python = Get-Command python -ErrorAction SilentlyContinue
    if (-not $Python) { $Python = Get-Command py -ErrorAction SilentlyContinue }
    if (-not $Python) {
        Die "Python 3 is required (GX6 Remote's relay/host is Python). Install it from python.org (tick 'Add to PATH') and re-run."
    }

    # --- install ------------------------------------------------------------
    Say "Installing GX6 Remote to $InstallDir"
    New-Item -ItemType Directory -Force -Path $InstallDir, $BinDir | Out-Null

    # Refresh our own payload; leave anything else the user put there alone.
    foreach ($name in @("gx6remote", "controller")) {
        $dest = Join-Path $InstallDir $name
        if (Test-Path $dest) { Remove-Item $dest -Recurse -Force }
        $src = Join-Path $SrcDir $name
        if (Test-Path $src) { Copy-Item $src $dest -Recurse -Force }
    }
    Get-ChildItem $InstallDir -Recurse -Directory -Filter "__pycache__" `
        -ErrorAction SilentlyContinue |
        Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
    foreach ($name in @("README.md", "LICENSE")) {
        $src = Join-Path $SrcDir $name
        if (Test-Path $src) { Copy-Item $src (Join-Path $InstallDir $name) -Force }
    }

    # --- launcher shim --------------------------------------------------------
    # Prefer a real gx6remote.exe if one was installed; otherwise run the
    # Python package. Rewritten every run, so re-installs stay consistent.
    $LauncherBody = @"
@echo off
rem GX6 Remote launcher - installed by install.ps1
rem Copyright (c) 2026 GeniusX6 (Adhip Pandey) - MIT licence
set "GX6_DIR=$InstallDir"
if exist "%GX6_DIR%\gx6remote.exe" (
    "%GX6_DIR%\gx6remote.exe" %*
    exit /b %ERRORLEVEL%
)
set "PYTHONPATH=%GX6_DIR%;%PYTHONPATH%"
python -m gx6remote %*
"@
    Set-Content -Path $Launcher -Value $LauncherBody -Encoding ASCII

    # --- user PATH (no admin) -------------------------------------------------
    $UserPath = [Environment]::GetEnvironmentVariable("Path", "User")
    if (($UserPath -split ";") -notcontains $BinDir) {
        $NewPath = if ($UserPath) { "$UserPath;$BinDir" } else { $BinDir }
        [Environment]::SetEnvironmentVariable("Path", $NewPath, "User")
        Say "Added $BinDir to your user PATH (open a new terminal to use it)."
    }

    Say "Installed."
    Say "  Launcher: $Launcher"
    Say "  Files:    $InstallDir"
    Say ""
    Say "Try (in a new terminal): gx6-remote --help"
}
finally {
    if ($TmpDir -and (Test-Path $TmpDir)) {
        Remove-Item $TmpDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}
