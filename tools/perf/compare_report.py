"""从 <out>/summary.csv、stages.csv、length_buckets.csv 生成对比用的 Markdown 表格。
输出到 <out>/对比表格.md（可用 --dest 改写路径）。

用法（在仓库根目录；不传 --out 时取 .hana/perf/ 下最新的 compare-* 目录）：
  conda run -n Agent python tools/perf/compare_report.py --out .hana/perf/cf-vs-cj-20261224
"""
import argparse
import csv
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
REPO = TOOLS.parents[1]
PERF_ROOT = REPO / ".hana" / "perf"
DATA = None
OUT = None

LABEL = {"word": "逐词上屏", "long": "连续长串", "first": "开键盘后首键", "steady": "稳态按键合计"}


def latest_out():
    candidates = [p for p in PERF_ROOT.glob("compare-*") if p.is_dir()]
    if not candidates:
        raise SystemExit("没有找到 .hana/perf/compare-*，请用 --out 指定目录")
    return max(candidates, key=lambda p: p.stat().st_mtime)


def read_csv(name):
    with open(DATA / name, encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=None, help="compare_ime.py 的输出目录；默认取最新的 compare-*")
    ap.add_argument("--dest", default=None, help="写出的 Markdown 路径；默认 <out>/对比表格.md")
    args = ap.parse_args()
    global DATA, OUT
    DATA = Path(args.out) if args.out else latest_out()
    OUT = Path(args.dest) if args.dest else DATA / "对比表格.md"
    if not (DATA / "summary.csv").is_file():
        raise SystemExit(f"请先运行 compare_analyze.py；没有找到 {DATA / 'summary.csv'}")

    summary = read_csv("summary.csv")
    stages = read_csv("stages.csv")
    buckets = read_csv("length_buckets.csv")
    index = {(r["scenario"], r["app"], r["metric"]): r for r in summary}

    lines = []
    lines.append("# CF vs CJ 端到端打字延迟对比表")
    lines.append("")
    lines.append("单位：毫秒。主指标为「按下→候选帧」（hold + total）。")
    lines.append("")
    lines.append("## 一、主指标（按下→候选帧）")
    lines.append("")
    lines.append("| 场景 | 输入法 | N | 平均 | P50 | P90 | P95 | P99 | 最大 | >100ms | >200ms |")
    lines.append("|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|")
    for scenario in ("word", "long", "first", "steady"):
        for app in ("cf", "cj"):
            r = index.get((scenario, app, "down_frame_ms"))
            if not r:
                continue
            lines.append(f"| {LABEL[scenario]} | {app.upper()} | {r['n']} | {float(r['mean']):.1f} | "
                         f"{float(r['p50']):.1f} | {float(r['p90']):.1f} | {float(r['p95']):.1f} | "
                         f"{float(r['p99']):.1f} | {float(r['max']):.1f} | {r['over_100ms']} | {r['over_200ms']} |")
    lines.append("")
    lines.append("### CJ 相对 CF 的变化（CJ − CF，正数 = CJ 更慢）")
    lines.append("")
    lines.append("| 场景 | 平均差 | 平均慢 % | P90 差 | P95 差 | P99 差 |")
    lines.append("|---|---:|---:|---:|---:|---:|")
    for scenario in ("word", "long", "first", "steady"):
        cf = index.get((scenario, "cf", "down_frame_ms"))
        cj = index.get((scenario, "cj", "down_frame_ms"))
        if not cf or not cj:
            continue
        cfmean = float(cf["mean"])
        cjmean = float(cj["mean"])
        lines.append(f"| {LABEL[scenario]} | {cjmean - cfmean:+.1f} | "
                     f"{(cjmean - cfmean) / cfmean * 100:+.1f}% | "
                     f"{float(cj['p90']) - float(cf['p90']):+.1f} | "
                     f"{float(cj['p95']) - float(cf['p95']):+.1f} | "
                     f"{float(cj['p99']) - float(cf['p99']):+.1f} |")
    lines.append("")
    lines.append("## 二、原探针口径（抬手→候选帧，total）")
    lines.append("")
    lines.append("| 场景 | 输入法 | N | 平均 | P50 | P90 | P95 | P99 | 最大 |")
    lines.append("|---|---|---:|---:|---:|---:|---:|---:|---:|")
    for scenario in ("word", "long", "first", "steady"):
        for app in ("cf", "cj"):
            r = index.get((scenario, app, "total_ms"))
            if not r:
                continue
            lines.append(f"| {LABEL[scenario]} | {app.upper()} | {r['n']} | {float(r['mean']):.1f} | "
                         f"{float(r['p50']):.1f} | {float(r['p90']):.1f} | {float(r['p95']):.1f} | "
                         f"{float(r['p99']):.1f} | {float(r['max']):.1f} |")
    lines.append("")
    lines.append("## 三、连续长串按输入长度分组（按下→候选帧）")
    lines.append("")
    lines.append("| 输入法 | 串长 | N | 平均 | P90 | P95 | P99 | 最大 |")
    lines.append("|---|---|---:|---:|---:|---:|---:|---:|")
    for b in sorted(buckets, key=lambda x: (x["app"], x["len_bucket"])):
        lines.append(f"| {b['app'].upper()} | {b['len_bucket']} | {b['n']} | {float(b['mean']):.1f} | "
                     f"{float(b['p90']):.1f} | {float(b['p95']):.1f} | {float(b['p99']):.1f} | {float(b['max']):.1f} |")
    lines.append("")
    lines.append("## 四、各阶段平均耗时（毫秒，从抬手事件起算）")
    fields = ["dispatch", "main", "queue", "bg", "engine", "bgcpu", "handoff", "apply",
              "vsyncwait", "recompose", "layoutdraw", "render", "gpu"]
    for scenario in ("word", "long", "first"):
        rows = [r for r in stages if r["scenario"] == scenario]
        if not rows:
            continue
        lines.append("")
        lines.append(f"### {LABEL[scenario]}")
        lines.append("| 输入法 | N | " + " | ".join(fields) + " |")
        lines.append("|---|---:|" + "---:|" * len(fields))
        for r in rows:
            lines.append(f"| {r['app'].upper()} | {r['n']} | " + " | ".join(str(r[f]) for f in fields) + " |")
    lines.append("")
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("wrote", OUT)


if __name__ == "__main__":
    main()
