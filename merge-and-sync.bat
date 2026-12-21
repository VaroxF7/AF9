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
echo   [D] Dry run   - builds the changed modules, merges nothing, does not touch the instance
echo   [R] Real run  - merges your open PRs, builds the changed modules, syncs the instance (about a minute)
echo   [V] Verified  - like R but also runs all tests of the changed modules (slow, minutes)
echo   [Q] Quit
echo.
choice /c DRVQ /n /m "Dry run, real run, verified run or quit? [D/R/V/Q] "
if errorlevel 4 goto :end
if errorlevel 3 goto :verify
if errorlevel 2 goto :real
pwsh -NoProfile -ExecutionPolicy Bypass -File "tools\merge-and-sync.ps1" -DryRun
goto :end

:real
echo.
choice /c YN /n /m "Really merge the open PRs on GitHub and sync the instance? [Y/N] "
if errorlevel 2 goto :end
pwsh -NoProfile -ExecutionPolicy Bypass -File "tools\merge-and-sync.ps1"
goto :end

:verify
echo.
choice /c YN /n /m "Really merge the open PRs on GitHub, run the tests and sync the instance? [Y/N] "
if errorlevel 2 goto :end
pwsh -NoProfile -ExecutionPolicy Bypass -File "tools\merge-and-sync.ps1" -Verify

:end
echo.
echo Finished. The report is above; press any key to close.
pause >nul
endlocal
