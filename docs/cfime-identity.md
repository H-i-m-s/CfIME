# CfIME：对外身份记录

决策日期：2026-11-29。结论：对外品牌为 **CfIME**，安装身份 `com.sss.cfime`；源码 namespace 与内部标识一律不动。

CfIME 是 [CyIME](https://github.com/Cyletix/CyIME)（[Cyletix](https://github.com/Cyletix) 维护）的分支，更上游是 [Xime](https://github.com/ximeiorg/Xime)。维护者 GitHub 账号 `H-i-m-s`。上游自身的命名决策见 [cyime-identity.md](cyime-identity.md)，那份保持原样，不改写历史。

## 已改

- `app/build.gradle.kts` 的 applicationId 与 `AndroidManifest.xml` 中本应用的组件全限定名；产物名前缀 `CfIME-<版本>[-full]-<abi>.apk`。
- 输入法标签、设置/关于/鸣谢/引导等界面文案，以及 `app/src/main/assets/i18n/en.tsv` 里对应的英文行；关于页的作者、源代码、使用文档入口与依赖列表。
- 导出物命名：备份、配置、词库、剪贴板、字幕目录、相册目录。
- 更新通道：安装包走维护者自己的仓库（GitHub `H-i-m-s/CfIME` 与魔搭 `TensorFlow/cfime-app`）；模型、词库、插件商店仍用原作者的地址。
- 安装包签名白名单追加本机证书。
- 三份 README、fastlane 元数据、Issue 模板，以及发布脚本里对外可见的 Release 标题与说明首行。

## 有意保留

- 源码 namespace 与包路径（`com.kingzcheung.xime.*`）、类名。
- 持久化与运行期标识：SharedPreferences、Room 数据库名、keystore 别名、rime 用户目录、`xime.yaml` / `xime.custom.yaml`。
- 插件 ID、Rime 方案 id 与 `app/data/cyime_*.lua`。
- 剪贴板同步协议：NSD 服务前缀、证书主体、报文 `source`、`cyime-nearby-v1`、`cyime://pair`。
- 模型与商店的下载地址、User-Agent 与 `X-CyIME-*` 请求头、手写与词库贡献的上传端点（贡献仍进上游）。
- 日志 TAG、线程名、Trace 名、wakelock 名。
- 许可证与上游署名；`docs/cyime-identity.md`、`docs/releases/*.md` 等历史记录。

## 后果

- Android 视为独立应用：可与 CyIME（`com.cyletix.cyime`）和更早的 `com.kingzcheung.xime` 并存安装，旧版数据不自动继承，输入法要在系统设置里重新启用。
- 旧的字幕目录 `下载/CyIME字幕` 不再被列出，新的写入 `下载/CfIME字幕`。
- 旧备份与旧剪贴板 markdown 仍可导入：文件内容格式与 `name: cyime_export`、`GENERATED_MARK` 均未变。

## 待办

- 应用图标与工具栏 Logo 仍是继承来的那一套，未换；换图前不放商店截图与图标资源（见 [fastlane 说明](../fastlane/metadata/android/README.md) 与 [TRADEMARKS.md](../TRADEMARKS.md)）。
