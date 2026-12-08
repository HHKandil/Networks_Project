$ErrorActionPreference = "Stop"
Write-Host "1/4 Student 2: Maven/JUnit protocol tests"
mvn clean test
Write-Host "2/4 Student 2: JavaScript protocol tests"
node web/protocol-test.cjs
Write-Host "3/4 Student 1 + Student 4: compile live server and database"
New-Item -ItemType Directory -Force out | Out-Null
javac -encoding UTF-8 -cp "lib/sqlite-jdbc-3.41.2.2.jar" -d out ChatServer.java ClientHandler.java Connection.java Message.java MessageRouter.java ServerStats.java StatsHttpServer.java TcpConnection.java TestClient.java WebSocketConnection.java server/database/Database.java server/database/StoredMessage.java server/database/DatabaseTest.java
Write-Host "4/4 Student 4: run standalone database test"
java -cp "out;lib/sqlite-jdbc-3.41.2.2.jar" database.DatabaseTest
Write-Host "All local checks completed. Continue with the live two/three-phone tests in README.md."
