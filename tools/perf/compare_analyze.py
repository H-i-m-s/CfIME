"""解析 CyIMELatency 原始日志，生成样本表、统计汇总和 Markdown 表格。

输入：<out>/raw/{cf,cj}_{word,long,first}_NN.log（warmup 文件跳过）
输出：<out>/samples.csv、summary.csv、stages.csv、length_buckets.csv、summary.md

用法（在仓库根目录；不传 --out 时取 .hana/perf/ 下最新的 compare-* 目录）：
  conda run -n Agent python tools/perf/compare_analyze.py --out .hana/perf/cf-vs-cj-20261224

口径：
  total_ms       = total / 1000，探针原本的口径：从触摸事件（本测量为抬手）到本帧提交
  down_frame_ms  = hold / 1000 + total / 1000，按键按下到本帧提交（本报告主指标）
  其余分段字段原样换算为毫秒。
"""
import argparse
import csv
import json
import math
import re
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
REPO = TOOLS.parents[1]
PERF_ROOT = REPO / ".hana" / "perf"
RAW = None  # 在 main 里按 --out 设置
OUT = None

LOG_RE = re.compile(r"CyIMELatency:\s+(.*)$")
FILE_RE = re.compile(r"^(cf|cj)_(word|long|first)_(\d+|warmup)\.log$")
NAME_RE = re.compile(r"([A-Za-z_]+)=([^\s]+)")

NUMERIC = {
    "len", "inflight", "at", "hold", "dispatch", "main", "queue", "bg", "engine", "bgcpu",
    "minflt", "majflt", "handoff", "apply", "vsyncwait", "recompose", "rkbd", "rkey",
    "rcand", "rlift", "layoutdraw", "render", "gpu", "total", "dropped",
}
MS_FIELDS = ["total", "hold", "dispatch", "main", "queue", "bg", "engine", "bgcpu", "handoff",
             "apply", "vsyncwait", "recompose", "layoutdraw", "render", "gpu"]


def pct(sorted_vals, p):
    if not sorted_vals:
        return None
    if len(sorted_vals) == 1:
        return sorted_vals[0]
    k = (len(sorted_vals) - 1) * p / 100.0
    f = math.floor(k)
    c = math.ceil(k)
    if f == c:
        return sorted_vals[f]
    return sorted_vals[f] + (sorted_vals[c] - sorted_vals[f]) * (k - f)


def stats(values):
    values = sorted(v for v in values if v is not None and v >= 0)
    n = len(values)
    if not n:
        return {}
    return {
        "n": n,
        "mean": sum(values) / n,
        "p50": pct(values, 50),
        "p90": pct(values, 90),
        "p95": pct(values, 95),
        "p99": pct(values, 99),
        "max": values[-1],
        "over_100ms": sum(1 for v in values if v > 100),
        "over_200ms": sum(1 for v in values if v > 200),
    }


def parse_file(path):
    app, scenario, tag = path.stem.split("_")
    rows = []
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        m = LOG_RE.search(line)
        if not m:
            continue
        tail = m.group(1)
        fields = dict(NAME_RE.findall(tail))
        if "layout" not in fields or "total" not in fields:
            continue
        row = {"app": app, "scenario": scenario, "source": path.name,
               "layout": fields.get("layout", ""), "trigger": fields.get("trigger", "")}
        for name, value in fields.items():
            if name in NUMERIC:
                try:
                    row[name] = int(float(value))
                except ValueError:
                    pass
        if "total" not in row:
            continue
        rows.append(row)
    return rows


def enrich(rows):
    for r in rows:
        hold = r.get("hold", 0) or 0
        total = r.get("total", 0)
        r["down_frame"] = hold + total
        for f in MS_FIELDS:
            if f in r:
                r[f"ms_{f}"] = r[f] / 1000.0
        r["down_frame_ms"] = (hold + total) / 1000.0
        r["total_ms"] = total / 1000.0
    return rows


def write_samples(rows):
    cols = ["app", "scenario", "source", "layout", "trigger", "len", "at", "inflight", "dropped",
            "ms_hold", "ms_total", "ms_dispatch", "ms_main", "ms_queue", "ms_bg", "ms_engine",
            "ms_bgcpu", "ms_handoff", "ms_apply", "ms_vsyncwait", "ms_recompose",
            "ms_layoutdraw", "ms_render", "ms_gpu", "down_frame_ms", "total_ms"]
    with open(OUT / "samples.csv", "w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=cols, extrasaction="ignore")
        w.writeheader()
        for r in rows:
            w.writerow(r)


SCENARIO_LABEL = {"word": "逐词上屏", "long": "连续长串", "first": "开键盘后首键"}


def summary():
    all_rows = []
    for path in sorted(RAW.glob("*.log")):
        m = FILE_RE.match(path.name)
        if not m:
            continue
        app, scenario, tag = m.groups()
        if tag == "warmup":
            continue
        for r in parse_file(path):
            all_rows.append(r)
    enrich(all_rows)
    write_samples(all_rows)

    groups = {}
    for r in all_rows:
        if r["scenario"] == "word":
            groups.setdefault(("word", r["app"]), []).append(r)
        elif r["scenario"] == "long":
            groups.setdefault(("long", r["app"]), []).append(r)
        elif r["scenario"] == "first":
            groups.setdefault(("first", r["app"]), []).append(r)

    summary_rows = []
    # main metric: down_frame_ms ; also include total_ms
    for (scenario, app), rows in sorted(groups.items()):
        for metric in ("down_frame_ms", "total_ms"):
            s = stats([r.get(metric) for r in rows])
            if not s:
                continue
            summary_rows.append({
                "scenario": scenario, "scenario_label": SCENARIO_LABEL[scenario], "app": app,
                "metric": metric, **{k: (round(v, 3) if isinstance(v, float) else v) for k, v in s.items()}
            })
    # combined steady (word+long)
    comb = {}
    for r in all_rows:
        if r["scenario"] in ("word", "long"):
            comb.setdefault(r["app"], []).append(r)
    for app, rows in sorted(comb.items()):
        s = stats([r.get("down_frame_ms") for r in rows])
        summary_rows.append({
            "scenario": "steady", "scenario_label": "稳态按键合计（逐词+长串）", "app": app,
            "metric": "down_frame_ms", **{k: (round(v, 3) if isinstance(v, float) else v) for k, v in s.items()}
        })

    with open(OUT / "summary.csv", "w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["scenario", "scenario_label", "app", "metric", "n",
                                          "mean", "p50", "p90", "p95", "p99", "max",
                                          "over_100ms", "over_200ms"])
        w.writeheader()
        for row in summary_rows:
            w.writerow(row)

    # length buckets for long scenario
    bucket_rows = []
    for app in ("cf", "cj"):
        rows = [r for r in all_rows if r["scenario"] == "long" and r["app"] == app]
        for label, lo, hi in (("1-4", 1, 4), ("5-9", 5, 9), ("10-19", 10, 19), ("20+", 20, 10 ** 9)):
            sub = [r for r in rows if lo <= r.get("len", 0) <= hi]
            s = stats([r["down_frame_ms"] for r in sub])
            if s:
                bucket_rows.append({"app": app, "len_bucket": label, **s})
    with open(OUT / "length_buckets.csv", "w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["app", "len_bucket", "n", "mean", "p50", "p90", "p95", "p99", "max"],
                           extrasaction="ignore")
        w.writeheader()
        for row in bucket_rows:
            w.writerow({k: (round(v, 3) if isinstance(v, float) else v) for k, v in row.items()})

    # stage averages per scenario/app (all from touch event time; total is touch event to frame)
    stage_rows = []
    stage_fields = ["dispatch", "main", "queue", "bg", "engine", "bgcpu", "handoff", "apply",
                    "vsyncwait", "recompose", "layoutdraw", "render", "gpu"]
    for (scenario, app), rows in sorted(groups.items()):
        entry = {"scenario": scenario, "scenario_label": SCENARIO_LABEL[scenario], "app": app,
                 "n": len(rows)}
        for f in stage_fields:
            vals = [r.get(f"ms_{f}") for r in rows if r.get(f"ms_{f}") is not None and r.get(f"ms_{f}") >= 0]
            entry[f] = round(sum(vals) / len(vals), 3) if vals else ""
        stage_rows.append(entry)
    with open(OUT / "stages.csv", "w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["scenario", "scenario_label", "app", "n"] + stage_fields)
        w.writeheader()
        for row in stage_rows:
            w.writerow(row)

    # summary markdown tables
    md = ["# 统计汇总", "", "单位：毫秒。主指标 = 按下到候选帧（hold + total）；total = 抬手到帧提交。", ""]
    for scenario in ("word", "long", "first", "steady"):
        for metric in ("down_frame_ms", "total_ms"):
            subset = [r for r in summary_rows if r["scenario"] == scenario and r["metric"] == metric]
            if not subset:
                continue
            label = SCENARIO_LABEL.get(scenario, "稳态按键合计（逐词+长串）")
            metric_label = "按下→候选帧" if metric == "down_frame_ms" else "抬手→候选帧"
            md.append(f"## {label} / {metric_label}")
            md.append("| 输入法 | N | 平均 | P50 | P90 | P95 | P99 | 最大 | >100ms | >200ms |")
            md.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|")
            for r in sorted(subset, key=lambda x: x["app"]):
                md.append(f"| {r['app'].upper()} | {r['n']} | {r['mean']:.1f} | {r['p50']:.1f} | {r['p90']:.1f} | {r['p95']:.1f} | {r['p99']:.1f} | {r['max']:.1f} | {r['over_100ms']} | {r['over_200ms']} |")
            md.append("")
    md.append("## 长串按输入长度分组（按下→候选帧，毫秒）")
    md.append("| 输入法 | 串长 | N | 平均 | P50 | P90 | P95 | P99 | 最大 |")
    md.append("|---|---|---:|---:|---:|---:|---:|---:|---:|")
    for b in bucket_rows:
        md.append(f"| {b['app'].upper()} | {b['len_bucket']} | {b['n']} | {b['mean']:.1f} | {b['p50']:.1f} | {b['p90']:.1f} | {b['p95']:.1f} | {b['p99']:.1f} | {b['max']:.1f} |")
    md.append("")
    md.append("## 各阶段平均耗时（毫秒，从触摸事件起算）")
    md.append("| 场景 | 输入法 | " + " | ".join(stage_fields) + " |")
    md.append("|---|---|" + "---:|" * len(stage_fields))
    for row in stage_rows:
        md.append(f"| {row['scenario_label']} | {row['app'].upper()} | " + " | ".join(str(row[f]) for f in stage_fields) + " |")
    (OUT / "summary.md").write_text("\n".join(md) + "\n", encoding="utf-8")

    # console overview
    for r in summary_rows:
        print(f"{r['scenario']:7s} {r['app'].upper()} {r['metric']:13s} n={r['n']} "
              f"mean={r['mean']} p50={r['p50']} p90={r['p90']} p95={r['p95']} p99={r['p99']} max={r['max']}")


def latest_out():
    candidates = [p for p in PERF_ROOT.glob("compare-*") if p.is_dir()]
    if not candidates:
        raise SystemExit("没有找到 .hana/perf/compare-*，请用 --out 指定目录")
    return max(candidates, key=lambda p: p.stat().st_mtime)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=None, help="compare_ime.py 的输出目录；默认取最新的 compare-*")
    args = ap.parse_args()
    global RAW, OUT
    out = Path(args.out) if args.out else latest_out()
    RAW = out / "raw"
    OUT = out
    if not RAW.is_dir():
        raise SystemExit(f"没有找到原始日志目录：{RAW}")
    summary()


if __name__ == "__main__":
    main()
