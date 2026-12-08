#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# Pix2D headless bench — compiles the engine's device-independent layers plus a
# JVM test harness and runs it. No Android device or emulator required.
#
#   ./tools/headless/run.sh
#
# Environment:
#   JAVA          java executable (default: java on PATH)
#   KOTLIN_LIBS   directory containing kotlin-compiler jars
#   KOTLIN_STDLIB kotlin-stdlib.jar (default: $KOTLIN_LIBS/kotlin-stdlib.jar)
#   OUT           build dir (default: build/headless)
# ---------------------------------------------------------------------------
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
HERE="$ROOT/tools/headless"
JAVA="${JAVA:-java}"
KOTLIN_LIBS="${KOTLIN_LIBS:-}"
OUT="${OUT:-$ROOT/build/headless}"

if [[ -z "$KOTLIN_LIBS" ]]; then
  echo "KOTLIN_LIBS must point at the Kotlin compiler lib directory" >&2
  exit 2
fi
KOTLIN_STDLIB="${KOTLIN_STDLIB:-$KOTLIN_LIBS/kotlin-stdlib.jar}"
COMPILER_CP="$(ls "$KOTLIN_LIBS"/*.jar | tr '\n' ':')"

rm -rf "$OUT"
mkdir -p "$OUT"

# Engine sources that do not touch Android APIs (renderer/assets/audio/ui/input/
# core are device-only; the bench supplies small stubs for the few symbols the
# remaining layers need).
ENGINE_SRC=$(find "$ROOT/engine/src/main/java/com/pix2d/engine" -name '*.kt' \
  ! -path '*/renderer/*' ! -path '*/audio/*' ! -path '*/ui/*' \
  ! -path '*/assets/Assets.kt' ! -path '*/assets/AssetLibrary.kt' \
  ! -path '*/input/*' ! -path '*/core/*' ! -name 'BitmapUtils.kt' | sort)

echo "▸ compiling headless bench"
"$JAVA" -cp "$COMPILER_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect -nowarn \
  -cp "$KOTLIN_STDLIB" \
  -d "$OUT" \
  "$HERE"/org/json/*.kt \
  "$HERE"/stubs/android/content/ContextStub.kt \
  "$HERE"/stubs/android/os/EnvironmentStub.kt \
  "$HERE"/stubs/android/util/Log.kt \
  "$HERE"/stubs/com/pix2d/engine/renderer/Texture.kt \
  "$HERE"/stubs/com/pix2d/engine/input/InputStub.kt \
  "$HERE"/stubs/com/pix2d/engine/core/EngineStub.kt \
  "$HERE"/stubs/com/pix2d/engine/core/TimeStub.kt \
  "$HERE"/stubs/com/pix2d/engine/audio/AudioStub.kt \
  $ENGINE_SRC \
  "$HERE"/bench/Bench.kt

echo "▸ running"
"$JAVA" -cp "$OUT:$KOTLIN_STDLIB" bench.BenchKt
