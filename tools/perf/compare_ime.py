"""CF / CJ 输入法端到端打字延迟测量脚本（只读设备，不改设置）。

测量的三个场景：
  word  : 逐词上屏。输入 6 个拼音词的字母，每个词后按空格提交，按键间隔 100 ms、按住 60 ms。
  long  : 连续长串。输入同一组词的拼音字母，不加空格，不提交，串长逐步增加到 38。
  first : 开键盘后立刻打首键。点设置搜索栏 → 系统报告输入法已显示 → 约 250 ms 后按下首字母。

所有按键都通过 monkey 的原始触摸事件注入（同一进程，时序固定），
读数来自两套输入法共用的 CyIMELatency 日志（log.tag.CyIMELatency=DEBUG）。

用法（在仓库根目录用 conda 的 Agent 环境运行；不传 --out 时写到 .hana/perf/compare-<时间>/）：
  conda run -n Agent python tools/perf/compare_ime.py --ime cf --scenario word --passes 10
  conda run -n Agent python tools/perf/compare_ime.py --ime cj --scenario long --passes 10
  conda run -n Agent python tools/perf/compare_ime.py --ime cf --scenario first --rounds 60
  conda run -n Agent python tools/perf/compare_ime.py --ime cj --scenario first --rounds 60 --out .hana/perf/cf-vs-cj-20261224
"""
import argparse
import json
import re
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
REPO = TOOLS.parents[1]
RAW = None  # 在 main 里按 --out 设置

IME = {
    "cf": "com.sss.cfime/com.kingzcheung.xime.service.XimeInputMethodService",
    "cj": "com.onlyjco.cjime/com.kingzcheung.xime.service.XimeInputMethodService",
}
KM_FILE = {"cf": "taps.json", "cj": "taps_cj.json"}

WORDS = ["women", "jintian", "zaice", "shishi", "shurufa", "xingneng"]
LONG = "".join(WORDS)

SEARCH_BAR = (800, 665)     # 设置首页搜索栏（中文"搜索系统设置项"）的中心
CANCEL = (1285, 255)        # 搜索页右上角"取消"
HOLD_MS = 60
INTERVAL_MS = 100
FIRST_KEY = "w"             # 开键盘后的首键取 w（wo）
FIRST_WAIT_MS = 250         # 系统报告输入法已显示后再等这么久按首键（动画落定、按键可落下）

LINE_RE = re.compile(r"CyIMELatency:\s+layout=\S")


def adb(args, timeout=30, check=False):
    r = subprocess.run(["adb"] + args, capture_output=True, timeout=timeout)
    if check and r.returncode != 0:
        raise RuntimeError(f"adb {args}: {r.returncode} {r.stderr.decode('utf-8', 'ignore')}")
    return r


def sh(*args, timeout=30):
    r = adb(["shell"] + [str(a) for a in args], timeout=timeout)
    return r.stdout.decode("utf-8", "ignore").strip()


def tap(x, y):
    adb(["shell", "input", "tap", str(x), str(y)])


def swipe(x, y, hold_ms):
    adb(["shell", "input", "swipe", str(x), str(y), str(x), str(y), str(hold_ms)])


def ime_shown():
    return "mInputShown=true" in sh("dumpsys", "input_method")


def wait_ime_shown(timeout=4.0, poll=0.025):
    """等系统报告输入法已显示，返回从开始轮询到检测到的秒数；超时返回 None。"""
    t0 = time.time()
    while time.time() - t0 < timeout:
        if ime_shown():
            return time.time() - t0
        time.sleep(poll)
    return None


def wait_ime_hidden(timeout=3.0, poll=0.03):
    t0 = time.time()
    while time.time() - t0 < timeout:
        if not ime_shown():
            return True
        time.sleep(poll)
    return False


def logcat_lines():
    out = adb(["logcat", "-d", "-s", "CyIMELatency:D"]).stdout.decode("utf-8", "ignore")
    return [ln for ln in out.splitlines() if LINE_RE.search(ln)]


def clear_logcat():
    adb(["logcat", "-c"])


def reset_to_root():
    """关掉搜索页回到设置首页；键盘应隐藏。"""
    if ime_shown():
        tap(*CANCEL)
        time.sleep(0.05)
        if not wait_ime_hidden(timeout=1.2):
            # 取消没生效时退一次
            adb(["shell", "input", "keyevent", "KEYCODE_BACK"])
            time.sleep(0.4)
    # 确保在设置首页（若上一轮没有搜索页，tapping 取消区域无副作用）
    time.sleep(0.25)


def fresh_settings_root():
    sh("am", "force-stop", "com.android.settings")
    time.sleep(0.3)
    sh("am", "start", "-a", "android.settings.SETTINGS")
    time.sleep(3.5)
    # 若还残留键盘就收掉
    if ime_shown():
        adb(["shell", "input", "keyevent", "KEYCODE_BACK"])
        time.sleep(0.4)


def open_search(wait_after=0.5, timeout=4.0):
    """点设置首页搜索栏，等键盘显示，再多等 wait_after 秒。返回 (到检测的秒, 总秒)。

    刚启动的设置首页有时还没响应第一次点击，没反应就再点一次。
    """
    for attempt in range(3):
        t0 = time.time()
        tap(*SEARCH_BAR)
        shown = wait_ime_shown(timeout=timeout)
        if shown is not None:
            time.sleep(wait_after)
            return shown, time.time() - t0
        time.sleep(0.5)
    raise RuntimeError("keyboard did not show")


def monkey_script(keys, km, hold=HOLD_MS, interval=INTERVAL_MS):
    events = []
    now = 1000
    for k in keys:
        if k not in km:
            raise KeyError(f"key {k!r} not in keymap")
        x, y = km[k]
        events += [
            f"DispatchPointer({now},{now},0,{x},{y},1.0,0.05,0,1.0,1.0,0,0)",
            f"UserWait({hold})",
            f"DispatchPointer({now},{now + hold},1,{x},{y},1.0,0.05,0,1.0,1.0,0,0)",
            f"UserWait({interval - hold})",
        ]
        now += interval
    return "type= raw events\ncount= {}\nspeed= 1.0\nstart data >>\n{}\n".format(
        len(events), "\n".join(events))


def inject(keys, km, tag):
    path = RAW / f"monkey_{tag}.txt"
    path.write_text(monkey_script(keys, km), encoding="utf-8", newline="\n")
    adb(["push", str(path), "/data/local/tmp/cf_cj_perf_monkey.txt"])
    r = adb(["shell", "monkey", "-f", "/data/local/tmp/cf_cj_perf_monkey.txt", "1"])
    return r


def run_pass(ime, scenario, pass_no, keys, km, raw_name, expect=None):
    for attempt in range(2):
        reset_to_root()
        open_search(wait_after=0.5)
        clear_logcat()
        inject(keys, km, f"{ime}_{scenario}_{pass_no}")
        # 等最后一条按键日志落盘
        time.sleep(0.55)
        lines = [ln for ln in logcat_lines() if "len=" in ln]
        if expect is None or len(lines) == expect:
            break
        print(f"   retry ({attempt + 1}): got {len(lines)} / {expect}", flush=True)
    (RAW / raw_name).write_text("\n".join(lines) + "\n", encoding="utf-8")
    return lines


def scenario_word(ime, km, passes, warmup=1):
    seq = []
    for w in WORDS:
        seq += list(w) + [" "]
    expect = sum(1 for k in seq if k != " ")
    for p in range(-warmup, passes):
        lines = run_pass(ime, "word", p + 1, seq, km,
                         f"{ime}_word_{p + 1:02d}.log" if p >= 0 else f"{ime}_word_warmup.log",
                         expect=expect)
        got = len(lines)
        print(f"[{ime}] word pass {p + 1}/{passes}: expected {expect} letter rows, got {got}")
        if got != expect:
            print("   WARN count mismatch", flush=True)


def scenario_long(ime, km, passes, warmup=1):
    seq = list(LONG)
    expect = len(seq)
    for p in range(-warmup, passes):
        lines = run_pass(ime, "long", p + 1, seq, km,
                         f"{ime}_long_{p + 1:02d}.log" if p >= 0 else f"{ime}_long_warmup.log",
                         expect=expect)
        got = len(lines)
        print(f"[{ime}] long pass {p + 1}/{passes}: expected {expect} rows, got {got}")
        if got != expect:
            print("   WARN count mismatch", flush=True)


def scenario_first(ime, km, rounds, warmup=1):
    x, y = km[FIRST_KEY]
    meta = []
    for p in range(-warmup, rounds):
        name = f"{ime}_first_{p + 1:02d}.log" if p >= 0 else f"{ime}_first_warmup.log"
        lines = []
        shown = None
        attempts = 0
        for attempt in range(3):
            attempts = attempt + 1
            reset_to_root()
            clear_logcat()
            t0 = time.time()
            tap(*SEARCH_BAR)
            shown = wait_ime_shown(timeout=4.0)
            if shown is None:
                print(f"[{ime}] first round {p + 1}: keyboard not shown, retry")
                continue
            time.sleep(FIRST_WAIT_MS / 1000.0)
            swipe(x, y, HOLD_MS)
            time.sleep(0.55)
            lines = [ln for ln in logcat_lines() if "len=" in ln]
            if len(lines) == 1:
                break
            print(f"[{ime}] first round {p + 1}: got {len(lines)} rows, retry ({attempts})")
        (RAW / name).write_text("\n".join(lines) + "\n", encoding="utf-8")
        meta.append({
            "round": p + 1, "warmup": p < 0, "raw": name, "attempts": attempts,
            "shown_detect_s": round(shown or -1, 3),
            "rows": len(lines),
        })
        print(f"[{ime}] first round {p + 1}/{rounds}: shown after {shown or -1:.2f}s, rows={len(lines)}, attempts={attempts}")
        if len(lines) != 1:
            print("   WARN expected 1 row", flush=True)
    (RAW / f"{ime}_first_meta.json").write_text(json.dumps(meta, ensure_ascii=False, indent=1), encoding="utf-8")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--ime", choices=["cf", "cj"], required=True)
    ap.add_argument("--scenario", choices=["word", "long", "first"], required=True)
    ap.add_argument("--passes", type=int, default=10)
    ap.add_argument("--rounds", type=int, default=60)
    ap.add_argument("--warmup", type=int, default=1)
    ap.add_argument("--out", default=None,
                    help="输出目录；默认 .hana/perf/compare-<时间>/")
    args = ap.parse_args()

    global RAW
    out = Path(args.out) if args.out else REPO / ".hana" / "perf" / ("compare-" + datetime.now().strftime("%Y%m%d-%H%M%S"))
    RAW = out / "raw"
    RAW.mkdir(parents=True, exist_ok=True)
    print(f"out: {out}")
    km = json.loads((TOOLS / KM_FILE[args.ime]).read_text(encoding="utf-8"))

    sh("ime", "set", IME[args.ime])
    time.sleep(0.5)
    sh("setprop", "log.tag.CyIMELatency", "DEBUG")
    fresh_settings_root()

    if args.scenario == "word":
        scenario_word(args.ime, km, args.passes, args.warmup)
    elif args.scenario == "long":
        scenario_long(args.ime, km, args.passes, args.warmup)
    else:
        scenario_first(args.ime, km, args.rounds, args.warmup)


if __name__ == "__main__":
    main()
