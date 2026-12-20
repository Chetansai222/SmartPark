@echo off
setlocal EnableExtensions EnableDelayedExpansion
title SmartPark Java OOP Launcher

cd /d "%~dp0"
if %errorlevel% neq 0 (
    echo ERROR: Failed to change directory to "%~dp0".
    pause
    exit /b 1
)

where javac >nul 2>nul
if %errorlevel% neq 0 (
    echo ERROR: javac not found on PATH. Please install a JDK and add its bin folder to PATH.
    pause
    exit /b 1
)
where java >nul 2>nul
if %errorlevel% neq 0 (
    echo ERROR: java not found on PATH. Please install a JDK and add its bin folder to PATH.
    pause
    exit /b 1
)

echo [1/4] Compiling SmartPark Java backend...
if not exist bin mkdir bin
if not exist "lib\mysql-connector-j-8.4.0.jar" (
    echo WARNING: lib\mysql-connector-j-8.4.0.jar not found. Running without MySQL JDBC driver ^(in-memory fallback^).
)
javac -cp "lib\*" -d bin src\*.java
if %errorlevel% neq 0 (
    echo ERROR: Compilation failed!
    pause
    exit /b %errorlevel%
)

set "PORT=8080"
set "ALREADY_RUNNING=0"

echo [2/4] Checking port %PORT%...
powershell -NoProfile -Command "try { $r = Invoke-RestMethod -Uri 'http://localhost:8080/api/health' -TimeoutSec 2; if ($r.app -eq 'SmartPark') { exit 0 } else { exit 1 } } catch { exit 1 }" >nul 2>nul
if %errorlevel% equ 0 (
    set "ALREADY_RUNNING=1"
    echo SmartPark is already running at http://localhost:8080.
) else (
    for /f "usebackq delims=" %%P in (`powershell -NoProfile -Command "$found = $null; foreach ($p in 8080..8090) { try { $l = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Any, $p); $l.Start(); $l.Stop(); $found = $p; break } catch {} }; if ($found) { Write-Output $found }"`) do (
        set "PORT=%%P"
    )
    if "!PORT!"=="" (
        echo ERROR: No free port found between 8080 and 8090.
        pause
        exit /b 1
    )
)

set "URL=http://localhost:!PORT!"

if "!ALREADY_RUNNING!"=="0" (
    echo [3/4] Starting SmartPark Server on !URL! ...
    start "SmartPark Java OOP Server" /d "%~dp0" cmd /k "java -cp bin;lib\* SmartParkServer !PORT!"
) else (
    echo [3/4] Reusing running SmartPark Server on !URL! ...
)

echo [4/4] Waiting for server to become reachable at !URL!/api/health ...
set "READY=0"
for /l %%I in (1,1,30) do (
    if "!READY!"=="0" (
        powershell -NoProfile -Command "try { $r = Invoke-WebRequest -Uri '!URL!/api/health' -UseBasicParsing -TimeoutSec 1; if ($r.StatusCode -eq 200) { exit 0 } else { exit 1 } } catch { exit 1 }" >nul 2>nul
        if !errorlevel! equ 0 (
            set "READY=1"
        ) else (
            ping -n 2 127.0.0.1 >nul
        )
    )
)

if "!READY!"=="1" (
    echo SmartPark is ready! Opening !URL! ...
    start "" "!URL!"
    exit /b 0
) else (
    echo ERROR: Server did not become reachable at !URL!/api/health within the timeout.
    echo Check the "SmartPark Java OOP Server" console window for details.
    pause
    exit /b 1
)
