@echo off
rem Double-click launcher: starts the server in its own window (it also serves the phone page - no Python needed).
cd /d "%~dp0"
start "CSEN 503 Chat Server" cmd /k run-server.bat
echo The server window was opened. The dashboard (with the QR code) opens in your browser: http://localhost:8080
echo Keep the server window open while you use the chat.
timeout /t 6 >nul
