"""读一次按键延迟探针的日志，按分段出中位/P90/最大，供和前一轮的账对比。

用法：conda run -n Agent python .hana/perf/key_latency.py <logcat 文本> [--since 键序号]

日志来源：
    adb shell setprop log.tag.CyIMELatency DEBUG    # 设完重进一次输入框
    adb logcat -c
    ...打字...
    adb logcat -d > x.log

段名与记录里那张表对应：
    dispatch 事件分发 / main 主线程收下 / queue 排队 / bg 后台计算（含 engine）
    engine 引擎 / recompose 重组 / layoutdraw 布局绘制 / render 渲染提交 / gpu 显卡
    vsyncwait 等垂直同步 / total 总计
"""
import re
import sys

FIELDS = ["layout", "len", "inflight", "trigger", "at", "hold", "dispatch", "main", "queue", "bg",
          "engine", "bgcpu", "minflt", "majflt", "handoff", "apply", "vsyncwait", "recompose",
          "rkbd", "rkey", "rcand", "rlift", "layoutdraw", "render", "gpu", "total", "dropped"]

SHOWN = [("dispatch", "事件分发"), ("main", "主线程收下"), ("queue", "排队"), ("bg", "后台计算"),
         ("engine", "· 其中引擎"), ("handoff", "交回主线程"), ("apply", "写候选状态"),
         ("vsyncwait", "等垂直同步"), ("recompose", "重组"), ("layoutdraw", "布局绘制"),
         ("render", "渲染提交"), ("gpu", "显卡"), ("total", "总计")]

us = re.compile(r"([A-Za-z_]+)=([^\s]+)")


def parse(path):
    rows = []
    for line in open(path, encoding="utf-8", errors="ignore"):
        if "layout=" not in line or "total=" not in line:
            continue
        pairs = dict(us.findall(line))
        row = {}
        for f in FIELDS:
            if f in pairs:
                try:
                    row[f] = float(pairs[f])
                except ValueError:
                    row[f] = pairs[f]
        if isinstance(row.get("total"), float):
            rows.append(row)
    return rows


def text_field(rows, name, default="-"):
    vals = sorted({str(r.get(name)) for r in rows if name in r})
    return ",".join(vals) if vals else default


def q(sorted_vals, p):
    return sorted_vals[min(len(sorted_vals) - 1, int(len(sorted_vals) * p))]


def main():
    path = sys.argv[1]
    rows = parse(path)
    if not rows:
        print("没读到按键记录。检查开关是否在进输入框前设好、日志是否抓到了。")
        return
    print(f"按键 {len(rows)} 次；布局={text_field(rows, 'layout')} "
          f"触发={text_field(rows, 'trigger')}")
    print(f"\n{'分段':<14}{'中位':>9}{'P90':>9}{'最大':>9}    单位毫秒")
    for key, name in SHOWN:
        vals = sorted(r[key] / 1000 for r in rows if key in r and r[key] >= 0)
        if not vals:
            continue
        print(f"{name:<14}{vals[len(vals)//2]:>9.1f}{q(vals, .9):>9.1f}{vals[-1]:>9.1f}")
    totals = sorted(r["total"] / 1000 for r in rows)
    n = len(totals)
    print(f"\n总计：中位 {totals[n//2]:.1f}  P90 {q(totals, .9):.1f}  最大 {totals[-1]:.1f}  单位毫秒")
    low = [r for r in rows if r["total"] / 1000 <= totals[n//3]]
    high = [r for r in rows if r["total"] / 1000 >= q(totals, .67)]
    for label, group in (("最快三分之一", low), ("最慢三分之一", high)):
        if not group:
            continue
        parts = []
        for key, name in (("engine", "引擎"), ("recompose", "重组"), ("render", "渲染"),
                          ("vsyncwait", "等帧"), ("bg", "后台")):
            vals = [r[key] / 1000 for r in group if key in r and r[key] >= 0]
            if vals:
                parts.append(f"{name} {sum(vals)/len(vals):.1f}")
        avg = sum(r["total"] for r in group) / len(group) / 1000
        print(f"{label}（{len(group)} 次，平均 {avg:.1f}）：" + " · ".join(parts))


if __name__ == "__main__":
    main()
