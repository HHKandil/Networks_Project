# Local self-checks. Run from the project folder:  .\test-local.ps1
$ErrorActionPreference = "Stop"
New-Item -ItemType Directory -Force out | Out-Null
Write-Host "1/4 Compile server, database and tools"
javac -encoding UTF-8 -cp "lib/sqlite-jdbc-3.41.2.2.jar" -d out ChatServer.java ClientHandler.java Connection.java Message.java MessageRouter.java ServerStats.java StatsHttpServer.java WebHttpServer.java Lan.java QrCode.java TcpConnection.java WebSocketConnection.java TestClient.java Benchmark.java server\database\Database.java server\database\StoredMessage.java server\database\DatabaseTest.java
Write-Host "2/4 Standalone database test"
java -cp "out;lib/sqlite-jdbc-3.41.2.2.jar" database.DatabaseTest
if (Get-Command mvn -ErrorAction SilentlyContinue) { Write-Host "3/4 Maven protocol-module tests"; mvn -q clean test } else { Write-Host "3/4 SKIPPED (Maven not installed - only needed for the optional protocol codec module)" }
if (Get-Command node -ErrorAction SilentlyContinue) { Write-Host "4/4 JavaScript codec tests"; node web/protocol-test.cjs } else { Write-Host "4/4 SKIPPED (Node.js not installed - only needed for the optional codec module)" }
Write-Host "Done. Now do the live phone tests in docs/CHECKLIST.md"
