#!/usr/bin/env bash
# Tes host parsing + store percakapan + pemangkasan konteks (tanpa jaringan).
# Butuh JDK 17.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$(pwd)/tools/jdk17}"
mkdir -p build/test-classes
"$JAVA_HOME/bin/javac" -encoding UTF-8 \
  -classpath "$(pwd)/tools/android-sdk/platforms/android-34/android.jar:tests/lib/json-20240303.jar" \
  -d build/test-classes src/com/budi/aichat/*.java \
  tests/ApiClientTest.java tests/MediaParserTest.java tests/ConversationTest.java tests/CatalogTest.java tests/BackupTest.java tests/DownloadTest.java tests/LocalModelsTest.java tests/LocalGenTest.java tests/KeyboardLayoutTest.java tests/LocalJobTest.java
"$JAVA_HOME/bin/java" -cp "build/test-classes:tests/lib/json-20240303.jar" ApiClientTest
"$JAVA_HOME/bin/java" -cp "build/test-classes:tests/lib/json-20240303.jar" MediaParserTest
"$JAVA_HOME/bin/java" -cp "build/test-classes:tests/lib/json-20240303.jar" ConversationTest
"$JAVA_HOME/bin/java" -cp "build/test-classes:tests/lib/json-20240303.jar" CatalogTest
"$JAVA_HOME/bin/java" -cp "build/test-classes:tests/lib/json-20240303.jar" BackupTest
"$JAVA_HOME/bin/java" -cp "build/test-classes:tests/lib/json-20240303.jar" DownloadTest
"$JAVA_HOME/bin/java" -cp "build/test-classes:tests/lib/json-20240303.jar" LocalModelsTest
"$JAVA_HOME/bin/java" -cp "build/test-classes:tests/lib/json-20240303.jar" LocalGenTest
"$JAVA_HOME/bin/java" -cp "build/test-classes:tests/lib/json-20240303.jar" KeyboardLayoutTest
"$JAVA_HOME/bin/java" -cp "build/test-classes:tests/lib/json-20240303.jar" LocalJobTest
