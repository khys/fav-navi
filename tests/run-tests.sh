#!/bin/bash
# Logic tests without Gradle: javac against android.jar, run on the JVM.
set -e
cd "$(dirname "$0")/.."
TC="${ANDROID_TOOLCHAIN:-$HOME/workspace/android-toolchain}"
export JAVA_HOME="${JAVA_HOME:-$TC/jdk}"
AJAR="$TC/sdk/platforms/android-34/android.jar"
OUT=tests/build
rm -rf "$OUT"; mkdir -p "$OUT"
# DiagLog references Car App Library / Lifecycle types; pull classes.jar
# out of the AAR so the logic sources compile on the JVM too.
unzip -q -p libs/app-1.8.0.aar classes.jar > "$OUT/car-app.jar"
CP="$AJAR:$OUT/car-app.jar:libs/lifecycle-common-jvm-2.8.7.jar"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -cp "$CP" -d "$OUT" \
  app/src/main/java/io/github/khys/favnavi/FavPlace.java \
  app/src/main/java/io/github/khys/favnavi/CoordParser.java \
  app/src/main/java/io/github/khys/favnavi/PlaceSearch.java \
  app/src/main/java/io/github/khys/favnavi/CarPaging.java \
  app/src/main/java/io/github/khys/favnavi/ShortUrlResolver.java \
  app/src/main/java/io/github/khys/favnavi/PlaceStore.java \
  app/src/main/java/io/github/khys/favnavi/DiagLog.java \
  app/src/main/java/io/github/khys/favnavi/ReportSender.java \
  app/src/main/java/io/github/khys/favnavi/NaviLauncher.java \
  app/src/main/java/io/github/khys/favnavi/Settings.java \
  app/src/main/java/io/github/khys/favnavi/PlaceJson.java \
  tests/FavNaviLogicTest.java
"$JAVA_HOME/bin/java" -cp "$OUT:$CP" FavNaviLogicTest
