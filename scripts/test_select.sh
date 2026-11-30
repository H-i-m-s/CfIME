#!/bin/bash
# 由 run_tests.sh 调用，不单独使用。
#
# 从工作区改动推断该跑哪些测试，往 stdout 每行写一个 Gradle --tests 模式。
# 输出单行 FULL 表示推断不出安全子集（改了构建脚本、资源或原生库），调用方应改跑全量。
#
# 映射规则（目录名即包名，两边是同一套 Java 包）：
#   app/src/main/java/com/kingzcheung/xime/ui/keyboard/Foo.kt
#     → com.kingzcheung.xime.ui.keyboard.*
#   app/src/test/java/com/kingzcheung/xime/rime/FooTest.kt
#     → com.kingzcheung.xime.rime.FooTest
#
# 工作区干净时退回看最近一次提交的改动。只读，不写任何文件。

set -euo pipefail
cd "$(dirname "$0")/.."

changed=$(
  {
    git diff --name-only 2>/dev/null || true
    git diff --cached --name-only 2>/dev/null || true
    git ls-files --others --exclude-standard 2>/dev/null || true
  } | sed '/^$/d' | sort -u
)

if [ -z "$changed" ]; then
  changed=$(git show --name-only --pretty=format: HEAD 2>/dev/null | sed '/^$/d' | sort -u)
fi

if [ -z "$changed" ]; then
  echo FULL
  exit 0
fi

# 这些改动会换掉整个测试 classpath 或原生库，按包挑子集不可靠，直接全量：
# 构建脚本、Gradle 配置、生成资源的脚本、assets、jni、清单、plugin-core 模块。
if printf '%s\n' "$changed" | grep -Eq '^(app/build\.gradle\.kts|build\.gradle\.kts|settings\.gradle\.kts|gradle\.properties|gradle/|app/build-logic/|app/src/main/assets/|app/src/main/jni/|app/src/main/AndroidManifest\.xml|plugin-core/)'; then
  echo FULL
  exit 0
fi

patterns=$(
  printf '%s\n' "$changed" | while IFS= read -r f; do
    case "$f" in
      app/src/test/java/*.kt|app/src/test/java/*.java)
        cls=${f#app/src/test/java/}
        cls=${cls%.*}
        printf '%s\n' "${cls//\//.}"
        ;;
      app/src/main/java/*.kt|app/src/main/java/*.java)
        dir=${f#app/src/main/java/}
        dir=${dir%/*}
        printf '%s.*\n' "${dir//\//.}"
        ;;
    esac
  done | sort -u
)

if [ -z "$patterns" ]; then
  echo FULL
  exit 0
fi

printf '%s\n' "$patterns"
