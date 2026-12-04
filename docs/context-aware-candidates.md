# 候选排序接入上下文：现状、方案与验证

状态：设计稿，未实施
范围：26 键全拼、双拼、14 键；九键与滑行作为参照
关联：`cyime_rime/t9_sentence_rescore.*`、`cyime_rime/t9_joint_decoder.cc`、`cyime_rime/t9_script_options.*`、`service/PredictionManager.kt`、`service/ImeKeyboardCallbacks.kt`、`rime/RimeEngine.kt`、`build-logic/tasks-chinese.gradle.kts`

## 1. 结论摘要

1. 九键与滑行已经读宿主光标前的文字并用于打分；26 键、双拼、14 键没有。
2. 三条学习数据线都在跑，但只有一条（个人词频）进入候选排序；上下文词对学习只用于“纠错句 vs 打出的句”的判定，不参与普通候选排序。
3. 接入不需要新训模型。左侧上下文通路九键已铺好，26 键缺“采集 + 传参 + 首词改用条件概率”三截。
4. 上下文词对的读取、衰减、分档、规则在 C++ 侧已经写完（`t9_sentence_rescore.cc` 的 `EvalPairBias` / `EvalVariantPairBias` / `CollectSingleCharPairTargets`），但只接在纠错分支上。扩展它是接线工作。
5. 两项能力各配一个开关，默认开；隐私与顺序沿用现有三个开关，不新增。

## 2. 现状核查

### 2.1 各输入方式的上下文来源

| 输入方式 | 采集点 | 长度 | 引擎用途 |
| --- | --- | --- | --- |
| 九键 | `ImeKeyboardCallbacks.t9LeftContext` | 16 字 | `processQueuedT9KeyAndGetResult(keycode, leftContext)` 只在“新组合”时 `nativeSetT9LeftContext`；属性 `cyime_left_context` 以 `\x1e` 前缀表示“来自宿主” |
| 滑行 | 同上 | 16 字 | `GlideDecoder` / `ChineseLatticeBeam` 取前两个词作为语言模型历史 |
| 26 键 | 无 | — | 不采集 |
| 双拼 | 无 | — | 不采集 |
| 14 键 | 无 | — | 不采集（`t9_sentence_rescore.cc` 注释明确） |
| 上屏后的联想 | `PredictionManager.lastCommittedText` | 25 字 | 只影响联想候选，不影响按键过程中的候选 |

采集条件（九键现值）：输入区为空、无未决数字串、非密码框、读宿主失败返回 null。

### 2.2 引擎侧的消费路径

`t9_script_options.cc` 从 `Context` 读取 `cyime_left_context` 存入 `t9_left_context_`。目前有两个消费者：

- `t9_joint_decoder.cc`：解析 `\x1e` 之后的中文串，回溯最多 16 个汉字，切分成模型词，取最后两个词作为根状态的 `prev2` / `prev1`，首词按 `LogProb3` 而不是 `Start` 计分。
- `t9_cylm_sentence.cc`：同一串作为 Cylm 的上下文。

`T9RescoreSentences`（26 键、双拼、14 键走这条）不使用 `t9_left_context_`：

```
const int32_t root = ngram_sentence_start ? ngram->Bos() : T9NgramModel::kUnseen;
...
from.started ? ngram->LogProb3(from.prev2, from.prev1, id) : ngram->Start(id, ngram_sentence_start)
```

26 键构建时注入 `t9/ngram_sentence_start: false`，首词按 `Start(id, false)`，即 unigram。这就是“词组打法下前文完全不参与”的直接原因。

### 2.3 学习数据的三条线

| 线 | 内容 | 去向 | 是否影响候选排序 |
| --- | --- | --- | --- |
| 个人 n-gram 计数 `UserNgramCache` | bigram / trigram，含跨边界字对 | 联想融合 | 否 |
| 个人联想加权 `PersonalAssociationBooster` | (上文后缀, 词) 对数，45 天半衰期，加成上限 4000 条 / 惩罚 1500 条，最大 0.52 / 0.55 | 联想融合 | 否 |
| 个人中文词频 `cyime_zh_word_freq.txt` | 2–4 字词计数，`0.65·ln(1+count)`，上限 2.0 | `T9RescoreSentences` 拆分时加分 | 是（九键、14 键、双拼、26 键） |
| 上下文词对 `cyime_context_pairs.tsv` | 句内改字确认后的 (左文, 右文, 原词, 新词, 分数, 会话数) | `EvalVariantPairBias` | 仅纠错判定 |

最后一条值得单独说明：数据由 `SentenceEditPairLearning` 写入，C++ 侧有完整的读取、45 天衰减、Tier1 / Tier2 分档、上下限（2.0 / 0.6）和评估函数，并且已经在 `t9_sentence_rescore.cc` 的 slip 纠错分支里调用（`total(*typed) + EvalVariantPairBias(...)`）。它影响的是“纠错句能否顶掉打出的句子”，不影响“同一段输入里哪个词排前面”。`CollectSingleCharPairTargets` 标了 `[[maybe_unused]]`，尚未接入。

## 3. 目标与边界

目标：

1. 26 键、双拼、14 键在开始一段输入时，用宿主光标前的文字作为语言模型历史，让第一个词按“接得上上文”计分。
2. 让用户自身的选择行为（不只是改字）影响候选排序，权重有上限、有门槛、有衰减。
3. 两项能力可独立关闭；关闭后行为与当前逐键一致。

不做：

1. 不引入新的语言模型文件，不改变现有模型格式。
2. 不改变九键与滑行的现有行为。
3. 不读取输入框后方文字；不做跨应用的会话历史。

## 4. 方案

### 4.1 阶段一：左侧上下文进入 26 键 / 双拼 / 14 键

#### 4.1.1 采集

把 `ImeKeyboardCallbacks` 里九键那段的判断抽成共用函数，供三种键盘使用：

- 输入区为空（对 26 键即 `candidateState.inputText.isEmpty()` 且无 preedit）
- 非密码框 / 私密模式
- 非内部输入框
- 宿主可读（返回 null 视为不可读，退化为无历史）

长度上限设为参数，默认 16，与九键一致。

#### 4.1.2 传递

复用 `nativeSetT9LeftContext`，不新增 JNI 方法。语义从“九键专用”改为“当前组合的左侧上下文”。要求：

- 新组合开始时写入，组合进行中不重写（避免每次按键一次 IPC）。
- 组合结束、撤销、切换 schema、切换输入框时置空。
- `RimeEngine.t9LeftContext` 的累加逻辑（提交后 `it + text`）在 26 键路径同样适用，但要确认它不会把九键的数据带进 26 键。

#### 4.1.3 评分

`T9RescoreSentences` 增加左侧上下文参数，来源为 `T9ScriptOptions::t9_left_context_`（与九键同源）。有历史时：

1. 解析 `\x1e` 之后的中文串，回溯最多 16 个汉字，`Decompose` 成模型词。
2. 取最后两个词 id 作为根状态的 `prev2` / `prev1`，`started = true`。
3. 首词用 `LogProb3(prev2, prev1, id)`，不再用 `Start`。
4. 无历史、或历史末字不是汉字时，保持现有逻辑。

与九键实现对齐，避免两套解析。

#### 4.1.4 门槛

历史只在“明显更可能”时改写顺序。设 `t9/context_history_margin`（ln 单位，默认 1.0）：

- 候选 A 有历史、候选 B 无历史（或历史弱）：只有当 `score(A | history) - score(B) > margin` 时，A 才顶到 B 前面。
- 阈值内视为并列，保持原有顺序。

理由：切话题、换句子、引用他人话语时，历史会给出错误倾向。门槛把“带偏”限制在模型有把握的场合。

#### 4.1.5 方案配置

三种键盘在构建脚本里已有 `t9:` 段，新增两项：

```yaml
t9:
  left_context: true
  context_history_margin: 1.0
```

`ngram_sentence_start` 保持 `false`：它决定“没有历史时是否假装句首”，与左侧上下文是两件事。

### 4.2 阶段二：个人选择进入候选排序

现有 `cyime_context_pairs.tsv` 只记录“句内改字”。要把“用户选择”也变成证据，两种做法：

**A. 扩展现有文件格式（推荐）**

在现有行格式上增加事件类型字段。改字事件保持原样；选择事件记录 (左文, 右文, 空, 选中的词, 分数, 会话数)。C++ 侧 `EvalPairBias` 增加一条分支：选择事件只加正偏置，不参与二选一的比较。

**B. 新增一行一路信号**

由 Kotlin 在写入时把 `PersonalAssociationBooster` 的 (上文, 词) 分数同步进同一个文件，C++ 侧只读不算。实现简单，但要保证两边衰减与上限一致，否则会出现“联想里降下去了、候选里还在加”。

倾向 A：一套代码、一套衰减、一套上限。

评分接入点：`T9RescoreSentences` 在给候选求 `total()` 时增加 `context_selection_bias`，条件：

- 上文匹配（与当前左侧上下文的末 1–3 字比）
- 该词在同上文下被选过至少两次
- 加成上限 `0.6`（与单边上下文词对同档），且不参与 `menu_sentences` 的整句排序，只影响词级先后

### 4.3 设置项

放在现有「智能联想」页，两项：

| 名称 | 副标题 | 默认 |
| --- | --- | --- |
| 候选跟着前文排 | 用光标前的字帮你排候选；只在句子中间打字时生效 | 开 |
| 候选跟着我的选择变 | 你常选的词往前排，改过的词往后让 | 开 |

隐私与顺序不新增开关：无痕模式、删掉刚打的词不学习、锁定词序继续覆盖各自范围。三项任一开启时，本功能的写入端与读取端都按现有规则退化。

### 4.4 可见反馈

扩展「显示自造词角标」：候选右上角的小圆点同时表示“这个词因你的选择被提前”。没有可见反馈时，用户无法判断开关是否起作用。

## 5. 风险与降级

| 风险 | 处理 |
| --- | --- |
| 切话题被带偏 | `context_history_margin` 门槛；末字非汉字视为无历史 |
| 光标移动后历史过期 | 光标位置变化、换框、撤销、schema 切换时置空 |
| 宿主读不到文字 | 返回 null 即按无历史处理，不重试、不降级到旧值 |
| 隐私 | 密码框、私密模式、内部输入框不读 |
| 性能 | 每段输入一次 `getTextBeforeCursor`，与九键同量级 |
| 误选被记住 | 复用展示未选降权、改字降权、45 天半衰期 |
| 双拼/14 键特性 | 只影响首词历史，不影响 `rescore_keys_per_syllable` 等既有参数 |

## 6. 验证

### 6.1 回放

本机原生引擎（Linux/WSL）：

```
python tools/ime_lab/t9_replay.py run --variant letters --schema rime_ice --output <dir>
python tools/ime_lab/t9_replay.py run --variant letters14 --schema pinyin_14jian --output <dir>
```

开关对照用 `--schema-patch "t9/left_context=false"`，门限扫描用 `--schema-patch "t9/context_history_margin=<值>"`。

两组完整结果用 `compare` 比对：

```
python tools/ime_lab/t9_replay.py compare <baseline> <candidate> --output <dir>
```

回放语料必须包含两类：整段输入的句子（现有 fixture），以及被切开的多段输入（需要新增，模拟词组打法：每个词独立成一次组合，前一文保留）。

### 6.2 指标

| 指标 | 期望 |
| --- | --- |
| 首选率 | 不下降 |
| 前三位命中率 | 上升 |
| 长句完整上屏率 | 不下降 |
| 每键成本（work counters） | 增长 ≤ 2% |
| p50 / p95 延迟 | 不超出现有噪声带（用 `--noise-baseline` 至少两轮） |

词组打法的语料上，“第二段以后的首选率”单独统计，那是本次改动的直接受益面。

### 6.3 关闭态等价

两项开关都关时，逐键结果与当前版本完全一致。用同一 fixture 跑两遍，候选文本逐键比对，不允许有差异。

## 7. 分阶段实施

| 阶段 | 内容 | 验收 |
| --- | --- | --- |
| 1 | 采集函数抽取 + 26 键接入 + 首词条件概率 + 门槛 | 26 键回放指标达标；关闭态等价 |
| 2 | 双拼、14 键接入 | 同上，各自 fixture |
| 3 | 选择事件写入 + C++ 侧偏置 | 词组语料第二段首选率上升；无新增故障 |
| 4 | 设置项与角标 | 开关可生效、可关闭；关闭态等价 |

每阶段独立提交，独立回放，不合并验收。

## 8. 待定参数

| 参数 | 初值 | 依据 | 决定方式 |
| --- | --- | --- | --- |
| 上下文长度 | 16 字 | 与九键一致 | 回放扫描 8 / 16 / 32 |
| `context_history_margin` | 1.0 ln | 与现有纠错门槛同量级 | 回放扫描 0.5 / 1.0 / 2.0 |
| 选择偏置上限 | 0.6 ln | 与单边上下文词对同档 | 回放扫描 |
| 选择事件最少次数 | 2 | 与 Tier2 的会话数门槛一致 | 观察误加率 |

## 9. 未决问题

1. 26 键的“新组合”判定点在哪里，需要与删除、撤销、候选提交三处时序对齐后再定。
2. 词组打法的回放语料需要新建：现有 fixture 是整句输入，无法衡量跨段收益。
3. 上下文词对文件目前只由改字事件写入，选择事件写入前要确认与 `PersonalAssociationBooster` 的会话计数口径一致，避免同一行为被记两次。
