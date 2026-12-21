# 邻键纠错：Cf 现状（读码基线）

> 2026-12-19，main 分支。**没有实测数据**，这一页全部是读代码得出的；行号会变，只写文件和角色。

## 一句话

Cf 现在是「键位表 + 规则生成 + 固定门槛」的规则式邻键纠错。每次按下的落点不参与候选生成，也不参与排序；落点目前只被按键落点校准用来做硬改判（默认关）。相对 Cj，少了落点空间评分的重排层，以及 26 键双拼和 14 键的几只纠错门槛参数。

## 从按键到候选的链路

1. **键位邻键表**
   - 由键盘实际量出的字母键矩形计算，相距在 1.3 个平均键宽/高以内算邻居（`keyboard/LetterNeighbors.kt`、`ui/keyboard/LetterGeometry.kt`）。
   - 开关：「邻键纠错」默认开（`neighbor_correction`，默认 true）；「双拼邻键纠错」默认关（`double_pinyin_neighbor_correction`，默认 false）。
   - 26 键双拼默认只纠「两个键拼不出任何音节」的情形（邻键表带 `~;` 标记下发）；打开「双拼邻键纠错」才按完整邻键表纠。
   - 14 键有固定的合并键邻键表；合并键布局另算（`FOURTEEN_KEY_NEIGHBORS` 等）。
2. **引擎侧生成纠错读法**
   - librime 的邻键正确器按 `cyime_neighbors` 生成替代读音；候选策略（`jni/librime_jni/candidate_policy.cc`）做门槛和排序。
   - 26 键全拼有邻键、顺序、多键、漏键四种纠错，默认都开；邻键纠错关掉时另外几种也没有键位表可用。
   - 双拼、14 键还另有「停顿后」补漏键、连按、打反的索引（`cyime_pause_correction`，margin 3.0，max_keys 80，字母表模式）。九键有数字编辑表和停顿纠错。
   - 九键「打字时纠错」是独立开关，默认关（`cyime_t9_typing_correction`）。
3. **排序门槛**
   - 纠错词要比照打的词常见约 2000 倍（`log(2000) + correction_lead_bias`）才让纠错候选排前；强度档默认偏置 2.3。
   - 打对的字母本身是词时，照打词排前；有纠错强度的档位（`settings/TypoStrength.kt`）。
   - 候选层在 `candidate_policy.cc`，句子层在 `jni/cyime_rime/t9_sentence_rescore.cc`。
4. **落点数据只走一条路**
   - 按键落点校准：`tapmodel/` + `ui/keyboard/TapFieldCalibration.kt`。按下时取样，按位移场判定，必要时把这一下改判成邻键，送出别的字母。默认关（`tap_field_calibration` 默认 false），覆盖 26/14/17 键，支持分体与自建布局（部分边界见 `../tap-calibration/plan.md`）。
   - 除此之外，落点不进邻键表、不进纠正读音的生成、不进候选排序。**不存在「每次按键的落点概率进入候选层」的代码。**

## 相对 Cj 缺的（邻键纠错范围内）

| 项 | Cf | Cj |
| --- | --- | --- |
| 26 键双拼方案的漏键整句门槛等 | 缺 `slip_correction_margin`（7.0）、`slip_whole_words`、`extra_corrections_pay_margin`、`correction_lead_bias`（2.3）、`menu_sentences`（2）、`menu_sentence_margin`（1.8） | 有 |
| 14 键全拼、14 键双拼的纠错门槛 | 有 `slip_correction_margin`（7.0）、`slip_whole_words`；缺 `extra_corrections_pay_margin`、`correction_lead_bias`、`menu_sentences`、`menu_sentence_margin` | 有 |
| 纠错强度滑条对 26 键双拼生效 | 不写（滑条拖了不落盘） | 写入 `t9/correction_lead_bias` |
| 每次按下的落点代价（tap spatial） | 无 | 有；只在已生成的**单处改正**候选之间重排，封顶 1 个自然对数单位 |
| 个人偏移 | 按键落点校准一份（服务于改判） | `PersonalTapCalibration` 一份（服务于落点空间模型） |

配置值来源：`app/build-logic/tasks-chinese.gradle.kts`、`app/src/main/assets/rime_chinese/*.schema.yaml`、`settings/SpellingPatches.kt`、`jni/cyime_rime/tap_spatial.h`、`jni/librime_jni/candidate_policy.cc`。

## Cf 有而 Cj 没有的（别被覆盖）

- 模糊音领先门槛（`FuzzyLeads`，14 键的 `cyime_fuzzy_lead_margin`、`model_sentences_fuzzy_penalty`）。
- 双拼简拼（`double_pinyin_abbreviation`）。
- 九键「打字时纠错」（默认关）。
- 26 键全拼比双拼多的门槛：`slip_correction_margin` 9.2、`tail_correction_margin` 3.0、`stray_correction_margin` 2、`correction_lead_bias` 2.3 等。
- 按键落点校准（位移场）。

## 现在缺的测量条件

- 没有 26 键固定语料的回放工具。现有 `tools/ime_lab/t9_replay.py` 只覆盖九键。
- 没有 26 键的按键/落点评测数据。`TouchStats` 有触摸统计（自用包等），不是评测集。
- 性能探针和量法在 `docs/perf/`，可以直接复用。
