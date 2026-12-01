# 预编译原生库

这里放构建需要、但不在本仓库源码里编译出来的原生库。目录约定是 `tools/prebuilt/<库名>/<ABI>/`。

二进制本身不进版本库：本仓库按 F-Droid 可重复构建的要求处理，来源不明或无法从源码复现的二进制会被扫描拦下。因此只提交这份清单，二进制留在各机器本地。新克隆的仓库里这些目录是空的，构建会按下面的下载方式自行补齐，补不齐时按清单里的说明处理。

构建任务的查找顺序：`-P` 参数指定的目录、对应的环境变量目录、仓库里的 `tools/prebuilt/<库名>`。

## libcytranslate.so / cytranslate

- ABI：arm64-v8a
- SHA-256：`a95f931495a5e87e5af29b04b7fbee09ce7fce2231c5c1e86c2363b3a99eb252`
- 来源：slimt 引擎加 `tools/offline_translate/cytranslate.cc` 的 JNI 入口，取自 1.15.108 官方 arm64 安装包内的同名库（打包时已 strip）
- 重建：`tools/offline_translate/build-android.sh`，需要 slimt 源码、CMake 与 NDK
- 下载：无。发布页上的同名资产已返回 404，这条路径目前是断的
- 现状（2026-12-01）：本机这一份是唯一副本，删掉之后构建不会失败，只会打一句警告并以「无离线翻译」继续，问题很难被发现
- 恢复：从任一含该库的历史安装包里解出来，用上面的哈希核对后再放回本目录

## libCyAzooKey.so / azookey

- ABI：arm64-v8a、armeabi-v7a、x86_64（Swift 没有 32 位 x86 的 Android 目标）
- SHA-256：
  - arm64-v8a `16907c1acf748d8b0b731106fcc65c07d70f72eb04d6a5430718b39604b53b50`
  - armeabi-v7a `01f5b76a443b22993de965aa3c4d0eeca67afb1b087451ca9b7bc585cd318f19`
  - x86_64 `6589da4104294f49b430b1a65000b6e6a064841298bad6ef9303ebc3518287dc`
- 来源：日语转换引擎，随日语插件按需下载
- 重建：`tools/azookey/build-android.sh`
- 下载：发布页与魔搭上的 `japanese-engine-azookey-<哈希前八位>-<ABI>.tar.bz2`，构建任务会自动取
- 现状：可下载，删掉只会多一次下载

## 同一个目录里的其他资源

`azookey` 目录下还会出现 `azookey-louds-mozc-<哈希前八位>.zip`，是日语词典合并时用的 Mozc 附加词表。它同样属于可下载资源，构建任务会自己去取。

## 不在这里的原生库

- 应用模块的 `jniLibs`：onnxruntime 四个架构（由官方 AAR 解出，可重新下载）；讯飞引擎（只有 arm64，没有重建脚本也没有下载来源，是本机唯一副本，删掉无法恢复）
- 构建时由 CMake 现编：Rime 桥接、ONNX 环境、手写识别、CyLM 解码、CPU 测速
- 依赖带入：OpenCV、sherpa、onnxruntime 的 JVM 绑定、androidx 的辅助库
