@echo off
setlocal
set "ROOT=%~dp0"
cd /d "%ROOT%"
title CSEN 503 Chat Launcher

echo ==============================================
echo       CSEN 503 - CHAT APPLICATION
echo ==============================================
echo.
where java >nul 2>nul || (echo ERROR: Java is not installed or not on PATH.& pause & exit /b 1)
where javac >nul 2>nul || (echo ERROR: JDK compiler javac is not installed or not on PATH.& pause & exit /b 1)
where python >nul 2>nul || (echo ERROR: Python is not installed or not on PATH.& pause & exit /b 1)
if not exist "lib\sqlite-jdbc-3.41.2.2.jar" (echo ERROR: SQLite JDBC driver is missing.& pause & exit /b 1)

echo [1/3] Compiling the Java server...
if not exist out mkdir out
javac -encoding UTF-8 -cp "lib\sqlite-jdbc-3.41.2.2.jar" -d out ChatServer.java ClientHandler.java Connection.java Message.java MessageRouter.java ServerStats.java StatsHttpServer.java TcpConnection.java TestClient.java WebSocketConnection.java server\database\Database.java server\database\StoredMessage.java
if errorlevel 1 (echo.& echo Compilation failed. See errors above.& pause & exit /b 1)

echo [2/3] Starting Java chat server in a separate window...
start "CSEN Chat - Java Server" /D "%ROOT%" cmd /k "java -cp out;lib\sqlite-jdbc-3.41.2.2.jar ChatServer"

echo [3/3] Starting website in a separate window...
start "CSEN Chat - Website" /D "%ROOT%" cmd /k "python -m http.server 8000"

echo.
echo Both services have been launched in their own windows.
echo Keep those two windows open while using the chat.
echo Laptop: http://localhost:8000
echo Phones on the same Wi-Fi: use http://YOUR_LAPTOP_WIFI_IP:8000
echo Stats: http://localhost:8080
echo.
echo You can now close Visual Studio. Do NOT close the two Chat windows.
echo This launcher window can be closed.
pause
