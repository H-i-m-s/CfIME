# CfIME

Android 平台的输入法应用，基于 Rime 输入引擎构建。技术栈为 Kotlin 与 Jetpack Compose。工程包含两个 Gradle 模块：`:app` 为主体应用，`:plugin-core` 提供插件接口与 Lua 运行时。

## 回复方式

默认假设读者不了解实现细节。回答以通俗语言展开，不出现文件名、函数名、参数名、类名等标识符。解释机制时说明它解决什么问题、会带来什么影响，用具体例子代替术语；需要讲清的环节要讲完整，不能因为回避术语而含糊带过。
回答要层次清晰、条理分明，如使用有序列表、无序列表等

仅当用户明确要求查看实现、贴出代码或定位到具体位置时，才给出标识符与路径。本节约束的是对用户的回复，本文档自身仍按技术说明书写。

## 构建与测试

以下命令只在 main 分支下执行。

| 用途 | 命令 |
| --- | --- |
| 编译 | `./gradlew assembleDebug --quiet` |
| 日常构建 R8 包 | `./gradlew assembleRelease -Pcyime.abi=arm64-v8a` |
| 测试 | `bash run_tests.sh`（默认 fast 档，按改动选择相关测试包） |
| 全量测试 | `bash run_tests.sh full` |
| 正式出包 | `packager.cmd build --preset 轻量发布包` |

日常构建走 `release` 变体，由 R8 完成代码压缩与资源裁剪。附带 `-Pcyime.abi=arm64-v8a` 只编译单一架构，可省去四分之三的编译时间与中间文件；生成正式包时省略该参数，四个架构一起出。

### 性能探针只进测试包

三个纯调试的性能探针（按键分段计时、启动分段计时、抬手到上屏延迟）不放在主源码目录，而是一份源码两份实现：

- 真实实现：`app/src/probe/java`
- 空实现：`app/src/noprobe/java`，类名、方法名、常量与真实实现一一对应，函数体为空，开关是编译期常量假

构建时二选一，判断条件是 Gradle 属性 `cyime.perfProbe`：

| 情况 | 编译哪份 |
| --- | --- |
| 不传属性（默认，日常构建、正式发布） | 空实现，字节码里没有探针 |
| `-Pcyime.perfProbe=true` | 真实实现，自己量性能时显式打开 |

打包器只在 `装到我的设备` 预设显式传入 `-Pcyime.perfProbe=true`；公开发布、老人包/朋友包、只出包不安装以及绕过打包器手动构建的正式包都是无探针的。

改探针时必须两份同时改：在真实实现里加成员后，空实现要同步加同样的声明，否则正式包构建会失败。

验证办法是直接读字节码，不看配置：把 APK 里的 `classes*.dex` 按 ASCII 读成文本，搜 `PerfProbe`、`StartupProbe`、`KeyLatencyProbe`。类名在 dex 字符串池里一定存在，搜不到就是类被删了。

九键算法回放命令为 `python tools/ime_lab/t9_replay.py run --output <目录>`。该工具以固定语料回放九键输入，逐键记录首选结果、候选名次与耗时，并可通过 `compare` 子命令与基线比对。全部在本地完成，无需构建。

## 寄存器上限

release 包经 R8 处理后，方法会被内联合并、重写，实际占用多少个寄存器与源码的写法没有对应关系，得重新量。dex 指令的寄存器号只有 8 位，单个方法最多用 v0-v255；越过后不会在编译时报错，打包器会把第 256 号寄存器写进只认 8 位的指令，运行时字节码校验失败，进程直接崩。

任何方法或可组合函数到 245 个寄存器就停下来先拆，不要等到 256。留出的十来个是给后续修改的余量，不属于当前这次。

复查办法：解出 APK 里的 classes.dex，用 SDK 里的 dexdump 加 `-d` 读目标方法，方法头的 `registers` 就是寄存器数。SDK 在 `C:\Android\Sdk`，dexdump 在 `build-tools\36.0.0` 下。

日常复查直接用仓库里的 `tools/dex_registers.py`，它只读 dex 的方法头，整个包 0.2 秒：

```
python tools/dex_registers.py <APK 路径> [--threshold 240] [--top 20]
```

有方法达到阈值时退出码为 1，并列出违规清单。出包流程已经调它，正式出包时会拦下超限的包。要看某个方法在源码里对应哪一段时，再用上面的 dexdump 办法反查。

## 关键约束

`namespace` 为 `com.kingzcheung.xime`，`applicationId` 为 `com.sss.cfime`。两者不同属有意设计，修改 namespace 或包路径会使既有用户的升级被识别为另一应用，应用数据随之丢失。

版本号以 `app/build.gradle.kts` 为唯一来源，打包器从此处读取并据此提升。

执行 `gradlew clean` 后，下次构建需从零开始，原生依赖与词库均需重新下载。

仓库路径含空格，或通过 `subst` 映射盘符时，CMake 与 NDK 的路径处理将失败。

## 三个项目的区分

| 简称 | 仓库 | 本地 | 是什么 |
| --- | --- | --- | --- |
| Cy | Cyletix/CyIME | 挂在 Cf 里作 `upstream` | 上游 |
| Cf | H-i-m-s/CfIME | 当前工作目录 | 本项目 |
| Cj | onlyjco/CJIME | `cjime/` | 别人的分支，只参考 |

三者源码包名相同，都从更早的 Xime 继承，只能靠 remote 区分。

Cj 与 Cf 是兄弟，都从 Cy 分出。提「上游」只指 Cy。

## 派单与提交

代码实现交给代码手完成。复杂的任务拆成多单，一次只派一单，上一单验收通过并提交 Git 之后，再派下一单。

验收的依据是代码手返回的说明、改动的文件与完成的实现是否与派发要求一致，不以编译或测试是否通过作为验收标准。

每单在派发时写明范围与验收标准，便于独立判断完成与否。

功能改动在 `.hana/worktrees/<名称>` 对应的分支中完成，并在该分支内提交。分支任务的产出是代码改动本身，不包含合并、编译、构建或测试。不得在`.hana/worktrees/<名称>` 下进行任何编译、测试、构建

合并到 main、在 main 上执行构建与测试、对外发布，均为独立动作，仅在用户明确要求时进行。用户未提出时，改动停留在分支内。

单次提交仅包含一个功能改动。

工作树中可能存在其他会话尚未提交的改动，不应覆盖或还原。

## 领域模型

语言、输入方案与键盘布局为三个独立概念，按组合方式建模，产品层对应 `InputProfile`。手写与语音属于 `InputMode`，不视为语言。

## 参考资料

- [CONTRIBUTING.md](CONTRIBUTING.md)：贡献流程
- [docs/packaging.md](docs/packaging.md)：当前发布状态
- [docs/perf/README.md](docs/perf/README.md)：打字性能的测量方法、经验与历史记录，脚本在 `tools/perf/`
- `_refs/`：参考项目副本，不纳入版本控制
- 插件开发文档：https://ime.ximei.me/plugins/PLUGIN_DEVELOPMENT_GUIDE
