"""补两样 key_latency.py 没印的：缺页与按住时长，一组日志一起看。"""
import re
import sys

for path in sys.argv[1:]:
    rows = []
    for ln in open(path, encoding="utf-8", errors="ignore"):
        if "majflt=" in ln and "total=" in ln:
            rows.append(dict(re.findall(r"([A-Za-z_]+)=(-?[0-9.]+)", ln)))
    if not rows:
        print(path, "没有记录")
        continue

    def stat(key, scale=1.0):
        vals = sorted(float(r[key]) / scale for r in rows if key in r)
        return f"{vals[len(vals) // 2]:.0f} / {vals[int(len(vals) * .9)]:.0f} / {vals[-1]:.0f}"

    print(f"{path}  n={len(rows)}")
    print(f"  缺页 中位/P90/最大：次缺页 {stat('minflt')}   主缺页 {stat('majflt')}")
    print(f"  按住 {stat('hold', 1000)} ms   引擎 {stat('engine', 1000)} ms")
