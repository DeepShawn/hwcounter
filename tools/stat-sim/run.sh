#!/bin/sh
# 用 Gradle 自带的 Kotlin 编译器在 JVM 上跑 StatTable / StatPhoto 测试：sh tools/stat-sim/run.sh
set -e
cd "$(dirname "$0")"
L=${GRADLE_LIB:-/opt/gradle/lib}
CP="$L/kotlin-compiler-embeddable-2.0.21.jar:$L/kotlin-stdlib-2.0.21.jar:$L/kotlin-reflect-2.0.21.jar:$L/kotlin-script-runtime-2.0.21.jar:$(ls $L/kotlinx-coroutines-core-jvm-*.jar | head -1):$(ls $L/annotations-*.jar | head -1):$(ls $L/trove4j-*.jar | head -1)"
SRC=../../app/src/main/java/com/deepshawn/hwcounter
OUT=${OUT:-/tmp/stat-sim}
mkdir -p "$OUT"
# data/ 里不依赖 Android 的文件（Models.kt 引用了它们）
DATA=$(grep -L "^import android\|^import androidx\|^import kotlinx.coroutines\|^import okhttp\|^import kotlinx.serialization.json" $SRC/data/*.kt)
java -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -cp "$L/kotlin-stdlib-2.0.21.jar" -d "$OUT" \
  SerStub.kt StatTest.kt $DATA $SRC/recog/SeatingLogic.kt $SRC/recog/StatTable.kt $SRC/recog/StatPhoto.kt 2>&1 | grep -v "^warning" || true
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT:$L/kotlin-stdlib-2.0.21.jar" StatTestKt
