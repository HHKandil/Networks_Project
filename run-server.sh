#!/bin/bash
# macOS / Linux launcher:  ./run-server.sh
cd "$(dirname "$0")"
mkdir -p out
javac -encoding UTF-8 -cp "lib/sqlite-jdbc-3.41.2.2.jar" -d out ChatServer.java ClientHandler.java Connection.java Message.java MessageRouter.java ServerStats.java StatsHttpServer.java WebHttpServer.java Lan.java QrCode.java TcpConnection.java WebSocketConnection.java TestClient.java Benchmark.java server/database/Database.java server/database/StoredMessage.java || exit 1
exec java -cp "out:lib/sqlite-jdbc-3.41.2.2.jar" ChatServer "$@"
