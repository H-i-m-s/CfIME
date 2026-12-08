"""看引擎耗时随输入长度的变化：区分「每次按键固定开销」与「随串长增长的开销」。"""
import re
import sys
from collections import defaultdict

path = sys.argv[1]
rows = []
for ln in open(path, encoding="utf-8", errors="ignore"):
    if "engine=" not in ln or "len=" not in ln:
        continue
    d = dict(re.findall(r"([A-Za-z_]+)=(-?[0-9.]+)", ln))
    rows.append((int(float(d["len"])), float(d["engine"]) / 1000, float(d.get("total", 0)) / 1000))

by_len = defaultdict(list)
for n, eng, tot in rows:
    by_len[n].append((eng, tot))

print(f"{path}  {len(rows)} 笔")
print(f"{'串长':>4}{'笔数':>6}{'引擎中位':>9}{'引擎P90':>9}{'总计中位':>9}")


def q(v, p):
    return v[min(len(v) - 1, int(len(v) * p))]


for n in sorted(by_len):
    eng = sorted(e for e, _ in by_len[n])
    tot = sorted(t for _, t in by_len[n])
    print(f"{n:>4}{len(eng):>6}{eng[len(eng) // 2]:>9.1f}{q(eng, .9):>9.1f}{tot[len(tot) // 2]:>9.1f}")
