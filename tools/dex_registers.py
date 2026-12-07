#!/usr/bin/env python3
"""检查 APK 里各方法的寄存器占用，拦下越过 dex 上限的方法。

一个方法最多只能用 v0-v255 这 256 个寄存器。release 包经 R8 内联合并后方法会膨胀，
越过 255 时编译和打包都不报错，R8 仍会写出指令，直到运行到那段代码才在字节码校验
那里崩掉。所以出包之后要量一遍：按 dex 的二进制格式直接读每个方法的 code_item，
其中 registers_size 就是该方法的寄存器数，不需要反汇编文本，也不占用大内存。

    python tools/dex_registers.py app/build/outputs/apk/release/CfIME-1.16.8-arm64-v8a.apk
    python tools/dex_registers.py x.apk --threshold 256 --top 5

退出码：0 全部低于阈值；1 有方法达到或超过阈值；2 参数或文件有问题。
"""
from __future__ import annotations

import argparse
import contextlib
from pathlib import Path
import re
import struct
import sys
import time
import zipfile

DEFAULT_THRESHOLD = 240
DEFAULT_TOP = 20
DEX_MAGIC = b"dex\n"
DEX_ENTRY = re.compile(r"classes\d*\.dex")


def uleb128(data: bytes, offset: int) -> tuple[int, int]:
    """读一个 uleb128 编码的整数（最多 5 字节），返回（值，下一个字节的偏移）。"""
    value = 0
    shift = 0
    while True:
        byte = data[offset]
        offset += 1
        value |= (byte & 0x7F) << shift
        if byte < 0x80:
            return value, offset
        shift += 7


class Dex:
    """一个 dex 文件。只读字符串表、类型表、方法表与类定义，用来取方法名和寄存器数。"""

    def __init__(self, name: str, data: bytes):
        self.name = name
        self.data = data
        if data[:4] != DEX_MAGIC:
            raise ValueError(f"{name} 的头部不是 dex 格式")
        self.string_ids_off = struct.unpack_from("<I", data, 0x3C)[0]
        self.type_ids_off = struct.unpack_from("<I", data, 0x44)[0]
        self.method_ids_off = struct.unpack_from("<I", data, 0x5C)[0]
        self.class_defs_size = struct.unpack_from("<I", data, 0x60)[0]
        self.class_defs_off = struct.unpack_from("<I", data, 0x64)[0]
        self._strings: dict[int, str] = {}

    def string(self, index: int) -> str:
        """按字符串索引取文本，同一索引只解一次。"""
        text = self._strings.get(index)
        if text is None:
            offset = struct.unpack_from("<I", self.data, self.string_ids_off + index * 4)[0]
            _, offset = uleb128(self.data, offset)  # 长度以 UTF-16 码元计，后面还有 0 结尾
            end = self.data.index(b"\x00", offset)
            # dex 用的是 modified UTF-8：NUL 写成 C0 80，代用对编码成三个字节。
            raw = self.data[offset:end].replace(b"\xc0\x80", b"\x00")
            text = raw.decode("utf-8", "replace")
            self._strings[index] = text
        return text

    def type_name(self, type_index: int) -> str:
        """类型表里的索引换成类名，如 com.foo.Bar。"""
        string_index = struct.unpack_from("<I", self.data, self.type_ids_off + type_index * 4)[0]
        return self.string(string_index)

    def method_name(self, method_index: int) -> str:
        """方法表里的索引换成方法名。"""
        name_index = struct.unpack_from("<I", self.data, self.method_ids_off + method_index * 8 + 4)[0]
        return self.string(name_index)

    def methods(self):
        """遍历类定义里的每个方法，产出（寄存器数，类名，方法索引）。

        只取带代码的方法：接口方法和 abstract 方法没有 code_item，也就没有寄存器。
        """
        data = self.data
        unpack = struct.unpack_from
        for i in range(self.class_defs_size):
            base = self.class_defs_off + i * 32
            class_data_off = unpack("<I", data, base + 24)[0]
            if not class_data_off:
                continue
            class_name = self.type_name(unpack("<I", data, base)[0])
            offset = class_data_off
            static_fields, offset = uleb128(data, offset)
            instance_fields, offset = uleb128(data, offset)
            direct_methods, offset = uleb128(data, offset)
            virtual_methods, offset = uleb128(data, offset)
            for _ in range(static_fields + instance_fields):
                _, offset = uleb128(data, offset)  # 字段索引增量
                _, offset = uleb128(data, offset)  # 访问标志
            for count in (direct_methods, virtual_methods):
                method_index = 0
                for _ in range(count):
                    diff, offset = uleb128(data, offset)
                    method_index += diff
                    _, offset = uleb128(data, offset)  # 访问标志
                    code_off, offset = uleb128(data, offset)
                    if code_off:
                        # code_item 的头两个字节就是 registers_size（uint16）。
                        yield unpack("<H", data, code_off)[0], class_name, method_index


def dex_entries(names: list[str]) -> list[str]:
    """按 classes.dex、classes2.dex、classes3.dex… 的顺序排好，便于对照。"""
    def order(name: str) -> tuple[int, str]:
        digits = re.sub(r"\D", "", name)
        return (int(digits) if digits else 1, name)
    return sorted((n for n in names if DEX_ENTRY.fullmatch(n)), key=order)


def scan(apk: Path, threshold: int, top: int) -> int:
    started = time.perf_counter()
    if not apk.is_file():
        print(f"找不到文件：{apk}", file=sys.stderr)
        return 2
    if not zipfile.is_zipfile(apk):
        print(f"不是有效的 APK（zip）文件：{apk}", file=sys.stderr)
        return 2
    print(f"检查 {apk.name}（{apk.stat().st_size / 1024 / 1024:.1f} MB），阈值 {threshold} 个寄存器")
    found: list[tuple[int, Dex, str, int]] = []
    with zipfile.ZipFile(apk) as archive:
        entries = dex_entries(archive.namelist())
        if not entries:
            print("这个 APK 里没有 classes*.dex", file=sys.stderr)
            return 2
        for entry in entries:
            info = archive.getinfo(entry)
            dex = Dex(entry, archive.read(entry))
            count = 0
            for registers, class_name, method_index in dex.methods():
                found.append((registers, dex, class_name, method_index))
                count += 1
            print(f"  {entry}  {info.file_size / 1024 / 1024:.1f} MB  方法 {count} 个")

    found.sort(key=lambda item: item[0], reverse=True)
    violations = [item for item in found if item[0] >= threshold]

    def describe(registers: int, dex: Dex, class_name: str, method_index: int) -> str:
        return f"  {registers:>4}  {class_name}.{dex.method_name(method_index)}  [{dex.name}]"

    print()
    shown = min(top, len(found))
    print(f"寄存器占用最高的 {shown} 个方法：")
    for registers, dex, class_name, method_index in found[:shown]:
        print(describe(registers, dex, class_name, method_index))

    print()
    if violations:
        print(f"违规：{len(violations)} 个方法的寄存器数达到或超过 {threshold}，"
            "运行到这些方法时字节码校验会失败，进程直接退出。")
        for registers, dex, class_name, method_index in violations:
            print(describe(registers, dex, class_name, method_index))
        print(f"\n共 {len(found)} 个方法，用时 {time.perf_counter() - started:.1f} 秒。结论：不通过。")
        return 1
    print(f"没有方法达到 {threshold} 个寄存器，最高 {found[0][0] if found else 0} 个。"
        f"共 {len(found)} 个方法，用时 {time.perf_counter() - started:.1f} 秒。结论：通过。")
    return 0


def main(argv=None) -> int:
    for stream in (sys.stdout, sys.stderr):
        with contextlib.suppress(AttributeError):
            stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="检查 APK 内各 dex 方法的寄存器占用，超过阈值即报错。")
    parser.add_argument("apk", type=Path, help="要检查的 APK 文件")
    parser.add_argument("-t", "--threshold", type=int, default=DEFAULT_THRESHOLD,
                        help=f"寄存器阈值，达到或超过即算违规（默认 {DEFAULT_THRESHOLD}）")
    parser.add_argument("-n", "--top", type=int, default=DEFAULT_TOP,
                        help=f"列出占用最高的前几项（默认 {DEFAULT_TOP}）")
    a = parser.parse_args(argv)
    if a.threshold < 1 or a.top < 1:
        print("阈值和列数都要是正整数。", file=sys.stderr)
        return 2
    try:
        return scan(a.apk, a.threshold, a.top)
    except (OSError, ValueError, struct.error, zipfile.BadZipFile) as exc:
        print(f"检查失败：{exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
