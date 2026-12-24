# 打字性能：测量、经验、记录

输入法卡顿不是猜出来的，也不能靠猜修。这个目录收三样东西：怎么量、量出来学到什么、当时一步步怎么查的。
加一个能直接拿来跑的工具链。

## 三份文档的分工

| 文档 | 装什么 | 什么时候看 |
| --- | --- | --- |
| [measurement.md](measurement.md) | 探针、开关、工具、口径、对照设计、读数陷阱 | 动手量之前 |
| [lessons.md](lessons.md) | 从这条线里总结出的判断，每条带出处 | 遇到同类卡顿先扫一遍 |
| [typing-latency-log.md](typing-latency-log.md) | 2026-12-05 起的时间线：每轮测到什么、改了什么、结论怎么变的 | 想知道某个数从哪来、某个改动为什么那么做 |
| [history/optimization-plan-20261205.md](history/optimization-plan-20261205.md) | 当年的优化计划，以及它后来的结局 | 好奇「为什么没按计划走」 |

**顺序建议**：先看 lessons.md 那十来条，再按 measurement.md 的量法取一轮自己的数，需要细节时回记录里查。

## 工具链

脚本在 `tools/perf/`，四个文件各管一段，可以拆开用。

| 脚本 | 干什么 |
| --- | --- |
| `key_map.py` | 从一张键盘截图里量出每个键的中心坐标，写出 `taps.json`；`--layout 26\|14` 切布局 |
| `make_taps.ps1` | 按 `taps.json` 生成连打的注入脚本，可指定按住时长与按键间隔 |
| `key_latency.py` | 读探针日志，按分段出中位、P90、最大，并按总时长分快慢两档 |
| `faults.py` | 读缺页与按住时长，用来判断是否卡在内存换页上 |
| `engine_by_length.py` | 按输入串长分组看引擎耗时，用来分辨「固定开销」与「整串重算」 |
| `hold_sweep.py` | 几档按住时长的日志并排比，看预输入在不同节奏下的收益 |
| `compare_ime.py` | 在同一台设备上按 word / long / first 三个场景对比 CF 与 CJ，monkey 注入并抓探针日志 |
| `compare_analyze.py` | 解析对比原始日志，写逐键样本与统计 |
| `compare_report.py` | 把对比统计写成 Markdown 表格 |

CF 与 CJ 的端到端对比数据与本轮结论见 [cf-vs-cj-20261224.md](cf-vs-cj-20261224.md)，那篇文末写了复测命令。

最短的一次测量，从零开始共用六步：

```
# 1 键位（换布局或换机型才需要重来；14 键用 --layout 14）
adb exec-out screencap -p > shot.png
python tools/perf/key_map.py shot.png --layout 26 --json tools/perf/taps.json

# 2 注入脚本
pwsh -File tools/perf/make_taps.ps1 -Hold 60 -Gap 0.1 -Out "$env:TEMP\taps.sh"
adb push "$env:TEMP\taps.sh" /sdcard/taps.sh

# 3 开探针，注意必须在进输入框之前设
adb shell setprop log.tag.CyIMELatency DEBUG

# 4 进一个输入框，把键盘叫出来，然后
adb logcat -c; adb shell sh /sdcard/taps.sh; adb logcat -d -s CyIMELatency:D > run.log

# 5 读结果
python tools/perf/key_latency.py run.log
python tools/perf/faults.py run.log
python tools/perf/engine_by_length.py run.log      # 串长与引擎耗时的关系
python tools/perf/hold_sweep.py run10.log run60.log # 几档按住并排比

# 6 收工（设回 INFO 等于关掉，重启也能清）
adb shell setprop log.tag.CyIMELatency INFO
```

## 数据放在哪

原始日志不进版本库，留在本地 `.hana/perf/` 里，量级几十到几百 KB 一份，滚动积累没有意义。
仓库里只留结论：表格、口径、结论成立的条件。要复现就按上表重跑，坐标由截图现量。

`tools/perf/taps.json` 是 1440×3200、600dpi 那台机器上 26 键中文布局的坐标，`taps14.json` 是同机 14 键的，
`taps_cj.json` 是同机 CJ 26 键的；留着让脚本开箱能跑。换机型或换布局要重量，量完覆盖对应的那份。

## 相关但不在这

探针源码在 `app/src/probe/java/.../perf/`，空实现在 `app/src/noprobe/java/`，
两份必须同时改，默认编译的是空实现，量性能时显式传 `-Pcyime.perfProbe=true` 才编入探针。构建命令与寄存器上限写在仓库根的 `AGENTS.md` 里，这里不重复。
