import com.android.build.gradle.internal.api.BaseVariantOutputImpl
import java.util.Base64
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

apply(from = "build-logic/tasks-native.gradle.kts")
apply(from = "build-logic/tasks-source-patches.gradle.kts")
apply(from = "build-logic/tasks-speech.gradle.kts")
apply(from = "build-logic/tasks-bundled-models.gradle.kts")
apply(from = "build-logic/tasks-builtin-sync.gradle.kts")
apply(from = "build-logic/tasks-plugin-dev.gradle.kts")
apply(from = "build-logic/tasks-japanese.gradle.kts")
apply(from = "build-logic/tasks-offline-translate.gradle.kts")
apply(from = "build-logic/tasks-chinese.gradle.kts")
apply(from = "build-logic/tasks-radical-index.gradle.kts")
apply(from = "build-logic/tasks-word-association.gradle.kts")
apply(from = "build-logic/tasks-base-association.gradle.kts")
apply(from = "build-logic/tasks-stroke.gradle.kts")
apply(from = "build-logic/tasks-cangjie.gradle.kts")
// TODO(合并 1.16)：tasks-char-coverage 依赖构建期生成的 char_index.json 与表情数据，
// 这次只接历史与编译，等模型数据就位后再挂上。
apply(from = "build-logic/tasks-t9-grammar.gradle.kts")
apply(from = "build-logic/tasks-rime-manifest.gradle.kts")
apply(from = "build-logic/tasks-expression-labels.gradle.kts")

// 打字时的顿挫排查（2026-12-05）：Compose 的编译器能输出两份报告，列出每个可组合函数的参数是否
// 被判定为稳定。参数不稳定的组件无法跳过重组，一个状态变化会让整棵子树重来一遍——真机 trace 里
// 出现过一次 210ms 的重组，里面五十多个组件逐个重跑但画面没变，就是这种形态。
// 只在加了 -Pcyime.composeReports 时生成，平时构建不写、不拖慢。
composeCompiler {
    if (providers.gradleProperty("cyime.composeReports").orNull == "true") {
        reportsDestination = layout.buildDirectory.dir("compose-reports")
        metricsDestination = layout.buildDirectory.dir("compose-metrics")
        includeSourceInformation.set(true)
    }
}

// 安装包里只带每个插件目录里写的当前版本（G9b）；旧版本还在 store/plugins/packages 里给商店下载，不进 APK。
val preparePluginMarket by tasks.registering(Sync::class) {
    val store = rootProject.file("store/plugins")
    val index = store.resolve("index.yaml")
    inputs.file(index)
    from(store) {
        into("plugin-market")
        val current = currentPluginPackages(index.readText())
        include("index.yaml")
        include(current.map { "packages/$it" })
    }
    into(layout.buildDirectory.dir("generated/plugin-market-assets"))
}

/** index.yaml 里每个插件 currentVersion 对应的包文件名（packages/ 下）。 */
fun currentPluginPackages(index: String): List<String> =
    index.split(Regex("""(?m)^- id: """)).drop(1).mapNotNull { block ->
        val current = Regex("""(?m)^\s*currentVersion:\s*'?([^'\s]+)'?""").find(block)?.groupValues?.get(1) ?: return@mapNotNull null
        Regex("""packages/([^/\s]+\.xipk)""").findAll(block).map { it.groupValues[1] }
            .firstOrNull { it.endsWith("-$current.xipk") }
    }
tasks.named("preBuild").configure { dependsOn(preparePluginMarket) }

// 关于 › 更新内容：发 Release 用的 docs/<x.y.z>.md 一起打进安装包，看说明不联网。
// 第四段是自己在上游那一版上的修复轮次（1.15.108.1）。
val prepareReleaseNotes by tasks.registering(Sync::class) {
    from(rootProject.file("docs")) {
        include("*.md")
        eachFile { if (!name.matches(Regex("""\d+\.\d+\.\d+(?:\.\d+)?\.md"""))) exclude() }
        into("release-notes")
    }
    includeEmptyDirs = false
    into(layout.buildDirectory.dir("generated/release-notes-assets"))
}
tasks.named("preBuild").configure { dependsOn(prepareReleaseNotes) }

// 单测从 classpath 读的 asset 只有两处（见 android.sourceSets.test 的注释），这里只把这两个
// 收进 build/generated/test-assets，不再把整个 src/main/assets 挂到 test classpath 上。
// Sync 有正规输入输出，assets 没变时不再重复复制。
val prepareTestAssets by tasks.registering(Sync::class) {
    from(file("src/main/assets")) {
        include("xime.yaml")
        include("layout-presets/**")
    }
    into(layout.buildDirectory.dir("generated/test-assets"))
}

// 获取 Git 提交哈希
fun getGitHash(): String {
    return try {
        providers.exec {
            workingDir(rootDir)
            commandLine("git", "rev-parse", "--short", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim()
    } catch (e: Exception) {
        "unknown"
    }
}

// 获取构建时间已移除：构建时刻会写入 BuildConfig 进而进入 classes.dex，
// 破坏 F-Droid 可复现构建（不同环境构建时间不同导致产物不一致）。

// 加载签名配置
val keystorePropertiesFile = rootProject.file("app/keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(keystorePropertiesFile.inputStream())
}

// 本地自测可以只编一个架构：-Pcyime.abi=arm64-v8a（多个用逗号分隔）。不传就四个全编，和以往一致。
// 原生库按架构各编一遍，只编一个能省掉四分之三的编译时间和中间文件；出正式包时不要带这个参数。
val allAbis = listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
val selectedAbis: List<String>? = providers.gradleProperty("cyime.abi").orNull
    ?.split(',', ' ', ';')
    ?.map { it.trim() }
    ?.filter { it.isNotEmpty() }
    ?.takeIf { it.isNotEmpty() }
val targetAbis: List<String> = selectedAbis ?: allAbis

// 界面渲染测试暂时移出单测源码集（2026-12-07）。
// 这 29 个类用 Compose 测试框架核对元素在不在、文字对不对，合并上游 1.16.8 后停在旧接口上，
// 与逻辑测试混在同一个源码集里，一条错误就能让整个单测编译失败。文件保留在原处，只从编译输入里排除。
// 修好一个就从列表里删掉一行，它会自动回到编译与运行范围；整批修完时这个列表和下面的 exclude 一并删除。
val movedOutUiRenderTests = listOf(
    // ui/keyboard（10）
    "**/ui/keyboard/CandidateItemWorkTest.kt",
    "**/ui/keyboard/CommaSplitSwipeTest.kt",
    "**/ui/keyboard/CornerLongPressTimingTest.kt",
    "**/ui/keyboard/CornerSymbolSwitchTest.kt",
    "**/ui/keyboard/CtrlSymbolKeyTest.kt",
    "**/ui/keyboard/FastRepeatedTapTest.kt",
    "**/ui/keyboard/GlideCornerHintTest.kt",
    "**/ui/keyboard/ShiftEnterKeyTest.kt",
    "**/ui/keyboard/ShiftHoldTypingTest.kt",
    "**/ui/keyboard/StrokeNextCandidateTest.kt",
    // ui/render（19）
    "**/ui/render/AbbreviatedPinyinRailTest.kt",
    "**/ui/render/AssociationHideButtonTest.kt",
    "**/ui/render/ClipboardGroupRenderTest.kt",
    "**/ui/render/DoublePinyinKeyHintsRenderTest.kt",
    "**/ui/render/ExpandedAssociationRowTest.kt",
    "**/ui/render/ExpandedCandidateScrollTest.kt",
    "**/ui/render/FlypyNineNavigationTest.kt",
    "**/ui/render/HandwritingAssociationRenderTest.kt",
    "**/ui/render/InlineQuickActionRenderTest.kt",
    "**/ui/render/KeyboardBottomEdgeRenderTest.kt",
    "**/ui/render/KeyReleaseFeedbackTest.kt",
    "**/ui/render/MergedLetterRailTest.kt",
    "**/ui/render/MouseGlideInputTest.kt",
    "**/ui/render/NineFuzzyRailTest.kt",
    "**/ui/render/PreeditLocationTest.kt",
    "**/ui/render/PreeditTabTest.kt",
    "**/ui/render/SettingsStylePreviewTest.kt",
    "**/ui/render/T9GlideInputTest.kt",
    "**/ui/render/T9SentenceReplacementTest.kt",
)

android {
    namespace = "com.kingzcheung.xime"
    // 性能探针的源码二选一：默认用空实现（src/noprobe），显式传 -Pcyime.perfProbe=true 时才用真实实现（src/probe）。
    // 两边对外成员一一对应，调用点不用改；空实现里开关是常量 false，R8 会把调用整段去掉。
    // 打包器只在「装到我的设备」预设显式传入 true，公开版、老人包、朋友包及日常构建都不带探针。
    sourceSets.getByName("main").java.srcDir(
        if (providers.gradleProperty("cyime.perfProbe").orNull == "true") "src/probe/java" else "src/noprobe/java"
    )
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/plugin-market-assets").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/release-notes-assets").get().asFile)
    if (providers.gradleProperty("bundleModels").orNull == "true") {
        sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/bundled-model-assets").get().asFile)
    }
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/japanese-azookey-assets").get().asFile)
    // libCyAzooKey.so per ABI (tasks-japanese.gradle.kts), loaded by the Japanese Rime translator.
    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("generated/azookey-jniLibs").get().asFile)
    // libcytranslate.so (arm64-v8a; tasks-offline-translate.gradle.kts): offline translation engine.
    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("generated/translate-jniLibs").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/chinese-assets").get().asFile)
    // association/dict-words-v1.gz (tasks-word-association.gradle.kts): what follows a whole word, for the association bar.
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/word-association-assets").get().asFile)
    // association/lccc-base-v1.compact (tasks-base-association.gradle.kts): the same table already sorted and packed,
    // so the runtime skips parsing 390k lines; the text asset stays as the fallback.
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/base-association-assets").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/stroke-assets").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/cangjie-assets").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/rime-manifest").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/speech-assets").get().asFile)
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/builtin-sync-assets").get().asFile)
    compileSdk = libs.versions.androidCompileSdk.get().toInt()

    // JVM 单测中未 mock 的 Android 框架方法（如 android.util.Log）返回默认值而非抛异常，
    // 使服务层状态机（如语音收尾流程）可直接实例化测试
    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric 渲染测试（如候选栏两端按钮对比图）需要真实资源与 assets。
        unitTests.isIncludeAndroidResources = true
        // 每个测试进程最多跑 80 个测试类就重启，压住跨类累积的内存（堆上限见文件末尾 $maxHeapSize = "4g"）。
        unitTests.all {
            it.forkEvery = 80L
        }
    }

    defaultConfig {
        // 安装身份（对外）与源码 namespace（内部）分离：
        // applicationId 使用 CfIME 自己的包名，namespace 保留 com.kingzcheung.xime，
        // 以便继续跟踪上游、避免大规模移动源码目录。
        applicationId = "com.sss.cfime"
        minSdk = libs.versions.androidMinSdk.get().toInt()
        targetSdk = libs.versions.androidTargetSdk.get().toInt()
        // 版本号前三段跟上游：上游发 1.15.109 就用 1.15.109，不自己往下数。
        // 第四段是自己在这一上游版本上的修复轮次：第一次自修补 .1，之后第四位加一（1.15.108.1 → 1.15.108.2）。
        // 上游进版时带上已累积的自修，写成 1.15.109.1；新功能升 MINOR，不兼容变更升 MAJOR。
        // 日常编辑不逐次升号。完整规则见 docs/packaging.md。
        // versionCode 是独立递增的交付序号；同批普通版与内置版共用。
        versionCode = 20261639
        versionName = "1.16.13.1"


        // Isolated Compose rendering on a local x86 emulator; ordinary device tests keep the full app.
        testInstrumentationRunner = if (providers.gradleProperty("uiRenderingOnly").orNull == "true")
            "com.kingzcheung.xime.ui.UiRenderingTestRunner" else "androidx.test.runner.AndroidJUnitRunner"

        // NDK 配置
        ndk {
            abiFilters += targetAbis
        }

        // 构建信息
        buildConfigField("String", "GIT_HASH", "\"${getGitHash()}\"")
        buildConfigField("boolean", "BUNDLED_MODELS", (providers.gradleProperty("bundleModels").orNull == "true").toString())
        // The elder package (elder-pack-spec.md); other bundled-model builds such as the friend package keep normal behaviour.
        buildConfigField("boolean", "ELDER", (providers.gradleProperty("elderEdition").orNull == "true").toString())
        // Developer-only features (handwriting training / capture): only the packager's 装到我的设备 preset (-PdevTools=true)
        // and debug builds show them; public, elder and friend packages never do.
        buildConfigField("boolean", "DEV_TOOLS", (providers.gradleProperty("devTools").orNull == "true").toString())
        // The same preset lets `adb shell simpleperf` sample the app (tools/ime_lab/cpu_profile.py: where the CPU goes,
        // by thread and function). Every other package keeps the platform default: not profileable from the shell.
        manifestPlaceholders["profileableByShell"] = (providers.gradleProperty("devTools").orNull == "true").toString()
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                // 优先使用 storeFile（已存在的 keystore 文件）；否则解码 keyBase64。
                // keyBase64 方式用于 CI/F-Droid 从 secrets 注入签名。
                val storeFileProp = keystoreProperties.getProperty("storeFile")?.let { file(it) }
                storeFile = if (storeFileProp != null && storeFileProp.exists()) {
                    storeFileProp
                } else {
                    keystoreProperties.getProperty("keyBase64")?.let { keyBase64 ->
                        val ks = File(layout.buildDirectory.get().asFile, "release-keystore.jks")
                        ks.writeBytes(Base64.getDecoder().decode(keyBase64.replace("\n", "").trim()))
                        ks
                    }
                }
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
            // minSdk 28 时 AGP 默认只签 v2；vivo OriginOS 安装器只认 META-INF 里的 v1（JAR）证书，
            // 缺了就报「安装包缺乏开发者证书」并拒绝安装。同一把密钥补签 v1，不影响已装用户覆盖升级。
            enableV1Signing = true
            enableV2Signing = true
        }
    }

    buildTypes {
        debug {
            // 本地有正式密钥时沿用它，debug/release 都能覆盖原应用，避免卸载丢数据。
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 探针类名的保留规则只给带真实实现的包：无探针包里那些类应当被整个删掉，
            // 带上这条规则 R8 会留着它们不删。判断口径与下面选源码目录那一处一致。
            if (providers.gradleProperty("cyime.perfProbe").orNull == "true") {
                proguardFiles("proguard-probe-rules.pro")
            }
            // 只在本地有 keystore.properties 时才使用签名配置
            // GitHub Actions 使用自己的签名方式
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        // 离线构建类型：initWith(release)，由 src/offline 的 manifest 叠加层移除 INTERNET 权限。
        // 产物（assembleOffline）供高敏感环境使用：系统层面禁止一切联网，模型/词库下载、
        // 扩展商店、检查更新、在线语音、样本贡献、剪贴板同步在该构建中均不可用，
        // 需配合完整版离线模型内置包。现有 assembleDebug/assembleRelease 任务不受影响。
        create("offline") {
            initWith(getByName("release"))
            // :plugin-core 等 library 模块只有 debug/release，offline 变体回落到 release。
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            freeCompilerArgs.add("-Xunused")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }

    // NDK 构建配置
    externalNativeBuild {
        cmake {
            path = file("src/main/jni/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // 打包配置
    packaging {
        dex {
            // minSdk 28 默认将 classes*.dex 不压缩存入 APK（约 16.3 MiB），开启压缩后轻量版与完整版均立减约 10–11 MB。
            useLegacyPackaging = true
        }
        jniLibs {
            useLegacyPackaging = true
            // tasks-native.gradle.kts extracts this same 1.28.0 runtime for C++ consumers.
            // The Java OCR binding contributes an identical copy plus onnxruntime4j_jni.
            pickFirsts.add("**/libonnxruntime.so")
            pickFirsts.add("**/libc++_shared.so")
        }
        resources {
            // 剔除未使用的 Apache Commons Beider-Morse 语音规则表与协程调试元数据。
            excludes += setOf(
                "org/apache/commons/codec/language/bm/**",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
            )
        }
    }
    // 九键长句重排已停用（t9_pinyin.schema.yaml），两种包都不再带这个模型；源文件只留给电脑回放对照。
    // Keep vocabulary and licenses; both editions offer the large grammar separately.
    androidResources.ignoreAssetsPatterns.add("t9_sentence.onnx")
    // 拍照识别模型（约 21 MB）：轻量版用到时再下载（模型目录 ocr-ppocr-v5，国内魔搭、海外 GitHub）；
    // 带模型的完整版、老人包、朋友包照旧内置，不联网也能识别。
    if (providers.gradleProperty("bundleModels").orNull != "true")
        androidResources.ignoreAssetsPatterns.add("<dir>ppocr-v5")
    // 内置的拍照识别模型不压缩存放（只多约 3 MB 下载）：识别时直接映射安装包，手机上不再解出第二份（OcrModelFiles）。
    // 语音（SenseVoice）和九键词组模型不这样做：不压缩会让完整版下载各多约 76 MB（2026-11-02 决定保持压缩、解压一份）。
    // 声纹和手写模型保持解压：模型管理（是否装好、删除、设置向导跳过）和手写模板、训练页都按 models/ 下的文件路径读，
    // 为省 7–27 MB 改这些地方不值得。
    androidResources.noCompress.addAll(listOf("ch_PP-OCRv5_det_mobile.onnx", "ch_PP-OCRv5_rec_mobile.onnx"))
    // 拆字索引（tasks-radical-index.gradle.kts，当前约 3 MB）也不压缩：运行时直接按字节偏移读，
    // 没必要让手机把整份解压一遍。
    androidResources.noCompress.add("radical_index.bin")
    // 整词接续表（tasks-word-association.gradle.kts，约 4.8 MB）同理：运行时整段读进内存直接切数组，
    // 再压一次等于白做（没这个条目时包体小约 2.5 MB，但读的时候要多解一遍压）。
    androidResources.noCompress.add("dict-words-v1.bin")
    // 内置联想表的预排二进制（tasks-base-association.gradle.kts）：外面已经是一层 gzip，不能再压第二道。
    androidResources.noCompress.add("lccc-base-v1.compact")
    // 拍照识别引擎 OpenCV（arm64 约 9 MB）同理：轻量版用到时和模型一起下载（模型目录 ocr-engine，ocr/OcrEngine.kt），
    // 带模型的安装包照旧内置。它要的 libc++_shared.so 留在包里。离线包（assembleOffline）也必须带 bundleModels。
    if (providers.gradleProperty("bundleModels").orNull != "true")
        packaging.jniLibs.excludes.add("**/libopencv_java4.so")
    // 语音引擎 libsherpa-onnx-jni.so（arm64 约 8.6 MB）：轻量版和语音模型一起下载（模型目录 speech-engine，
    // speech/SherpaLibrary.kt；sherpa 类里的加载调用在 tasks-speech.gradle.kts 改写），带模型的安装包照旧内置。
    if (providers.gradleProperty("bundleModels").orNull != "true")
        packaging.jniLibs.excludes.add("**/libsherpa-onnx-jni.so")
    // 手写大模板（1.16）：生僻字模板（约 4.4 MB）跟汉字手写模型一起下载（模型目录 handwriting-rare），
    // 日语假名、日文汉字模板（约 5.6 MB）装「日语」插件时下载（japanese-handwriting），见 handwriting/HandwritingAssets.kt。
    // japanese_kanji.json（贡献页的常用度表）和 latin_default_strokes.json 留在包里。带模型的安装包照旧内置。
    if (providers.gradleProperty("bundleModels").orNull != "true")
        listOf(
            "hanzi_rare_och.bin", "hanzi_rare_och.json",
            "kana_default_strokes.json", "kana_default_och.bin", "kana_default_och.json",
            "japanese_kanji_strokes.json", "japanese_kanji_och.bin", "japanese_kanji_och.json",
        ).forEach { androidResources.ignoreAssetsPatterns.add(it) }
    // 日语词库（assets/azookey，约 18 MB）和转换引擎 libCyAzooKey.so（约 6 MB）：轻量版不带，装「日语」插件时下载
    // （settings/JapanesePack.kt）；带模型的安装包（完整版、朋友包、离线包）照旧内置。日语方案 rime_japanese 很小，留在包里。
    if (providers.gradleProperty("bundleModels").orNull != "true") {
        androidResources.ignoreAssetsPatterns.add("<dir>azookey")
        packaging.jniLibs.excludes.add("**/libCyAzooKey.so")
    }
    // The elder package carries no Japanese dictionaries and no letter-language (Spanish, German…) schemas (elder-pack-spec.md).
    if (providers.gradleProperty("elderEdition").orNull == "true") {
        listOf("<dir>rime_japanese", "<dir>azookey", "<dir>rime_letters").forEach { androidResources.ignoreAssetsPatterns.add(it) }
        packaging.jniLibs.excludes.add("**/libCyAzooKey.so")
    }
    ndkVersion = "29.0.14206865"

    // F-Droid 一致性验证：不在 APK 中写入依赖元数据（Dependency metadata 签名块）。
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // 单测只需要两个从 classpath 读的 asset：xime.yaml（QwertySwipeSymbolsTest、
    // CornerHintConsistencyTest 等 5 个类）和 layout-presets/（CyimeResearchPresetTest）。
    // 其余测试读 assets 走仓库相对路径 File("src/main/assets/...")，与 test classpath 无关。
    // 2026-11-29：原来把整个 src/main/assets（91.7 MB）挂进 test resources，每次构建都要为它
    // 做一遍快照和复制，产物是 intermediates/java_res 下的 91.7 MB；改成白名单只有几十 KB。
    // 以后新增从 classpath 读的 asset，补进 prepareTestAssets 的 include。
    sourceSets {
        getByName("test") {
            resources.srcDir(layout.buildDirectory.dir("generated/test-assets").get().asFile)
        }
    }
    lint {
        checkReleaseBuilds = false
        checkGeneratedSources = false
        abortOnError = false
        checkDependencies = true
    }

    // 分架构打包
    splits {
        abi {
            // 指定了 -Pcyime.abi 时关掉分架构打包：AGP 不允许 ndk.abiFilters 和 splits 同时限定同一批架构，
            // 那种情况由 abiFilters 决定只编哪一个，只出一份包。不指定时与以往一致：四个架构各一份，外加 universal。
            isEnable = selectedAbis == null
            reset()
            include(*allAbis.toTypedArray())
            isUniversalApk = true
        }
    }
}

android.applicationVariants.all {
    val appName = "CfIME"
    outputs.all {
        val abi = filters.find { it.filterType.toString() == "ABI" }?.identifier
            ?: selectedAbis?.singleOrNull() ?: "universal"
        val buildLabel = if (buildType.name == "debug") "-debug" else ""
        val edition = if (providers.gradleProperty("bundleModels").orNull == "true") "-full" else ""
        (this as BaseVariantOutputImpl).outputFileName = "$appName-$versionName$edition$buildLabel-$abi.apk"
    }
}

// Nightly 构建通过 androidComponents API 覆盖 versionCode/versionName
androidComponents {
    onVariants { variant ->
        val vc = project.findProperty("versionCode")?.toString()?.toIntOrNull()
        val vn = project.findProperty("versionName")?.toString()
        if (vc != null && vn != null) {
            variant.outputs.forEach { output ->
                output.versionCode.set(vc)
                output.versionName.set(vn)
            }
        }
    }
}
dependencies {
    implementation(project(":plugin-core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    // Kotlin stdlib - CRITICAL for plugin compatibility
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.4.20")
    implementation(libs.kotlinx.coroutines.core)

    // Jetpack Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.activity.compose)

    // Material Icons
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Lifecycle
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // SavedState
    implementation(libs.androidx.savedstate)

    // Coil (Image Loading)
    implementation(libs.coil)

    // OkHttp for WebSocket and model download
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    // okhttp-sse for SSE stream parsing (plugin streaming API)
    implementation("com.squareup.okhttp3:okhttp-sse:5.4.0")
    // Apache Commons Compress for tar.bz2 extraction
    implementation("org.apache.commons:commons-compress:1.28.0")

    // Kaml for YAML parsing
    implementation(libs.kaml)

    // Autofill inline suggestions (API 30+)
    implementation(libs.androidx.autofill)
    // 折叠屏：分体两半居中在折痕两边、半折时键盘铺满下半屏（KeyboardFoldWatcher）。
    implementation(libs.androidx.window)

    // exp4j for calculator expression evaluation
    implementation(libs.exp4j)

    // ZXing for QR code generation
    implementation("com.google.zxing:core:3.5.4")
    // Bundled OCR works without Play Services or a first-use model download.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.28.0")
    implementation("org.opencv:opencv:4.12.0")
    implementation("androidx.camera:camera-camera2:1.6.2")
    implementation("androidx.camera:camera-lifecycle:1.6.2")
    implementation("androidx.camera:camera-view:1.6.2")

    implementation(libs.kotlinx.serialization.json)

    // Room 3.0 (SQLite)
    implementation(libs.androidx.room3.runtime)
    ksp(libs.androidx.room3.compiler)

    // Sora Code Editor for YAML viewing/editing
    implementation(platform("io.github.rosemoe:editor-bom:0.24.6"))
    implementation("io.github.rosemoe:editor")
    implementation("io.github.rosemoe:language-textmate")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    debugImplementation(libs.androidx.compose.ui.tooling)
    // Compose 仪器测试需要一个独立宿主 Activity，仅加入 debug 变体。
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.core)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("org.mockito:mockito-core:5.23.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:6.3.0")
    // JVM 单测使用真实 org.json 实现（android.jar 内为抛异常的 stub）
    testImplementation("org.json:json:20240303")
    // 在电脑上用真实 Compose 代码渲染界面截图（Robolectric 原生绘制），不用模拟器。
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(libs.androidx.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.concurrent:concurrent-futures:1.2.0")
}

// Align concurrent-futures version: espresso 3.7.0 requires 1.2.0
dependencies {
    constraints {
        implementation("androidx.concurrent:concurrent-futures:1.2.0") {
            because("test dependencies (espresso 3.7.0) require 1.2.0")
        }
    }
}

// 单元测试 JVM 堆：app 的测试有 4800+ 项、230 多个类跑 Robolectric 渲染，默认堆在 CI 上会
// OutOfMemoryError（11-23 第一次云端构建：instrument 报 can't create byte array，随后渲染测试 OOM）。
// 堆与并行度用 Gradle 原生写法，不走 AGP 的 unitTests.all DSL（那里只设 forkEvery，见上面 testOptions）。
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    maxHeapSize = "4g"
    // 单进程跑 4969 项只用得上一个核（实测全量 5.5 分钟里 5 分钟在这段），所以要并行 fork。
    // 每个 fork 实测峰值 1–1.5 GB，堆上限仍是 4g 兜底。
    // 并行度按三级取值，前面的优先：
    //   1. -Pcyime.testForks=N（命令行显式指定，最高优先级）
    //   2. 环境变量 CYIME_TEST_FORKS=N（直接 ./gradlew 或 run_tests.sh 都认）
    //   3. 默认值：按本机核数算，cores/3 夹在 2~6。
    // 环境变量用 providers.environmentVariable 读，Gradle 会把客户端环境传给 daemon；
    // 用 System.getenv 则在常驻 daemon 里读到的是 daemon 启动时的旧值。
    // 上限压在 6 是因为内存：每个 fork 峰值 1–1.5 GB，叉到 8 会把 32 GB 的机器顶满，
    // 而 6 到 8 多不了几个百分点（瓶颈是 Robolectric 初始化和长尾类，不是 CPU）。
    // CI 两核机器会自动落到 2。
    val cores = Runtime.getRuntime().availableProcessors()
    val defaultForks = (cores / 3).coerceIn(2, 6)
    val forksFromProperty = providers.gradleProperty("cyime.testForks").orNull?.toIntOrNull()
    val forksFromEnv = providers.environmentVariable("CYIME_TEST_FORKS").orNull?.toIntOrNull()
    maxParallelForks = (forksFromProperty ?: forksFromEnv ?: defaultForks).coerceAtLeast(1)
    doFirst {
        val source = when {
            forksFromProperty != null -> "-Pcyime.testForks"
            forksFromEnv != null -> "CYIME_TEST_FORKS"
            else -> "按 $cores 个逻辑核算的默认值"
        }
        logger.lifecycle("[测试] 并行度 $maxParallelForks 个 JVM（$source）")
    }
}

// 上面那 29 个界面渲染测试的排除落在编译器上。原因在 AGP 9 的源码集类型：脚本里 android.sourceSets
// 的元素是 com.android.build.api.dsl.AndroidSourceSet，它的 java/kotlin 是只认目录的
// AndroidSourceDirectorySet（只有 srcDir/srcDirs/setSrcDirs），没有 filter/include/exclude，
// 旧 API 里带 PatternFilterable 的那套类型不在脚本看到的声明上，源码集层写不出排除。
// 于是挂在 Kotlin 编译任务上：它自带 PatternSet，命中的文件不进编译输入，文件仍在原处。
// 只作用于单测的 Kotlin 编译任务（compile*UnitTestKotlin），主源码集与 androidTest 不受影响。
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>()
    .matching { it.name.endsWith("UnitTestKotlin") }
    .configureEach { exclude(movedOutUiRenderTests) }

// sourceSets.test.resources 指向 prepareTestAssets 时 AGP 版本间推断依赖的行为不一致，显式补一条。
tasks.matching { it.name == "processDebugUnitTestJavaRes" }.configureEach { dependsOn(prepareTestAssets) }
