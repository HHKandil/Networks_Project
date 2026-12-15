@echo off
rem Run ONCE as Administrator (right-click -> Run as administrator).
rem Windows Firewall blocks incoming connections by default, so phones cannot reach the laptop until these ports are opened.
net session >nul 2>nul || (echo Please right-click this file and choose "Run as administrator".& pause & exit /b 1)
netsh advfirewall firewall delete rule name="CSEN503 Chat" >nul 2>nul
netsh advfirewall firewall add rule name="CSEN503 Chat" dir=in action=allow protocol=TCP localport=5000,5001,8000,8080 profile=any
echo.
echo Done: TCP ports 5000, 5001, 8000 and 8080 are now open for incoming connections.
pause
