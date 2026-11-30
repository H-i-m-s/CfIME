#!/bin/bash
# CyIME 测试入口。
#
# 平时改完代码用默认档：
#   ./run_tests.sh              fast，按当前改动挑相关测试包
#
# 提交前跑全量：
#   ./run_tests.sh full         全量单元测试（app + plugin-core）
#
# 只动界面时：
#   ./run_tests.sh render       只跑渲染和截图类
#
# 其他：
#   ./run_tests.sh instrumented 仪器测试，需要连接设备或启动模拟器
#   ./run_tests.sh coverage     生成覆盖率报告
#   ./run_tests.sh help         列出各档跑什么、大概多久
#
# Windows 的 PowerShell 里这样调用：bash run_tests.sh
#
# 并行度默认按本机核数算（app/build.gradle.kts 里），临时改：
#   CYIME_TEST_FORKS=2 bash run_tests.sh full

set -euo pipefail
cd "$(dirname "$0")"

GRADLE=(./gradlew)
if [ -n "${CYIME_TEST_FORKS:-}" ]; then
    GRADLE+=("-Pcyime.testForks=$CYIME_TEST_FORKS")
fi

# 全量：两个模块都跑
run_full() {
    "${GRADLE[@]}" :app:testDebugUnitTest :plugin-core:testDebugUnitTest
}

cmd_fast() {
    local selection
    selection=$(bash scripts/test_select.sh)

    if [ "$selection" = "FULL" ]; then
        echo "改动涉及构建配置、assets、原生库或 plugin-core，按包挑子集不安全，改跑全量。"
        echo ""
        run_full
        return 0
    fi

    local patterns=()
    while IFS= read -r line; do
        if [ -n "$line" ]; then patterns+=("$line"); fi
    done <<<"$selection"

    if [ ${#patterns[@]} -eq 0 ]; then
        echo "没有识别出能映射到测试包的改动，改跑全量。"
        echo ""
        run_full
        return 0
    fi

    echo "fast 档：${#patterns[@]} 个测试范围"
    local args=()
    for p in "${patterns[@]}"; do
        echo "  $p"
        args+=(--tests "$p")
    done
    echo ""
    echo "fast 档只覆盖直接相关的包。改到 util、model、data 这类公共代码时，"
    echo "别的包可能被牵连，提交前请跑 ./run_tests.sh full。"
    echo ""

    "${GRADLE[@]}" :app:testDebugUnitTest "${args[@]}"
}

cmd_render() {
    echo "只跑渲染和截图类（*RenderTest 与 ui/render 包）"
    echo ""
    "${GRADLE[@]}" :app:testDebugUnitTest \
        --tests "com.kingzcheung.xime.ui.render.*" \
        --tests "*RenderTest"
}

cmd_help() {
    cat <<'EOF'
CyIME 测试入口

  ./run_tests.sh [档位]

档位            跑什么                                        大致耗时
  fast（默认）  按 git 改动挑相关测试包，改动涉及 build 脚本、    几十秒到两分钟
                assets、jni、plugin-core 时自动改跑全量
  full          全量单元测试，app + plugin-core              四到六分钟
  render        只跑渲染和截图类，*RenderTest 与 ui/render     一到两分钟
  instrumented  仪器测试，需要设备或模拟器                    十几分钟
  coverage      全量 + 覆盖率报告                             同 full 再多一两分钟
  all           全量 + 仪器测试

fast 档怎么挑包
  改 app/src/main/java/com/kingzcheung/xime/ui/keyboard/Foo.kt
    → 跑 com.kingzcheung.xime.ui.keyboard.*
  改 app/src/test/java/com/kingzcheung/xime/rime/FooTest.kt
    → 只跑 FooTest
  工作区干净时，看最近一次提交改了什么

并行度
  三级取值，前面的优先：
    1. ./gradlew ... -Pcyime.testForks=N
    2. CYIME_TEST_FORKS=N bash run_tests.sh full
    3. 默认：按本机逻辑核算，cores/3 夹在 2~6（这台机器 32 核给 6 个）
  不传就是用默认值。实际用了几何会在每次跑测试时打一行出来。

CI 上用什么
  ./run_tests.sh full
EOF
}

case "${1:-fast}" in
    fast)
        echo "================================"
        echo "CyIME 测试（fast）"
        echo "================================"
        echo ""
        cmd_fast
        ;;
    full | unit)
        echo "================================"
        echo "CyIME 测试（全量）"
        echo "================================"
        echo ""
        run_full
        ;;
    render)
        echo "================================"
        echo "CyIME 测试（渲染）"
        echo "================================"
        echo ""
        cmd_render
        ;;
    instrumented)
        echo "================================"
        echo "CyIME 仪器测试（需要连接设备或模拟器）"
        echo "================================"
        echo ""
        "${GRADLE[@]}" :app:connectedDebugAndroidTest
        ;;
    coverage)
        echo "================================"
        echo "CyIME 覆盖率报告"
        echo "================================"
        echo ""
        "${GRADLE[@]}" :app:createDebugCoverageReport
        echo "覆盖率报告位置: app/build/reports/coverage/debug/index.html"
        ;;
    all)
        echo "================================"
        echo "CyIME 测试（全量 + 仪器）"
        echo "================================"
        echo ""
        run_full
        "${GRADLE[@]}" :app:connectedDebugAndroidTest
        ;;
    help | -h | --help)
        cmd_help
        exit 0
        ;;
    *)
        echo "未知档位：$1"
        echo ""
        cmd_help
        exit 1
        ;;
esac

echo ""
echo "测试完成"
