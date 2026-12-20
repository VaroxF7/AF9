@echo off
rem Double-click to merge your open PRs, test them and sync the instance (tools\merge-and-sync.ps1).
rem Close Minecraft first: the script refuses to run while the game is open and never closes it.
setlocal
cd /d "%~dp0"
title AF9 merge and sync

where pwsh >nul 2>nul
if errorlevel 1 (
    echo PowerShell 7 ^(pwsh^) was not found. tools\merge-and-sync.ps1 needs it; Windows PowerShell 5 cannot run it.
    echo Install it once with:   winget install --id Microsoft.PowerShell
    echo then run this file again.
    goto :end
)

echo.
echo   [D] Dry run  - builds and tests for real, merges nothing, does not touch the instance (recommended first)
echo   [R] Real run - merges your open PRs, tests, syncs the instance
echo   [Q] Quit
echo.
choice /c DRQ /n /m "Dry run, real run or quit? [D/R/Q] "
if errorlevel 3 goto :end
if errorlevel 2 goto :real
pwsh -NoProfile -ExecutionPolicy Bypass -File "tools\merge-and-sync.ps1" -DryRun
goto :end

:real
echo.
choice /c YN /n /m "Really merge the open PRs on GitHub and sync the instance? [Y/N] "
if errorlevel 2 goto :end
pwsh -NoProfile -ExecutionPolicy Bypass -File "tools\merge-and-sync.ps1"

:end
echo.
echo Finished. The report is above; press any key to close.
pause >nul
endlocal
