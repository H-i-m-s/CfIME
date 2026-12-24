# 邻键纠错：论文与公开资料

> 每次引用数字或结论时先对这里。原文 PDF 在 `sources/`；不能放本仓库的资料只留链接与摘录。

## 本地已有原文

| 文件 | 出处 | 该看什么 |
| --- | --- | --- |
| [sources/1704.03987-mobile-keyboard-input-decoding-with-finite-state-transducers.pdf](sources/1704.03987-mobile-keyboard-input-decoding-with-finite-state-transducers.pdf) | Ouyang, Rybach, Beaufays, Riley. *Mobile keyboard input decoding with finite-state transducers*. arXiv:1704.03987 (2017) | FST 键盘解码器；延迟与内存窗口；纠错、补全、下词预测、post-correction 的功能边界 |
| [sources/2410.15575-neural-search-space-in-gboard-decoder.pdf](sources/2410.15575-neural-search-space-in-gboard-decoder.pdf) | Zhang, Zhang, Sun, Wang, Dou, Sivek, Zhai. *Neural Search Space in Gboard Decoder*. arXiv:2410.15575 (2024) | Gboard 搜索空间组成；每按一键扩展与剪枝；NN-LM 进 FST 的代价与收益 |

两篇都是 arXiv 预印本，版权归原作者，只放在本仓库供研究、评估引用。

本地提取产物（doc-intake，后端 MinerU，整本一次提取；Markdown、图片与 PDF 一起放在 `sources/`，不嵌套层）：

- [sources/1704.03987-mobile-keyboard-input-decoding-with-finite-state-transducers.pdf.md](sources/1704.03987-mobile-keyboard-input-decoding-with-finite-state-transducers.pdf.md)（约 26 KB，4 张图，图在 `…_media/`）
- [sources/2410.15575-neural-search-space-in-gboard-decoder.pdf.md](sources/2410.15575-neural-search-space-in-gboard-decoder.pdf.md)（约 35 KB，10 张图，图在 `…_media/`）

## 在线资料

- **Google Research Blog**：Françoise Beaufays, Michael Riley. *The Machine Intelligence Behind Gboard*. 2017-05-24.
  URL: https://research.google/blog/the-machine-intelligence-behind-gboard/
  内容：神经空间模型（LSTM + CTC）替换高斯与规则模型；用被撤销的自动纠正等信号训练；坏自动纠正约 -15%、错误滑行解码约 -10%；模型比初版快 6 倍、小 10 倍；FST 解码与多语言/拼音的说明。
- **lennylxx/gboard**（第三方工程，不是谷歌官方）：https://github.com/lennylxx/gboard/blob/main/README.zh-CN.md
  内容：在 macOS 上直接加载 Gboard 原生拼音库；记录 Gboard 的拼音引擎是原生 HMM 引擎加神经语言模型重排；它对「双拼按键纠错」的做法是：从第 4 个键起，每个按键连同同排左右相邻键作为低分输入候选一起追加，每个音节两键再加一条颠倒顺序的边，不足 4 键保持原样。**这是工程转述，引用时标注非官方。**
- **搜狗输入法拆解**（本机资料，不在本仓库）：`D:\Agent\搜狗输入法\邻键纠错\00-邻键纠错实现拆解.md` 及同目录的中间产物。对象：搜狗输入法小米版 10.32.21（`com.sohu.inputmethod.sogou.xiaomi`）。拆解要点与证据等级见 [approaches.md](approaches.md) 第 3 节。
- **rime-lince-android 整段拼音纠错研究记录**：https://github.com/LIPiston/rime-lince-android/blob/main/docs/CORRECTION_RESEARCH.zh-CN.md（更新日期 2026-12-22）。内容：基于 Rime 的 Android 输入法做全拼整段纠错；邻键替换、漏打、多打、相邻颠倒，允许整段多处误触；限制 24 字符、3 次编辑、96 个拼写解释、24 ms 软预算；最终分数为 Rime 词句权重减 6 倍键盘编辑代价；用 heldout-v4 232 条评估，质量门槛未过；含失败案例与效果回收设计。要点见 [approaches.md](approaches.md) 第 4 节。

## 关键数字（引用时抄这里）

| 数字 | 出处 | 语境 |
| --- | --- | --- |
| 约 20 ms | 1704.03987 | 按键后可见反馈的延迟窗口 |
| 5 到 10 MB，几十万词 | 1704.03987 | 当年手机上键盘语言模型的预算 |
| 坏自动纠正约 -15%，错误滑行解码约 -10% | 2017 博客 | 神经空间模型替换高斯 + 规则后的官方数字 |
| 快 6 倍、小 10 倍 | 2017 博客 | 神经空间模型相对初版 |
| 64k 词（n-gram）/ 170k 词（unigram） | 2410.15575 | 2024 论文里 Gboard 语言 FST 的规模 |
| WMR 改善 0.26% 到 1.19%；延迟 +17% 到 28% | 2410.15575 | 线上接入 Neural Search Space 的结果 |
| 邻键范围 1.3 个平均键宽/高，最多 6 颗，σx = 0.34 键宽，σy = 0.35 键高，代价 0 到 1 自然对数单位 | Cj `tap_spatial.h`、`TapSpatialModel.kt` | 只看单处替换候选，后置重排 |
| 26 键双拼漏键整句门槛 7.0、偏置 2.3、整句菜单 2 条、门槛 1.8 | Cj `build-logic/tasks-chinese.gradle.kts` | Cf 目前缺这组方案参数 |
| 26 键全拼漏键整句门槛 9.2、尾滑 3.0、漏首 2、偏置 2.3 | Cf `tasks-chinese.gradle.kts` | 对比用 |
| 白名单 432 字节，SCWL 头 | 搜狗 `sgim_gd_smartcor_white.bin` | 本地拆解读字节确认 |
| 24 字符、最多 3 次编辑、96 个拼写解释、24 ms 软预算 | rime-lince 文档 | 整段拼音纠错的搜索限制 |
| Rime 词句权重减 6 倍键盘编辑代价 | rime-lince 文档 | 最终排序分数；原拼写零代价参与 |
| 100 条错例前三命中：关模型 31 到 36/35，开模型 52 到 63；质量门槛未过 | rime-lince 文档 | 合成样本，非真实用户结果 |

## 只作为背景，不在本线计划内

- **联邦学习**：Gboard 端侧个人化的做法，本方向不搬、不评估，只记一句以免误引；公开入口可查 Google 的 *Federated Learning for Mobile Keyboard Prediction*（Hard et al., 2018）。
- **神经空间模型**：2017 博客里的 LSTM+CTC 模型，Cf 没有训练数据也没有训练链路；先不把它排进评估，除非拿到了可合法使用的权重与输入特征定义。
