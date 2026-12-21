# CJ 界面、皮肤与音效迁移：实施计划

依据：对 `E:\CfIME\cjime` 的三路只读调查（设置界面重构、键盘皮肤、按键音效）与两边 git 记录。本文只管顺序、每单范围与边界。所有单都从 `main` 起分支，在 `.hana/worktrees/<名称>` 内改并在分支内提交；不合并、不构建、不跑测试。

## 已定下的取舍（2026-12-20）

- **设置页整套按 CJ 重构**：交互键盘首页 + 编码显示区、候选栏与工具栏、主键盘按键区、底部留白与快捷栏四个分区屏，旧路由改指分区标签。
- **界面配色跟着键盘主题走**，不接手 CJ 写死的中性灰。CJ 的 `SettingsDarkColorScheme` / `SettingsLightColorScheme` 与它对 `XimeTheme` 的改写不搬。
- **皮肤与音效整套迁入**：自定义音效方案包、单键音效、皮肤配置、贴纸、动图、编码区样式、字体、几何、皮肤包。
- **保留 Cf 自己的输入能力与逻辑**：手写、落点校准、按键手势、日语、辅助码、插件源、性能页、拼写/纠错等 Cf 有而 CJ 没有的设置页与逻辑；保留 Cf 的触感实现与性能探针（CJ 的 `FeedbackManager` 在触感与探针上更旧，只摘音效段）。
- **不迁 CJ 的赞助入口**；打字月报迁；首启引导融合放最后。
- **语音**：CJ 的语音引擎、模型、写回、续听、纠错、二次校正、悬浮小键盘底座已在 main（`git log` 的 7 个「并集」提交）；剩余缺口是悬浮语音小键盘界面与语音设置页里那一节。

## 依赖关系

- 分区屏的交互键盘画布与外观页签依赖皮肤配置数据层（`KeyCustomStyleStore`）与画布用到的绘制件（`UnifiedKeyOverlay`、`StudioAnimatedSkin`、`StudioStickerLayer`、`StudioSkinImageManager`、`AppFonts.setStudioFontOverride`）。
- 皮肤编辑器（视觉工坊）与单键音效面板长在分区屏的「外观 / 布局」工作区里，必须先有设置壳。
- 皮肤包会带 `voice_pad_skin.json` 与 `key_sound_pack.zip`：所以皮肤包放在音效（第 1 单）与悬浮语音小键盘（第 8 单）之后。
- 工具栏皮肤切换（`ToolbarButton.SKIN`、`OverlayRoute.SkinPicker`、`SkinPickerView`）依赖皮肤渲染，但可在第 3 单末一起做。

## 工单顺序

| # | 名称 | 内容摘要 | 前置 |
| --- | --- | --- | --- |
| 1 | 按键音效整套 | 自定义音效数据层 + 播放增量 + 音色三选与方案包面板 + 备份 + 测试 | 无 |
| 2 | 皮肤数据层与渲染内核 | 纯新增文件：配置模型、图片/字体管理、键帽叠加、贴纸层、动图、取色器、几何、测试 | 无 |
| 3A | 皮肤渲染：颜色、字体、几何、布局 | 调色板覆盖、键帽颜色/圆角/内距/透明、字体覆盖钩子、布局宽高/隐藏键、候选栏文字样式、编码区样式、空格删除文案、菜单/数字行/侧栏取色、备份 | 2 |
| 3B | 皮肤渲染：贴图、动图、贴纸、探出 | 键帽贴图与整图覆盖、动图、贴纸层、顶部探出（容器与输入法窗口） | 3A |
| 4 | 设置页壳重构 | 交互键盘首页、四分区屏、路由与搜索索引合并、Cf 独有 17 个路由归位、选项按钮统一、保留跟随主题色 | 2、3A |
| 5 | 皮肤编辑器 A：外观面板 | 调色板、排版字体、贴图与整图覆盖、编码区样式面板、裁剪弹窗、贴纸编辑器、取色器 | 4 |
| 5B | 编码区皮肤渲染（低风险范围） | `PreeditTab`/`PreeditStripRow` 只读 `dockedPreedit` 的颜色/字号/字体/边框/底图；`PreeditLabel` 只读 `floatingPreedit` 的颜色/圆角/底图；不动几何与留行逻辑 | 5 |
| 6A | 皮肤编辑器 B：布局工作区页签 | `FrameAndSizePanel`、`Qwerty/T9/Fourteen/Section/CustomLayout/Number/Symbol/Stroke` 页签、单键几何、画笔（不含音效笔）接进分区「尺寸」「布局」 | 5 |
| 6B | 皮肤包、本地槽位与工具栏皮肤入口 | `StudioSkinPackageManager` 全量适配 + `StudioSkinPreviewAndSlots` + 分区里的导出/导入对话框 + 贴图面板导出入口恢复 + 工具栏 `SKIN` 按钮/皮肤选择面板 + 备份 `studio_saved_skins` | 6A |
| 7 | 单键音效面板 | 把视觉工坊的单键音效页签与格式刷接进编辑器（依赖 1 与 6A） | 1、6A |
| 8 | 悬浮语音小键盘界面 | `FloatingVoicePad.kt`（151KB）+ 几何 + 图标 + 完整偏好（38KB 版）；语音设置页的悬浮小键盘区；语音模式选择卡、模型空闲释放项 | 无（需先核语音底座接口） |
| 9 | 打字月报 | 月报页与统计入口、首页入口 | 4 |
| 10 | 首启引导融合 | CJ 五页卡片样式 + Cf 的启用/准备流程与推荐配置要点合并；功能亮点页 | 4 |
| 11 | 收尾 | 全量回归清单、寄存器复查（`tools/dex_registers.py`）、清理赞助/开屏类不迁入口 | 全部 |

## 第 4 单的「Cf 独有设置归位」清单

Cf 有、Cj 没有的路由（17 个），重构时必须继续有入口：

- 输入：辅助码（AuxCode）、日语输入（JapaneseInput）、插件源（PluginSources）
- 键盘：面板高度（PanelHeight）、工具栏排列（ToolbarArrange）、落点校准（TapFieldPanel）、按键手势（属 InputExperience 页，Cj 无）
- 手写：手写设置（Handwriting）、手写训练（HandwritingTraining）、手写贡献（HandwritingContribute）、滑行贡献（GlideContribute）
- 智能：性能设置（Performance）、错词报告（TypoReport）、屏蔽联想（BlockedAssociations）
- 词库：词库贡献（DictContribute）
- 剪贴板：分组（ClipboardGroups）
- 引导与反馈：设置向导（SetupGuide）、致谢（Credits）、反馈（Feedback）
- 另：Cf 首页的「按设备推荐配置」等自有入口不能丢

建议归位（可调）：

| Cf 独有 | 放到分区 |
| --- | --- |
| 面板高度、工具栏排列、按键手势 | 主键盘按键区 · 布局 / 功能 |
| 落点校准 | 主键盘按键区 · 功能（或独立入口保在「其他设置」） |
| 辅助码、日语输入 | 编码显示区 · 功能 / 语言相关 |
| 手写设置、手写训练、手写贡献、滑行贡献 | 主键盘按键区 · 布局（手写）/ 其他设置 |
| 性能设置、错词报告、屏蔽联想 | 其他设置 / 智能相关分区 |
| 词库贡献、插件源 | 词库、插件（都在首页双列卡片） |
| 剪贴板分组 | 候选栏与工具栏 · 工具栏 |
| SetupGuide、Credits、Feedback | 其他设置 / 关于 |

Cj 多出的路由：`Zone`、`KeyboardVisualStudio`、`KeyTips`、`FeatureHighlights`、`SetupWizardPreview`、`ExternalSchemaConfig`、`ExternalGlide`、`TypingMonthlyReport`，按需要并入。

## 每单边界要点

### 第 1 单 按键音效整套

- 新增 `settings/CustomKeySoundManager.kt`（1 行不改地复制自 cjime）与 `CustomKeySoundManagerTest.kt`。
- `FeedbackManager` 只摘音效侧：`resolveKeySoundStyle` 的 custom 分支、`selectSoundId`、`buildSoundAudioAttributes`、异步加载自定义样本、`KEY_CUSTOM_SOUND_REVISION` 监听热重载、`playKeySound(keyId=…)`、`performKeyPress*` 传 key、`maxStreams` 8、声音线程与迟到丢弃。
- 不碰：触感实现（`VendorHaptics`/`HapticTune`/`PerfProbe`）、`performKeyPressDownEffect` 的 `deleteTargetEmpty`、`clipboardCommitFeedback`、`KeyFeedbackType` 枚举、`KeyEffectSettingsViewModel`。
- `KeyEffectSettingsScreen`：音色由两卡改三卡，摘 `CustomKeySoundSettingsPanel` 与 `previewCustomSoundFile`；不带 `onOpenSingleKeySound` 的入口；单键音效不做。
- `BackupManager`：按 cjime 的做法加 `custom_key_sounds` 目录与偏好键；不整文件覆盖。
- 资源不动（两边 11 个 wav 字节一致），不加依赖。

### 第 2 单 皮肤数据层与渲染内核

- 直接复制：`KeyCustomStyleStore.kt`、`StudioSkinImageManager.kt`、`StudioFontManager.kt`、`StudioStickerLayer.kt`、`StudioAnimatedSkin.kt`、`UnifiedKeyOverlay.kt`、`StudioColorPicker.kt`、`StudioKeyboardGeometry.kt` 与对应测试。
- 另补了 `QwertyBottomRowWeights.kt` 里 Cf 缺的 `PanelAlignedBottomWeights` 与 `resolveAlignedBottomRowWeights`；`StudioKeyboardGeometry.kt` 里因 Cf 无 `languageKeyOnLeft` 收拢了语言键位置分支；为编译所需补了三处占位声明（`StudioSkinPackageManager.atomicReplaceFile` 占位、`KeyboardFormChip`、裁剪宽高比常量），后单搬入原文件时删除。
- `Fonts.kt` 的 studio 字体覆盖、`KeyboardGif`、`KeyboardBackdropHost` 不在第 2 单，分别在 3A / 3B 做。

### 第 3A 单 皮肤渲染：颜色、字体、几何、布局

- 在 `KeyboardView` 主键盘、`KeyboardLayout`、`T9KeyboardLayout`、`StrokeKeyboardLayout`、`NumberKeyboardLayout`、`SymbolKeyboardLayout`、`CandidatePage` 注入 `LocalKeyCustomStyleConfig`（Cj 共 8 处；Cf 无 `FloatingVoicePad`，那处留到第 8 单）。
- `rememberKeyboardVisualBundle` 注入自定义调色板（12 色槽覆盖），底部留白条、候选栏底色、毛玻璃面板透明度；`KeyboardPalette` 补 Cj 的 `resolveNeutralCandidateInputPalette`。
- `KeyButton`：取皮肤颜色（含透明键帽、自动反色字色、组批色 `_group_letter`/`_group_function`）、圆角、内边距。
- 布局：`KeyboardLayout` 的行高倍率、单键宽倍率、与面板列对齐、隐藏键；T9 / Stroke / Number / Symbol 布局的对应部分。
- `SpaceKeyButton`（自定义文案、图标开关、圆角）、`MenuBar`（皮肤色）、`NumberRow`、`SideRail`。
- `CandidateBar`：候选字号字重与候选颜色。编码区（贴底 / 悬浮）的皮肤样式段不做（Cf 与 Cj 的 preedit 体系不同，留到第 5 单统一映射）。
- `Fonts.kt`：把 Cj 的 `setStudioFontOverride` 与 studio 字体回退链摘入 Cf 的 `AppFonts`；Cf 现有 `initialize`/`loadCustomFonts` 行为保留；Cj 的方案字体绑定（`SchemaFontBinding`）Cf 没有，不带。
- 备份 `BackupManager`：`key_custom_styles_v1` 偏好键、`studio_skins`、`studio_fonts` 目录（`studio_saved_skins` 属第 6 单）。
- 不做：贴图 / 整图 / 动图 / 贴纸 / 探出（第 3B 单），`KeyboardGif` / `KeyboardBackdropHost` 的动图改造（第 3B 单），设置页，工具栏入口。

### 第 3B 单 皮肤渲染：贴图、动图、贴纸、探出

- `KeyButton` 键帽贴图：单键贴图的文件 / 裁剪 / 透明度、`UnifiedKeyOverlay` 的整图覆盖与单键贴图顺序（`uOvTop`）；`KeyboardView` 里 `UnifiedKeyOverlayHost` 的注册与提供。
- `KeyboardGif` 改用 `StudioSkinImageManager.detectAnimatedFile`；`KeyboardBackdropHost` 注入 `LocalStudioAnimatedSkinsRunning`；`CustomImageTheme` 的 `activeDisplayFile`/`activeDisplayVeil`（深浅共用皮肤对主题取色的影响）。
- 贴纸：`StudioStickerLayer` 进 `KeyboardView`；`FloatingKeyboardContainer` 加 `topOverhangDp` 与 `behindOverhangOverlay`/`frontOverhangOverlay`；`XimeInputMethodService` 的窗口高度与 `onComputeInsets` 顶线 / 触摸区；`PressBubbleLayer`、`SwipeBubble`、`CtrlShortcutKey`、`ExclusiveKeyGesture`、`HardwareKeyboardCandidateBar` 的皮肤取色钩子。
- 工具栏皮肤切换（`ToolbarButton.SKIN`、`OverlayRoute.SkinPicker`、`SkinPickerView`）依赖皮肤包的本地槽位，放到第 6 单一起做。

### 第 4 单 设置页壳重构

- 搬 `SpatialZoneSettingsScreen`（3020 行）与交互首页画布、四分区、页签；搬 `SettingsChoiceChip`/`ScrollableRowWithHint`、`StudioPanelCard` 等公共件。
- 首页改双列卡片，保留 Cf 独有入口与「按设备推荐配置」；路由并集、搜索索引合并（Cf 374 条要重挂到新路由，保留日语过滤与按键编辑器目标）。
- **主题不动**：`XimeTheme` 保持 Cf 的派生配色；不搬 CJ 的中性灰两张配色。
- `SettingsPageMotion` 用 Cf 版本（有预测性返回）。
- 不搬 CJ 的赞助入口、开屏、引导类业务模块。

### 第 5 单 皮肤编辑器 A：外观面板

- 搬 `StudioAppearancePanels`（调色板/排版字体/贴图与整图/编码区）、`StudioSkinEditorDialog`、`StudioStickerEditor`、`SkinAndKeyLookPanel`（Cj 的 `KeyboardVisualStudioScreen.kt` 534–836，主题材质那页）；依赖 `KeyboardFormChip` 的判定在 Cf 内自建等价物。
- 适配：Cf 无 `emojiSizeScale`（字体面板去掉该行）；`StudioSkinPackageManager` 仍是占位对象，只先补 `referencedSkinImageNames`/`referencedFontNames` 等面板引用到的纯函数；`SavedSkinSlotsCard` 与 `onExportSkin`/`onImportSkin` 属第 6 单，先不接或隐藏入口。
- 把第 4 单的「即将支持」占位替换成真面板（外观四子标签、编码显示区的编码区样式）。
- 编码区皮肤样式（`dockedPreedit`/`floatingPreedit`）的映射与渲染：Cf 的 preedit 样式是 bubble/line/block/strip，Cj 是 docked/bubble/line。先定映射（floating↔bubble，docked↔block/strip）再接到 `CandidateBar` 的对应段，保留 Cf 现有四种样式行为；若映射会造成行为回归，只接面板与预览，渲染停手并回报说明。
- 顺手修第 4 单留的两个搜索锚点 TODO（图标设置、双拼键位提示）；若「完整主题与外观设置」（`theme?detailed=true`）的内容已被主题材质覆盖，可移除该出口。
- 不搬注音角标页签（与皮肤无关）。

### 第 5B 单 编码区皮肤渲染（低风险范围）

- 只做两处：`PreeditTab`/`PreeditStripRow` 读 `dockedPreedit` 的颜色/字号/字重/字体/边框色/背景图与透明度（高度、圆角、缺口、留行逻辑不动）；`PreeditLabel` 读 `floatingPreedit` 的颜色/透明度/圆角/背景图/文字样式（模糊区、稳定窗口、编辑条不动）。
- `block` 与 `strip` 是否拆配置暂定不拆（两者共用 `dockedPreedit`），若要拆会动 `appearance.json` 契约，到时另定。

### 第 6A 单 皮肤编辑器 B：布局工作区页签

- 搬 `KeyboardVisualStudioScreen` 的 `FrameAndSizePanel`、各页签（`QwertyStudioTab`、`T9StudioTab`、`FourteenStudioTab`、`SectionLayoutStudioTab`、`CustomLayoutStudioTab`、`NumberKeyboardStudioSection`、`SymbolKeyboardStudioSection`、`StrokeKeyboardStudioSection`）、单键几何面板、画笔（不含音效笔）。
- 接到分区「尺寸」「布局」标签，替换第 4 单的占位。音效笔/单键音效页签属第 7 单，先不接。
- `ZhuyinCornerStudioTab`（注音角标）与皮肤无关，不搬。

### 第 6B 单 皮肤包、本地槽位与工具栏皮肤入口

- 搬 `StudioSkinPackageManager`（2249 行）全量适配：去掉 `FloatingVoicePadPreferences` 完整版与 `emojiSizeScale` 的引用，`CustomKeySoundManager` 相关在第 7 单合入后接；删掉 `StudioFontManager.kt` 末尾的占位对象。
- `StudioSkinPreviewAndSlots`、分区屏里的 `ZonePackageExportDialog`/`ZonePackageImportDialog`、贴图面板的导出/导入入口恢复。
- 工具栏 `SKIN` 按钮、`OverlayRoute.SkinPicker`、`SkinPickerView`、`SkinIcons`、`KeyboardView`/`KeyboardPage` 挂载；备份补 `studio_saved_skins`。

### 第 7 单 单键音效面板

- `PerKeySoundPanel`、`KeySoundBrush`/格式刷，接进第 6 单的页签结构。

### 8 悬浮语音小键盘界面

- 搬 `FloatingVoicePad.kt`、`FloatingVoicePadGeometry.kt`、`VoicePadIcon.kt`、完整的 `FloatingVoicePadPreferences.kt`（38KB 版，含形态/位置/皮肤/四向动作）。
- 语音设置页补 `FloatingVoicePadSettingsSection`；语音模式选择卡、模型空闲释放项。
- 修正：Cf 现有 `FloatingVoicePadPreferences` 只有横竖屏活跃标记（键名与 Cj 一致），需以 Cj 完整版替换，确认活跃标记两个键的语义不变。

### 第 9 单 打字月报

- `TypingMonthlyReportScreen` + 计算器 + 首页入口。

### 第 10 单 首启引导融合

- 把 CJ 的五页卡片向导样式（横滑、每页当场调）与 Cf 的启用/准备流程合并；推荐配置要点进第二到四页；功能亮点页按需；不搬 CTRL 赞助/开屏。

### 第 11 单 收尾

- 全量测试、`tools/dex_registers.py` 复查（阈值 240）、清理不迁入口、补一份迁移记录。

## 包格式兼容（导入 Cj 的皮肤包、音效包）

两边的包格式是同一套：皮肤包 `formatVersion = 1`（`manifest.json` + `style.json` + `appearance.json` + `voice_pad_skin.json` + `custom_layouts.json` + `key_sound_pack.zip` + `skins/` + `fonts/`），自定义布局 `formatVersion = 3`，音效包 `version = 2`。规范在 `cjime/docs/guides/视觉工坊皮肤包、外部皮肤迁移与自定义布局音效规范.md`。

- **音效包**：第 1 单完成后即可直接读，管理器、校验、体积限制、旧式简化 zip 兼容都是整文件复制。
- **皮肤包**：第 3、6 单完成后可读；`style.json` 读写的是同一份 `KeyCustomStyleStore`；`skins/`、`fonts/` 目录与限制一致；主题 ID 列表、六种键帽形状、有符号 ARGB 整数、裁剪对象 `{s,x,y}` 两边一致。

导入 Cj 包时要在第 6 单适配的几处（以两边现码核对）：

| 字段 | Cj | Cf | 处理 |
| --- | --- | --- | --- |
| `appearance.json` 的 `preeditStyle` | `docked` / `bubble` / `line` | `bubble` / `line` / `block` / `strip`（`left` 为旧值） | `docked` 在 Cf 没有对应常量，需定它落到 `block`（贴边方块）还是 `strip`（顶上一行）；可优先 `strip` 或 `block`，写进映射表 |
| `emojiSizeScale` | 有（`0.75..2.2`） | 无 | 忽略该字段，不改偏好 |
| `customBgDarkSeparate` / `customBgDarkFile` | 有深色独立背景图 | 无 | 忽略，导入后只有浅色图 |
| `custom_layouts.json` 的 `symbols` | 存在布局 JSON 里（`up.<key>` / `down.<key>`） | 布局解析只读 `id`/`name`/`rows`/`redVowels`/`redMoved`/`widths`/`source`；角标改动存在设置里（`custom_layout_symbols_<layoutId>_up.<key>`） | 导入布局时把 `symbols` 转到 `CustomLayoutSymbols` 的键格式；布局本体（formatVersion 3）Cf 能直读（Cf 已到 4，多一个 `source` 字段，读旧值为空、行为同旧） |
| `voice_pad_skin.json` | 有 | 第 8 单前无 | 第 8 单前导入要跳过该段；之后照 Cj 应用 |
| `visualStyle` | 只 `ORIGINAL` / `NEON` | 另有 `GLASS` / `FACET` | 导入 Cj 包安全；Cf 导出给 Cj 时要把后两项降级 |

## 执行状态

- 第 1 单：已完成，分支 `hana/key-sound`（1519047c6 + 修正 6924094c6）。备份未加「本机媒体引用键」集合，因为 Cf 现没有 Cj 的「基础设置 / 外观媒体」恢复拆分，音效索引与文件同进同退；第 3A 单皮肤媒体备份时再议。单键音效提示条改为只在 `onOpenSingleKeySound != null` 时显示。
- 第 2 单：已完成，分支 `hana/skin-core`（48bb231df）。
- 第 3 单拆为 3A（颜色、字体、几何、布局）与 3B（贴图、动图、贴纸、探出）。3A 已完成，在 `hana/skin-render`（47f46caef，基于 hana/skin-core）。3B 已完成，在 `hana/skin-overlay`（75c655400，含 Shift 键皮肤补齐）。
- 第 4 单：已完成，分支 `hana/settings-shell`（cc0bcdd10）。`KeyboardResize` 保留独立编辑器路由；`theme?detailed=true` 临时出口留到第 5 单后清；旧 `LayoutDisplaySettingsContent`/`KeyEffectSettingsContent` 文件留到第 11 单清。
- 第 5 单：已完成，分支 `hana/skin-editor-a`（ee1ef1110）。编码区渲染按回报意见停手，单列 5B。`themeDetailed()` 保留（图标设置与配色方案预览卡还在那里）。
- 第 6A 单：已完成，分支 `hana/skin-tabs`（1b516f823）。布局工作区七个页签 + 尺寸面板 + 单键几何 + 皮肤画笔已接；Cf 数据层缺的 Cj 能力（Ctrl 绑定、底排标点覆盖、按布局作用域滑动动作、数字行槽位、扩展布局段符号表、快捷动作图标、中英文角标同步）跳过。单键音效留 `TODO(迁移第7单)`。
- 第 6B 单：已完成，分支 `hana/skin-pkg`（28eeda4d3 + 1dc018664，基于 hana/skin-tabs）。皮肤包管理、本地保存位、导入导出对话框、贴图面板入口、工具栏皮肤切换、备份 `studio_saved_skins` 已接；语音窗皮肤（第8单）、音效包（合入第1单后接）、emoji 字号、深色独立背景图跳过。皮肤包导入的 `preeditStyle` 映射：docked↦block，导出 block/strip↦docked。
- 第 5B 单：已完成，分支 `hana/preedit-skin`（1e8bccbda）。编码区贴边/整行读 `dockedPreedit` 的颜色字号字重字体边框底图，气泡读 `floatingPreedit` 的文字色/透明度/文字样式/底图；几何与留行未动。
- 第 7 单：已完成，分支 `hana/key-sound-editor`（合并 aa1a7125b + d1108f44d，基于 hana/preedit-skin）。已合入 hana/key-sound；分区屏按键音效页、单键音效面板与画笔、皮肤包音效包、纯音效包导入均已接。数字键盘单键音效锚点用 `5`（Cf 实际 keyId）。`迁移第7单` 标记清零。
- 第 8 单：已完成，分支 `hana/voice-pad`（f0297f9f0）。悬浮语音小键盘组件+几何+图标、完整偏好（680 行）、键盘挂载、语音设置页三块（语音模式卡、模型空闲释放、悬浮小键盘设置区）、工具栏 `VOICE_PAD` 入口、皮肤包 `voice_pad_skin.json` 已接。
- 第 9 单：已完成，分支 `hana/monthly-report`（40e4da5a5）。月报计算器与页面、路由、统计页入口、首页卡片、搜索、自动弹窗已接；Cf 统计层无按月分桶，二层画像（作息/输入方式/纠错类型/易错键对）未搬；服务工具栏提醒未做（Cf 无该通道）。
- 第 10 单：已完成，分支 `hana/onboarding`（0dfb99a25 + 修正 3a882f48b，基于 hana/monthly-report）。五页卡片向导、老人包原向导、Cf 准备/重试/日志/跳过检测/迁移入口/vivo 兜底、推荐配置引导保留；功能亮点页接到向导与关于页；打字试用层接入。并修正第 9 单遗留的 `settingsSearchTitleAnchor` 未定义（改用 `settingsSearchAnchor`）。
- 第 11 单：待定（需要先获得合并与构建授权）。
