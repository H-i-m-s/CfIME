"""把几档按住时长的日志并排看：每档的总计、引擎、排队、重装。

用法：python hold_sweep.py 日志1 日志2 ...
文件名里的 hold= 值或 holdNN 会被拿来当档位标题。
"""
import re
import sys


def load(path):
    rows = []
    for ln in open(path, encoding="utf-8", errors="ignore"):
        if "total=" not in ln:
            continue
        rows.append({k: float(v) for k, v in re.findall(r"([A-Za-z_]+)=(-?[0-9.]+)", ln)
                     if k in ("total", "engine", "queue", "bg", "recompose", "hold")})
    return rows


def med(vals):
    v = sorted(vals)
    return v[len(v) // 2] if v else float("nan")


def q(vals, p):
    v = sorted(vals)
    return v[min(len(v) - 1, int(len(v) * p))] if v else float("nan")


print(f"{'档位':<8}{'笔数':>5}{'按住':>8}{'引擎':>8}{'排队':>8}{'重组':>8}{'总计中位':>10}{'总计P90':>10}")
for path in sys.argv[1:]:
    rows = load(path)
    if not rows:
        print(f"{path} 无记录")
        continue
    m = re.search(r"hold(\d+)", path)
    label = f"{m.group(1)}ms" if m else path
    print(f"{label:<8}{len(rows):>5}"
          f"{med([r.get('hold', 0) for r in rows]) / 1000:>8.0f}"
          f"{med([r['engine'] / 1000 for r in rows if 'engine' in r]):>8.1f}"
          f"{med([r['queue'] / 1000 for r in rows if 'queue' in r]):>8.1f}"
          f"{med([r['recompose'] / 1000 for r in rows if 'recompose' in r]):>8.1f}"
          f"{med([r['total'] / 1000 for r in rows]):>10.1f}"
          f"{q([r['total'] / 1000 for r in rows], .9):>10.1f}")
