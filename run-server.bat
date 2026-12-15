@echo off
setlocal
cd /d "%~dp0"
title CSEN 503 Chat Server
where javac >nul 2>nul || (echo ERROR: JDK not found. Install JDK 17 or newer ^(javac must work in this terminal^).& pause & exit /b 1)
if not exist out mkdir out
echo [1/2] Compiling...
javac -encoding UTF-8 -cp "lib\sqlite-jdbc-3.41.2.2.jar" -d out ChatServer.java ClientHandler.java Connection.java Message.java MessageRouter.java ServerStats.java StatsHttpServer.java WebHttpServer.java Lan.java QrCode.java TcpConnection.java WebSocketConnection.java TestClient.java Benchmark.java server\database\Database.java server\database\StoredMessage.java
if errorlevel 1 (echo.& echo COMPILATION FAILED - read the errors above.& pause & exit /b 1)
echo [2/2] Starting the server ^(Ctrl+C stops it^)...
java -cp "out;lib\sqlite-jdbc-3.41.2.2.jar" ChatServer %*
pause
