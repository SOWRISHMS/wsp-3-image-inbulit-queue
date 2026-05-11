#!/usr/bin/env bash
# ============================================================
#  build_and_run.sh  —  Build & launch the Java TCP Server
#  Supports Linux, macOS, and Windows (Git Bash / WSL).
# ============================================================
set -euo pipefail

SERVER_DIR="$(cd "$(dirname "$0")/server" && pwd)"

echo "╔══════════════════════════════════════╗"
echo "║   Building Java TCP Server           ║"
echo "╚══════════════════════════════════════╝"

# FIX 1: Use Maven wrapper instead of hand-rolling javac.
#   - mvnw finds all sources recursively (no more top-level-only *.java glob).
#   - Produces a self-contained fat-jar via spring-boot:repackage.
#   - Works cross-platform: mvnw on Linux/Mac, mvnw.cmd on Windows.
echo "► Running Maven build..."
cd "$SERVER_DIR"
./mvnw --no-transfer-progress clean package -DskipTests
echo "✓ Build successful."

# Locate the fat-jar produced by spring-boot:repackage.
JAR=$(ls "$SERVER_DIR"/target/tcp-image-server-*.jar 2>/dev/null | grep -v '\.original$' | head -1)
if [[ -z "$JAR" ]]; then
    echo "✗ No runnable jar found in $SERVER_DIR/target/. Build may have failed." >&2
    exit 1
fi

echo ""
echo "► Starting server: $JAR  (Ctrl+C to stop)"
echo ""

# FIX 2: Launch the Spring Boot fat-jar, not the bare TCPServer class.
#   - Classpath separator is handled by java -jar (no ; vs : issue).
#   - Entry point is the Main-Class in the jar's MANIFEST.MF.
java -jar "$JAR"
