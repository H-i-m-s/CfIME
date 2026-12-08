<#
.SYNOPSIS
  生成在手机上连打的注入脚本，供按键延迟探针取数。

.DESCRIPTION
  按键坐标来自 key_map.py 从截图量出来的 taps.json（同目录）。每一下是一次按下再抬起，
  抬手时长由 -Hold 控制：给了就按住这么久（swipe 原地不动），不给就是按下即抬手（tap）。

  注意：写成 LF 换行。CR 会让手机上的 sleep 报 "Unknown suffix"。

.EXAMPLE
  pwsh -File make_taps.ps1 -Hold 60 -Gap 0.1 -Out "$env:TEMP\taps.sh"
  adb push $env:TEMP\taps.sh /sdcard/taps.sh
  adb shell sh /sdcard/taps.sh
#>
param(
  [int]    $Hold = 60,
  [double] $Gap = 0.1,
  [int]    $Repeat = 3,
  [string] $Sentence = 'wo men jin tian zai ce shi shu ru fa de xing neng kan kan you mei you jin bu',
  [string] $Map = (Join-Path $PSScriptRoot 'taps.json'),
  [string] $Out = (Join-Path $env:TEMP 'taps.sh'),
  # 默认把空格当分隔符拿掉；打开后空格按一次空格键（上屏第一个候选，串长不积累）
  [switch] $CommitWithSpace
)

$keys = Get-Content $Map -Raw | ConvertFrom-Json -AsHashtable
$letters = if ($CommitWithSpace) { "$Sentence " } else { ($Sentence -replace ' ', '') + ' ' }

$lines = [System.Collections.Generic.List[string]]::new()
$lines.Add('#!/system/bin/sh')
$missing = @()
foreach ($ch in ($letters * $Repeat).ToCharArray()) {
  $k = [string]$ch
  if (-not $keys.ContainsKey($k)) { $missing += $k; continue }
  $p = $keys[$k]
  $press = if ($Hold -gt 0) {
    "input swipe $($p[0]) $($p[1]) $($p[0]) $($p[1]) $Hold"
  } else {
    "input tap $($p[0]) $($p[1])"
  }
  $line = if ($Gap -gt 0) { "$press; sleep $Gap" } else { $press }
  $lines.Add($line)
}

[System.IO.File]::WriteAllText($Out, ($lines -join "`n") + "`n", [System.Text.UTF8Encoding]::new($false))
"按键 $($lines.Count - 1) 下，按住 $Hold 毫秒，间隔 $Gap 秒，写出 $Out"
if ($missing) { "这些字符没有坐标，已跳过：$($missing -join ' ')" }
