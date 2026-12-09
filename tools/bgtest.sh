#!/usr/bin/env bash
# Background test run: off-screen, unfocused, silent dev client (see CLAUDE.md "Testing").
# Pictures and report.txt land in build/run/clientGameTest/pmtest; log in _scratch.
cd "$(dirname "$0")/.."
export JAVA_HOME="/e/Claude/shared-tools/jdk/jdk-25.0.5+8" GRADLE_USER_HOME="E:/Claude/Minecraft/.gradle-home" \
       TEMP="E:/Claude/Minecraft/_scratch" TMP="E:/Claude/Minecraft/_scratch"
timeout 420 ./gradlew runClientGameTest --console=plain > /e/Claude/Minecraft/_scratch/pm_gametest.log 2>&1
rc=$?; echo "exit=$rc"; [ $rc = 124 ] && echo "TIMED OUT after 7 min: check for a hung java.exe (the test client) and end it"
grep -E "\[pmtest\]|\[Photomode\]|BUILD|ERROR" /e/Claude/Minecraft/_scratch/pm_gametest.log | cut -c1-260 | tail -60
