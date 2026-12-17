#!/usr/bin/env bash
# Builds this fork's jar: upstream ExcellentCrates 7.2.0 (commit bc62591 of the `rewrite` branch, whose
# build is byte for byte the released ExcellentCrates-7.2.0.jar) with the froq commits on top. The version,
# 7.2.0-froq.<n>, is in build.gradle.kts: bump <n> on every change to the fork's own commits.
#
# Run from anywhere, in a shell on macOS/Linux or Git Bash on Windows; Gradle fetches the Java 25 toolchain.
# Output: crates-plugin/build/libs/ExcellentCrates-<version>.jar
set -euo pipefail
cd "$(dirname "$0")/.."

./gradlew -q clean :crates-plugin:test :crates-plugin:shadowJar
for jar in crates-plugin/build/libs/ExcellentCrates-*.jar; do
  if command -v sha256sum >/dev/null 2>&1; then sha256sum "$jar"; else shasum -a 256 "$jar"; fi
done
