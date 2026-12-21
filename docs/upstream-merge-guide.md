# 上游合并指南

这份文档给下一次把 CyIME 合进 CfIME 的人用，目标是避免两类事故：

1. 看着合完了，上游功能却没接线，留下一堆死代码。
2. 合并时整份取了一边，把本地的改动顶掉。

它来自 2026-12-19 合并 1.16.13 的实战，不是流水账。流程可以复用，具体文件清单只供参考。

## 本次快照

| 项 | 值 |
| --- | --- |
| 合并日期 | 2026-12-19 |
| 本地起点的 main | `70ba7c07c`（接入上游 1.16.8 历史线，树保持 Cf 现状） |
| 上游共同基准 | 1.16.8，`b5b22ef887` |
| 目标 | 1.16.13，`46c03698c` |
| 合并分支 | `merge/upstream-1.16.13` |
| 合并提交 | `a16e40eef`，父提交 `70ba7c07c` 与 `46c03698c` |
| 带入的上游提交 | 443 个（`b5b22ef..46c03698c`） |
| 冲突文件 | 118 |
| 合并后相对 1.16.13 的 Cf 差异 | 831 文件，+170490 / -20410 行 |
| 构建与测试 | 这一阶段没有执行 |

说明：`upstream/main` 在 1.16.13 之后还有两条词库提交（`81768ddb0`、`0ff900359`），这次按“合到 1.16.13”没有带入。

## 先认清版本指代

- `origin` 是 CfIME，`upstream` 是 CyIME，`cjime/` 只是参考，不参与合并。
- **本地标签可能指向 Cf 自己的提交。** 例如本地的 `refs/tags/1.16.8` 指向 Cf 的发版提交 `be29d2d28`，而上游 1.16.8 是 `b5b22ef887`。拿标签名做差异或 base 会算错。
  - 用 `git ls-remote upstream refs/tags/<版本>` 核对远端标签。
  - 比较、写工单时一律用提交号；需要标签时先确认 `git rev-parse <tag>` 与远端一致。
- 开合前先算清范围：
  - `git merge-base main <目标提交>`
  - `git rev-list --count <基准>..<目标>`
  - `git diff --name-only <基准> <目标>`

## 开合步骤

1. `git fetch upstream`
   同名标签已经存在时 fetch 可能不更新它，结论以远端查询和提交号为准。
2. 在当前工作目录切出合并分支（这里后续要编译测试，本次不开单独工作树）：
   ```
   git switch -c merge/upstream-<版本> main
   ```
3. 发起真正的三方合并并停在冲突态：
   ```
   git merge --no-commit --no-ff <目标提交>
   ```
   确认 `git rev-parse MERGE_HEAD` 等于目标提交。
4. 盘点冲突：
   ```
   git diff --name-only --diff-filter=U
   ```
   按文件和模块分簇，不要按“上游一个功能一单”分。一个文件里常常混着几个上游功能的改动，按功能拆会让多单反复改同一个文件。
5. 没有明确要求时不要按版本分多次合。上次就是直接合到目标版本，跳过了 1.16.9 / 1.16.11 / 1.16.12 这些中间点，避免同一文件在多轮里反复冲突。

## 派单写法

给代码手（codingagent）的工单必须自包含，因为它看不到对话。模板：

```
上下文：
E:\CfIME，分支 merge/upstream-X，工作区正处于未提交的三方合并。
HEAD=本地线 70ba7c07c，MERGE_HEAD=上游目标；共同基准=上游 X。
本轮只负责以下 N 个冲突文件（逐条列路径和冲突块数）。
不要动其他文件、不要 git add/commit、不要切分支、不要 restore 整文件、不要编译测试。
不许用 git checkout --ours/--theirs 整份取一边。

可读 git show :1:<路径>（基准）、:2:<路径>（本地）、:3:<路径>（上游）
（已被 git add 的文件没有 :3:，改用 git show <上游tag或sha>:<路径>）。

合并方向：
- 以上游目标版本的新结构和行为为骨架，把上游增量真正接进来。
- 保留 Cf 相对基准新增且上游没有等价物的功能、字段、行为和文案；
  先对照 :1: 与 :2: 辨认哪些是本地真实新增，不要把基准旧代码当本地定制。
- 两侧互斥时：读调用点，尽量融合；确实只能二选一就选一套并写理由。
- 不许把文件还原成 :2: 原文交差。
- 大块整文件冲突可用 git merge-file --diff3 --diff-algorithm=histogram 重算再逐块判断。

完成后回报：每文件怎么合的、本地保留了哪些、上游接入了哪些、取舍点及理由、
是否整份等于 :2: 或 :3:（必须解释）、与本轮外已合并接口的对齐核对、冲突标记扫描结果。
```

补充规则：

- 代码手交回的“冲突标记为 0、内容等于本地原文”一律不通过。本次 KeyboardView、T9KeyboardLayout、KeyboardResizeOverlay 都发生过，退回重做后才算完成。
- 同一单被退回两次仍处理不了大块，不要继续循环。把它拆小：外围接口一单、单个大文件一单，必要时由主代理直接判断。
- 禁止“因为不能编译验证所以整块先保留本地”的汇报。拿不准的块留原样并列出，由主代理定。

## 验收清单（比冲突标记归零更重要）

1. **逐文件确认没有整份取一边**
   - 把工作区文件与 `:2:`、`:3:` 比对哈希；只允许在回报里有明确理由的整份相同（例如上游删掉的是无人调用的死组件，或本地架构已把该职责搬到别处且增量已移植过去）。
2. **看 diff 而不是只看汇报**
   - `git diff :2:<文件> -- <文件>`、`git diff :3:<文件> -- <文件>` 过一遍，确认差异只包含预期改动。
3. **查悬空引用**
   - 自动合并会在非冲突区把“基准和上游都有、本地没有”的成员按“本地删除”处理掉。本次就因此出现 `navigationUnderlay`、`hardwareAnchorLogged`、`openHandwritingFromHardware` 被引用却没声明。
   - 方法：对比 `:1:`/`:3:` 声明的成员与当前文件，找出被引用但无声明的名字；再从已合并文件反查新引用是否都有定义。
4. **查跨文件接口**
   - 已合并文件改了签名时，未合并文件的调用点必须按合并后的实际签名对齐。本次典型：`CandidateBarState.from` 去掉了旧参数、`CandidatePageState` 换了字段、`KeyboardInputPreferences` 是本地分组结构（兼容扁平 copy 只覆盖一部分字段）、`KeyboardCallbacks` 是本地十组结构并新建了上游回调。
   - 不要凭记忆推测签名，读已合并文件。`git grep "fun xxx"` 一行就能定的事不要靠猜。
5. **查模型混用**
   - 上游换了模型后，本地保留下来的旧分支可能仍在用旧模型的默认值。本次 `PinyinEditDisplay` 默认会把自动音节分隔符写回编辑正文，而 1.16.13 的新模型要求正文只放按键和手动分词号、自动分隔单独存；两处本地分支补 `includeAutomaticBoundaries = false` 才一致。
   - 同一行为出现两套并行机制时要选定一份，另一份删掉或明确不赋值。本次有 `CandidateStrokePick` 与上游 `onStrokeFilterSpace`、本地 `WindowMotion` 与上游 `ImeHighRefresh` 等。
6. **查本地重构的去向**
   - 上游改的文件在本地已经被搬到别的文件时，必须把上游增量移植到新家，不能因为原文件取本地版就丢掉。本次上游改了 `StrokeRenderer.kt` 的 S Pen 笔迹算法，本地绘制已经挪到 `PenStrokeRenderer.kt`，增量得移植到后者才算接上。
   - 对应地，本地删掉的旧功能如果已经被上游新模型覆盖，要删干净，不留死函数。
7. **查死代码与没人消费的开关**
   - 上游带进来的每个新设置项、新回调、新修饰符都要有实际消费方。本次 `penKeyboardInk` 设置页开关合进来了，但 KeyboardView 不接 `rememberKeyboardInk`、`KeyboardInkOverlay` 就是死开关；`onTypoReport`、`onFeedbackLog`、`glideLeftContext` 等旧回调也是一样。
   - `KeyboardInputPreferences.kt` 加了兼容 `copy` 扩展只是为了已合并上游文件的扁平写法，新增本地字段优先走分组 copy。

## 本次踩过的坑（供下次对号入座）

- 代码手把整文件退回成本地原文（`KeyboardView.kt`、`T9KeyboardLayout.kt`、`KeyboardResizeOverlay.kt`），且自称“无冲突标记”。验收必须做哈希比对。
- 自动合并非冲突区静默删成员：只修冲突块还不够，要扫整个文件。
- 上游整块重写了某个文件，本地同文件也有自研重构（`KeyboardView.kt` 的主界面抽成场景 composable 后上游又改了 124 处）。处理方法是拆两单：外围接口和独立层一单，主体大块一单，逐项把上游行为映射到本地结构。
- 同一处两侧都改过、却都改用不同变量名或结构时，行级对齐不可靠。`git merge-file --histogram` 能得到更接近真实 `git merge` 的冲突块，但仍要人工判断。
- 只给回调补“有新方法就补绑”，会漏掉本地早已未绑但上游一直有、且界面会调用的可选回调。本次 `onTypoReport`、`onFeedbackLog`、`onCancelSchemePreparing`、`glideLeftContext` 就是第二轮补的。
- 行尾差异（CRLF 对 LF）会把一个正常文件变成整文件冲突（本次 `SettingsSearch.kt`、`CandidatePage.kt`、`RimeEngine.kt`、`KeyboardCallbacks.kt`）。做三方比较时先统一成 LF，再决定写回哪种行尾，避免制造假差异。
- 删掉或改签名的旧接口让大量未冲突的测试文件失效（`KeyboardCallbacks` 扁平构造、`PreeditEditCallbacks`、旧选项标签）。构建脚本排除了部分渲染测试，但没排除全部。这些在合并后的编译阶段统一露头，不要在合并阶段假装它们不存在。
- 只读分析脚本能给出“哪些上游新增标识符没有出现在合并结果”，是发现漏接的高性价比手段；但它只当筛子，最终要人读。

## 收尾

1. 所有冲突清零：
   ```
   git diff --name-only --diff-filter=U
   ```
   应为空；再扫一遍 `<<<<<<<` / `>>>>>>>`。
2. 暂存后确认没有未跟踪或未暂存的杂项，`git status --short` 应只剩本次合并的暂存改动。
3. 提交合并（不要用 merge 之外的普通提交覆盖掉合并关系）：
   ```
   git commit -m "merge: 合入上游 CyIME <版本>"
   ```
4. 核对双父：
   ```
   git log -1 --format="%H%n%P"
   ```
   第二父应等于目标提交。
5. 保留 `merge/upstream-<版本>` 分支，`main` 不自动合并、不推送，等明确指令。
6. 这一阶段不编译、不测试时就明确记录：编译与测试未验证。

## 编译测试阶段要回头处理的遗留（1.16.13 合并当时已知，未验证）

- 编译失败会首先暴露跨文件签名、被删的旧测试调用、缺失 import。优先修生产代码，再改测试断言。
- 编译通过后跑测试、`tools/dex_registers.py` 看寄存器。
- 已知语义遗留（12-21 按当前 main 更新）：
  - 键盘手写和键盘用笔写字同时开启时，同一支笔的触摸可能被两套会话各识别一次（在 `KeyboardLayout.kt` / `KeyboardHandwriting.kt` 按指针类型让路）。
  - `GlideCallbacks.onCalibratedGlide` 已删除（12-21）：从来没人绑定也没人调用，连同旧的 `GlideCalibration` 对象一起清理；`GlideEndpoints` 及端点偏移的学习/排序测试保留。
  - 上游 `onStrokeFilterSpace`、`onConsumeStrokeDelete` 已接线（12-21）：`KeyboardView` 在笔画筛选有结果时给 `onStrokeFilterSpace` 赋值（空格上屏栏里所见首选），在本地笔画串非空时挂上 `onConsumeStrokeDelete` 删除钩子。
  - `navigationUnderlay`（`ImeNavigationUnderlay`）已删除（12-21）：它从没挂到窗口上，透明窗口背景方案用不上它的绘制结果。
  - `systemButtonsVisible`、`hostBottomGapPx` 未随上游恢复：它们属于 1.16.8 就存在而 Cf 线主动换掉的历史差异，不是 1.16.9–1.16.13 的新增件。
  - `CandidateBar.kt` 的 `strokeFilterLabel` 非空分支按上游传空后仍是死路；`CandidateBarCallbacks.allowSingleCharacterEdit` 与 `updatedTapIndex` 回调已在 `KeyboardView` / `ImeKeyboardCallbacks` 接上（12-21）。
  - `merge/upstream-1.16.13`（`a16e40eef`）已合入 `main`；之后 `main` 又合入了十余个 hana 分支（语音并集、CJ V2.2 皮肤与扩展布局、笔画筛选、底部留白等，截至 `289cce248`）。1.16.13 之后上游的两条词库提交（`81768ddb0`、`0ff900359`）仍未带入。
