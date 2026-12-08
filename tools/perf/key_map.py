"""从截图里量出屏幕键盘每个键的中心坐标，可顺带写成按键注入用的映射。

键盘的四行在截图里是四条「亮块行带」：键帽比键缝和底色亮一档。按行带取一条水平扫描线，
把亮过阈值的连续区段当成一个键，取区段中点。

用法：
    python key_map.py <截图> --layout 26|14 只打印，人看
    python key_map.py <截图> --layout 14 --json <路径>  写出 {字母: [x, y]}，给 make_taps.ps1 用

行的分配按本项目两种布局硬编码：26 键是 10/9/7，14 键是 5/5/4（合并键按第一个字母记名）。
第三行两头是宽键（分词/清空或 Shift/退格），不算字母。换布局或换自定义布局要重看。
"""
import json
import sys
from PIL import Image

THRESHOLD = 45
MIN_RUN = 40
# 一行的键数：26 键最少 7 个字母键，14 键一行只 5 个。取 4 是因为要兼容合并键。
MIN_KEYS_IN_ROW = 4

ROW_LETTERS = {
    # 26 键：三行字母 10 / 9 / 7，第三行夹在「分词」与「清空」之间
    "26": ["qwertyuiop", "asdfghjkl", "zxcvbnm"],
    # 14 键：合并键，每个键管两个字母，按第一个字母记名
    "14": ["qw er ty ui op", "as df gh jk l", "zx cv bn m"],
}


LAYOUT_HELP = "26（26 键）或 14（14 键，每键两个字母）"


def bands_of(path):
    img = Image.open(path).convert("L")
    w, h = img.size
    px = img.load()
    found = []
    y = int(h * 0.30)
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
        if len(runs) >= MIN_KEYS_IN_ROW:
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


def key_map(path, layout="26"):
    w, h, bands = bands_of(path)
    if len(bands) < 4:
        raise SystemExit(f"只找到 {len(bands)} 条行带，截图里键盘没完整露出来")
    # 键盘长得一样地贴在屏幕底部：取最后四条，纵使页面上的卡片也被当成行带也不会错位。
    bands = bands[-4:]
    rows = []
    for band in bands[:4]:
        y, runs = band["samples"][len(band["samples"]) // 2]
        rows.append((y, runs))

    rows_letters = ROW_LETTERS[layout]
    mapping = {}
    for i, groups in enumerate(rows_letters):
        runs = rows[i][1]
        if i == 2:
            # 第三行两头是宽键：26 键是「分词」与「清空」，14 键是 Shift 与退格
            runs = runs[1:-1]
        groups = groups.split()
        if len(runs) != len(groups):
            raise SystemExit(f"第 {i + 1} 行识别出 {len(runs)} 个键，期望 {len(groups)} 个")
        for group, (x0, x1) in zip(groups, runs):
            center = [(x0 + x1) // 2, rows[i][0]]
            for ch in group:
                mapping[ch] = center

    space_runs = rows[3][1]
    widest = max(space_runs, key=lambda r: r[1] - r[0])
    mapping[" "] = [(widest[0] + widest[1]) // 2, rows[3][0]]
    return w, h, bands, mapping


def main():
    path = sys.argv[1]
    layout = "26"
    if "--layout" in sys.argv:
        layout = sys.argv[sys.argv.index("--layout") + 1]
        if layout not in ROW_LETTERS:
            raise SystemExit(f"不认识的布局：{layout}，可用 {LAYOUT_HELP}")
    out = sys.argv[sys.argv.index("--json") + 1] if "--json" in sys.argv else None
    w, h, bands, mapping = key_map(path, layout)
    print(f"图 {w}x{h}，取最后 {len(bands)} 条行带，布局 {layout} 键")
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
