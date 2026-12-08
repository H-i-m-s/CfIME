"""从截图里量出屏幕键盘每个键的中心坐标，可顺带写成按键注入用的映射。

键盘的四行在截图里是四条「亮块行带」：键帽比键缝和底色亮一档。按行带取一条水平扫描线，
把亮过阈值的连续区段当成一个键，取区段中点。

用法：
    python key_map.py <截图>             只打印，人看
    python key_map.py <截图> --json <路径>  写出 {字母: [x, y]}，给 make_taps.ps1 用

行的分配按本项目的 26 键中文布局硬编码：第一行 10 键、第二行 9 键、第三行夹在
「分词」和「清空」之间 7 键、最下一行取中间那个宽键当空格。换布局要重看。
"""
import json
import sys
from PIL import Image

THRESHOLD = 45
MIN_RUN = 40

ROW_LETTERS = [
    "qwertyuiop",
    "asdfghjkl",
    "zxcvbnm",
]


def bands_of(path):
    img = Image.open(path).convert("L")
    w, h = img.size
    px = img.load()
    found = []
    y = int(h * 0.58)
    while y < h:
        runs, start = [], None
        for x in range(w):
            bright = px[x, y] > THRESHOLD
            if bright and start is None:
                start = x
            elif not bright and start is not None:
                if x - start > MIN_RUN:
                    runs.append((start, x - 1))
                start = None
        if start is not None and w - start > MIN_RUN:
            runs.append((start, w - 1))
        if len(runs) >= 7:
            found.append((y, runs))
        y += 2

    bands = []
    for y, runs in found:
        if bands and y - bands[-1]["bottom"] <= 4:
            bands[-1]["bottom"] = y
            bands[-1]["samples"].append((y, runs))
        else:
            bands.append({"top": y, "bottom": y, "samples": [(y, runs)]})
    return w, h, bands


def key_map(path):
    w, h, bands = bands_of(path)
    if len(bands) < 4:
        raise SystemExit(f"只找到 {len(bands)} 条行带，截图里键盘没完整露出来")
    rows = []
    for band in bands[:4]:
        y, runs = band["samples"][len(band["samples"]) // 2]
        rows.append((y, runs))

    mapping = {}
    for i, letters in enumerate(ROW_LETTERS):
        runs = rows[i][1]
        if i == 2:
            # 「分词」「清空」两个宽键夹着字母，取中间七段
            runs = runs[1:-1]
        if len(runs) != len(letters):
            raise SystemExit(f"第 {i + 1} 行识别出 {len(runs)} 个键，期望 {len(letters)} 个")
        for ch, (x0, x1) in zip(letters, runs):
            mapping[ch] = [(x0 + x1) // 2, rows[i][0]]

    space_runs = rows[3][1]
    widest = max(space_runs, key=lambda r: r[1] - r[0])
    mapping[" "] = [(widest[0] + widest[1]) // 2, rows[3][0]]
    return w, h, bands, mapping


def main():
    path = sys.argv[1]
    out = sys.argv[sys.argv.index("--json") + 1] if "--json" in sys.argv else None
    w, h, bands, mapping = key_map(path)
    print(f"图 {w}x{h}，{len(bands)} 条行带")
    ys = sorted({p[1] for p in mapping.values()})
    for i, y in enumerate(ys):
        keys = [f"{ch}({mapping[ch][0]})" for ch in sorted(mapping, key=lambda c: mapping[c][0])
                if mapping[ch][1] == y]
        print(f"  第 {i + 1} 行 y={y}：{' '.join(keys)}")
    if out:
        with open(out, "w", encoding="utf-8") as f:
            json.dump(mapping, f, ensure_ascii=False, indent=1)
        print(f"已写出 {out}")


if __name__ == "__main__":
    main()
