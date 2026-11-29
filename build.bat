@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"

where python >nul 2>nul
if %errorlevel%==0 (
    python build.py %*
    goto :end
)

where py >nul 2>nul
if %errorlevel%==0 (
    py -3 build.py %*
    goto :end
)

echo [ERROR] Python ne nayden. Ustanovi Python 3 i zapusti: python build.py --install-sdk
:end
pause
