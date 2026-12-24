# sources：原文与外部资料的说明

目录是扁平的：PDF、doc-intake 提取的 Markdown 与各自的 `_media` 图片目录都直接放在本目录里，不再嵌套一层。

## 本目录里的文件

| 文件 | 内容 | 来源 |
| --- | --- | --- |
| `1704.03987-mobile-keyboard-input-decoding-with-finite-state-transducers.pdf` | Ouyang 等，*Mobile keyboard input decoding with finite-state transducers*，2017 | https://arxiv.org/abs/1704.03987 |
| `1704.03987-mobile-keyboard-input-decoding-with-finite-state-transducers.pdf.md` | 同篇的提取正文 | doc-intake |
| `1704.03987-mobile-keyboard-input-decoding-with-finite-state-transducers_media/` | 同篇的 4 张图 | doc-intake |
| `2410.15575-neural-search-space-in-gboard-decoder.pdf` | Zhang 等，*Neural Search Space in Gboard Decoder*，2024 | https://arxiv.org/abs/2410.15575 |
| `2410.15575-neural-search-space-in-gboard-decoder.pdf.md` | 同篇的提取正文 | doc-intake |
| `2410.15575-neural-search-space-in-gboard-decoder_media/` | 同篇的 10 张图 | doc-intake |

两篇为 arXiv 预印本，版权归原作者；放在仓库里只作研究、评估引用，不能当作可再分发的素材。PDF 下载日期：2026-12-19。

## 提取产物（doc-intake）

两篇 PDF 已用 doc-intake 整本提取，后端 MinerU，2026-12-19。Markdown 与图片直接放在本目录，和 PDF 并列；Markdown 里的图片链接用同目录相对路径引用 `_media`，从文档打开即可看。

- `1704.03987-mobile-keyboard-input-decoding-with-finite-state-transducers.pdf.md`，图在 `1704.03987-mobile-keyboard-input-decoding-with-finite-state-transducers_media/`（4 张）
- `2410.15575-neural-search-space-in-gboard-decoder.pdf.md`，图在 `2410.15575-neural-search-space-in-gboard-decoder_media/`（10 张）

## 没有放本地的资料

- **Google Research Blog**《The Machine Intelligence Behind Gboard》（2017-05-24）：在线文章，链接与摘要在 `../papers.md`。
- **lennylxx/gboard** 仓库（macOS 上加载 Gboard 原生拼音库的第三方工程）：在线仓库，链接与摘要在 `../papers.md`。
- **搜狗拆解**：`D:\Agent\搜狗输入法\邻键纠错`（含原生库反编译脚本、中间产物与白名单资源）。属本机资料，不进本仓库；要点在 `../approaches.md` 第 3 节。
- **rime-lince-android 整段拼音纠错研究记录**：在线 GitHub 文档（更新日期 2026-12-22），没有复制全文；链接与摘要在 `../papers.md`，机制与结果在 `../approaches.md` 第 4 节。
