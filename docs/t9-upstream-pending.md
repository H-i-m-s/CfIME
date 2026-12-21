# 九键待接上游改动

`ui/keyboard/T9KeyboardLayout.kt` 在 1.16.8 合并（`fc4333cdf`）时大部分取了我们那侧，之后又按左中右三列拆过（`d124ff507`）。上游对这个文件共有 **29 个改动块**，目前只接了 `FittedRailText` 的 `slotHeight` 一组（4 块）。剩下 25 块的处置情况如下，供派单用。

总数对得上：**29 = 4 块已接 + 8 块我们已有、不用动 + 12 块可独立成单 + 5 块与今天的拆分重叠**。

12-21 核对：下面「二」里的第 1–7 项均已接上，第 8 项（类注释措词）未改；「三」里第 9 项按本地设计不搬、第 10 项本地已有拆分、第 11 项已接。

## 复现方法

```
git merge-base fc4333cdf^1 fc4333cdf^2      # 合并基
git show fc4333cdf^1:<文件>                  # 我们那侧
git show fc4333cdf^2:<文件>                  # 上游那侧
git diff <合并基> <上游那侧> -- <文件>        # 只看上游改了什么（29 块）
```

再逐块对照当前工作区：上游新增的每一行在现文件里有没有。不要对这个文件跑 `git merge-file`——今天的拆分把 `T9KeyboardContent` 的主体挪进了 `T9LeftColumn` / `T9CenterColumn` / `T9RightColumn`，整文件合并会把拆分冲掉。

## 一、不用再动（12 块：4 块已接，8 块我们已有）

| 上游改动块 | 现状 | 说明 |
| --- | --- | --- |
| 左栏选中语义 `selected`、两行 import | 已有 | 原样在 |
| 左栏高亮改成按「选项」而不是按音节（`highlightedT9Option`） | 已有 | 左栏 `highlightedOption` 那段就是 |
| 左栏选项滚动复位 | 已有（写法不同） | 我们用 `LaunchedEffect(showCandidates, displayItems) { scrollToItem(0) }`；上游是「换 railItems/音节就重建 state」。目的相同，不必替换 |
| `T9MergedEnterKey` 的 `onLongClick` 参数 | 已有 | |
| 删除抽成 `t9Delete`（2 块） | 已有且更全 | `t9Delete` 在，`handleDelete` 在它前面还多两道闸：笔画退格、编辑面板输入框。上游那版是子集 |
| `FittedRailText` 折行 + 按格子高度缩（4 块） | 已接 | 本轮做的：`railLines`、`slotHeight` 参数、`T9CandidateItem` 两个调用点 |

## 二、可独立成单（8 项，占 17 块里的 12 块）

按「改动面小、不碰拆分」排序，每项都能单独提交。

### 1. 左栏面板不进手柄焦点（1 行）

- 状态：已完成（12-21）——`T9LeftColumn` 左栏面板已是 `keyGapLightSource(GapLightKind.NONE, gamepad = false)`。
- 改什么：`keyGapLightSource(GapLightKind.NONE)` → `keyGapLightSource(GapLightKind.NONE, gamepad = false)`。
- 在哪：左栏那个 `Box` 的修饰符链（当前 `T9LeftColumn` 内，约第 654 行）。
- 为什么：左栏面板不是键，不该被手柄选中。`gamepad` 参数已存在，数字键盘和笔画键盘都在用。
- 与拆分冲突：无。

### 2. 左栏读音改用 `label`（1 行）

- 状态：已完成（12-21）——左栏 `displayItems` 已是 `currentFirstOptions.map { it.label }`。
- 改什么：`currentFirstOptions.map { it.pinyin }` → `currentFirstOptions.map { it.label }`。
- 在哪：左栏 `displayItems`（约第 672 行）。
- 为什么：同一音节有多种切分时 `pinyin` 相同、`label` 不同（`label` 是给左栏看的显示串，`aliases` 用 `/` 拼在后面），左栏才能区分。`highlightedT9Option` 已经在用 `label` 语义。
- 与拆分冲突：无。`SyllableOption.label` 已存在（`rime/T9InputController.kt`）。

### 3. 左栏列表接手柄滚动（1 行）

- 状态：已完成（12-21）——左栏 `LazyColumn` 已加 `.gamepadScrollRegion(railState, horizontal = false)`。
- 改什么：`LazyColumn` 修饰符加 `.gamepadScrollRegion(railState, horizontal = false)`。
- 在哪：同第 2 项那一段的 `LazyColumn`。
- 与拆分冲突：无。`gamepadScrollRegion` 在 `GamepadFocus.kt` 里已有。

### 4. 数字 1 键的分词提交（1 处）

- 状态：已完成（12-21）——中列 1 键已传 `controller.onDigitPressed("1", callbacks.onT9CommitIdleOne)`。
- 改什么：`controller.onDigitPressed("1")` → `controller.onDigitPressed("1", callbacks.onT9CommitIdleOne)`。
- 在哪：中列 1 键的 `onClick`（`T9CenterColumn`）。
- 与拆分冲突：无。回调 `KeyboardCallbacks.onT9CommitIdleOne` 已存在。

### 5. 按键高亮开关（两个函数，4 块）

- 状态：已完成（12-21）——`T9CandidateItem` 与 `ResetKey` 都已拆成 `keyDown` + `isPressed = LocalKeyboardInputPreferences.current.keyHighlightEnabled && keyDown`，`T9CandidateItem` 也加了 `gamepadTarget(GamepadTargetKind.RAIL)`。
- 改什么：`T9CandidateItem` 和 `ResetKey` 里的 `var isPressed` 拆成 `var keyDown` + `val isPressed = LocalKeyboardInputPreferences.current.keyHighlightEnabled && keyDown`，手势里改赋值 `keyDown`；`T9CandidateItem` 再加 `gamepadTarget(GamepadTargetKind.RAIL)`。
- 在哪：这两个函数都在拆分之外，直接改函数体。
- 与拆分冲突：无。注意 `T9CandidateItem` 里同时有第 6 项的调用点改动，可以合并成一单。

### 6. `NineKeyButton` 的 `isTypingKey`（2 处）

- 状态：已完成（12-21）——`NineKeyButton` 已有 `isTypingKey` 参数并转给 `SwipeableKeyButton`，中列数字键传 `isTypingKey = true`。
- 改什么：`NineKeyButton` 加参数 `isTypingKey: Boolean = false` 并转给 `SwipeableKeyButton`；中列数字键调用处传 `isTypingKey = true`。
- 在哪：`NineKeyButton` 定义 + 中列数字键。
- 与拆分冲突：无。`SwipeableKeyButton` 已经有 `isTypingKey`（默认 `letterGroup != null`），只差 `NineKeyButton` 这一层没传。

### 7. 滑动识别带上前文（1 处）

- 状态：已完成（12-21）——`T9KeyboardSwipeOverlay` 已在主线程读 `callbacks.glideLeftContext()`，作为 `left = left` 传给 `GlideLexicon.t9Glide`。
- 改什么：主线程读 `callbacks.glideLeftContext()`，作为 `left` 传给 `GlideLexicon.t9Glide(..., left = left)`。
- 在哪：`T9KeyboardSwipeOverlay` 里那次 `t9Glide` 调用。
- 与拆分冲突：无（这个函数本来就在拆分之外）。回调已存在。

### 8. 类注释措辞（1 行）

- 改什么：顶部注释「按住左下角 !@# 当 Ctrl」→「按住 !@# 当 Ctrl」。
- 与拆分冲突：无。

## 三、与今天的拆分重叠（3 项，5 块）

这几项不能按上游原样贴，要换做法。

### 9. 九键左下格的辅助码键（`T9ModeOrAuxKey`，2 块）

- 状态：不搬（12-21 核对）——本地没有 `T9ModeOrAuxKey`，九键左下那格照旧直接用 `KeyboardModeKey`；按本计划结论不搬上游这一项。
- 上游做了什么：把左下第一格抽成 `T9ModeOrAuxKey`——辅助码开着且正在打拼音时，这一格从「123/符」换成「辅」，点了进笔画 + 声调小键盘，补码时显示「辅✓」。
- 冲突点：上游为此新抽了一个函数；我们这格现在在 `T9LeftColumn` 里直接调 `KeyboardModeKey`。
- 做法建议：不搬上游的函数，把「什么时候换成辅键」的判断写进左列现有那一格（判据：`LocalKeyboardInputPreferences.auxCodeEnabled`、非英文、`AuxCodeController.layoutSupports(...)`、候选状态里正在组字）。
- 能不能独立做：能，但要动左列，单独一单。

### 10. 右列整块抽成 `T9RightColumn`（1 块，186 行）

- 状态：本地已有拆分（12-21 核对）——`T9RightColumn` 已在树里（拆分早于本次合并），不搬上游的函数。
- 上游做了什么：把右列（退格/重输/确定）整块抽成函数，理由是 `T9KeyboardContent` 的寄存器逼近 R8 的 256 上限（上游注释写到 253）。
- 冲突点：今天的拆分已经做了同一件事（`T9RightColumn`）。
- 做法建议：**不搬**。只核对右列里的按键参数是否和上游一致——即第 6 项的 `isTypingKey`、第 5 项的高亮开关。

### 11. 分体九键下的底排让位（2 块）

- 状态：已完成（12-21）——`T9CenterColumn` 底排已有 `val centerModeHidden = LocalT9SplitHalf.current || …`（分体时去掉底排模式键、空格补宽）。
- 上游做了什么：`LocalT9SplitHalf` 为真时去掉底排那一格模式键（「123」或换位后的「符」），空格补上它的宽。
- 冲突点：位置在中列底排，今天的拆分把底排放进了 `T9CenterColumn`；`LocalT9SplitHalf` 已在树里（`T9SplitKeyboard.kt`）。
- 做法建议：把判断写进中列现有底排，不搬上游的整段。
- 能不能独立做：能。但要先确认分体九键那半边的键位现状（`NumberKeyboardLayout.kt` 里已有同一套让位逻辑，可对照）。

## 四、候选条上的画笔画手势（已接）

上游把 `Modifier.candidateStrokeGesture` 也挂在**收起的候选条**上（`KeyboardView.kt` 的 `KeyboardCandidateBar`），判据是「展开页开着、非英文、非手写、笔画表可用」。

这是展开页笔画输入的入口：展开页的手势要等 `strokeWindow` 为真才开，而 `strokeWindow` 只有「刚画过一笔」才置真。两边已经接通：

- 候选条和展开页共用 `CandidateBarSources` 里的三个窗口状态与同一个追加函数（`addCandidateStroke`）。
- 候选条那一处只给主候选栏传了墨迹回调（`onStrokeInk`），其余两处调用不传，不挂手势。
