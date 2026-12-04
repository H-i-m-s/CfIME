import java.util.concurrent.TimeUnit
import org.gradle.api.logging.Logger

// 表情与颜文字的搜索标签表（app/src/main/assets/expression/）在构建前按需重生成。
//
// 三份产物跟着仓库走，改了源数据不重跑就会和产物对不上，以前只能靠人记得手动跑 tools/expression_labels/
// 下的脚本。这里一个脚本接一个任务，各自声明输入输出，Gradle 按内容哈希判断：源文件没变就跳过，
// 变了才跑对应的那一个。产物写在 src/main/assets 下，和 buildTrie 生成 english_trie.bin 是同一套做法
// （tasks-native.gradle.kts）。
//
// python 跟 tasks-bundled-models.gradle.kts 一样取 providers.gradleProperty("pythonExecutable")，缺省 python。
// 找不到 python、脚本报错（最常见的是全拼表那步没装 pypinyin）都只警告一行然后跳过这个任务：
// 构建照旧用仓库里已有的产物。装不了 Python 的机器（CI、F-Droid）也要能打安装包，不能为一张标签表失败。
// 源数据文件是仓库自带的，声明成必需输入：缺了直接报错停下来。要是容它跑下去，脚本会照着剩下的源
// 生成一份不完整的表，把仓库里完整的那份覆盖掉，比构建失败难查得多。
// 真要生成时手动跑脚本，报错信息更完整（见 tools/expression_labels/README.md）。
//
// 光靠输入输出的哈希还不够：脚本失败时产物没被重写，Gradle 照样记下「跑过了，产物就是这样」，下次构建
// 直接判 up-to-date，装好 python 也再不会补生成。所以每个任务多一份成功印记（build/expression-labels/<任务名>.ok），
// 脚本真跑成功才写，失败就删。印记本身也声明成产物：它不在就算没做完，强制重试一次；从构建缓存
// 恢复产物时印记会跟着回来，不会因为「产物在、印记不在」白跑一遍。

val labelPython = providers.gradleProperty("pythonExecutable").orNull ?: "python"
val labelTools = rootProject.file("tools/expression_labels")
val labelSources = File(labelTools, "sources")

// 这次构建里真跑过脚本的产物。汇总任务靠它区分「刚生成」和「用已有的那份」，
// 不去读任务状态（那个 API 在 Gradle 9 已弃用）。配置缓存关着，脚本级变量在 doLast 里能直接用。
val generatedLabels = mutableSetOf<String>()

/** 跑一个生成脚本：成功返回 null，失败返回一句原因。python 起不来也走返回值，不往外抛。 */
fun runLabelScript(python: String, script: File): String? {
    // 脚本按自己的 __file__ 定位仓库根目录，参数和输出路径都用默认值，这里只给脚本路径。
    val process = try {
        ProcessBuilder(python, script.absolutePath).redirectErrorStream(true).start()
    } catch (e: Exception) {
        return "跑不起来（$python：${e.message}）"
    }
    // 先等进程退出再读输出。反过来的话 readText 会一直阻塞到 stdout 关闭（等于进程结束），
    // 下面的十分钟超时永远立刻返回、形同虚设，脚本卡住就是整个构建卡住。
    // 这个顺序成立的前提是子进程的输出填不满管道缓冲（几十 KB）：现在三个脚本加起来只打印十几行统计。
    // 将来哪个脚本要吐大量日志，就得改成边读边等，否则它写满缓冲后会阻塞，我们这边等超时。
    if (!process.waitFor(10, TimeUnit.MINUTES)) {
        process.destroyForcibly()
        return "跑了十分钟还没结束，已中止"
    }
    val output = process.inputStream.bufferedReader().use { it.readText() }
    if (process.exitValue() == 0) return null
    // 原因都印在 stderr（这里并进了 stdout），带最后一行回去：全拼表那步没装 pypinyin 就写在那里。
    val reason = output.lines().lastOrNull { it.isNotBlank() } ?: "没有任何输出"
    return "脚本退出码 ${process.exitValue()}：$reason"
}

/** 跑脚本，按结果写或删成功印记。失败时不动产物，构建照旧用仓库里已有的那份。 */
fun generateLabel(
    python: String,
    script: File,
    stamp: File,
    logger: Logger,
    product: String,
    generated: MutableSet<String>,
): Boolean {
    val failure = runLabelScript(python, script)
    if (failure == null) {
        stamp.parentFile.mkdirs()
        stamp.createNewFile()
        generated.add(product)
        logger.lifecycle("[表情标签] 重新生成 $product")
        return true
    }
    stamp.delete()
    logger.warn("[表情标签] 没重生成 $product：$failure。这次用仓库里已有的产物")
    return false
}

val buildEmojiLabels by tasks.registering {
    group = "build setup"
    description = "由 CLDR 中文标注、雾凇表情别名表和人工补充表生成 emoji_labels.tsv"
    val sources = listOf(
        File(labelSources, "cldr-zh-annotations.xml"),
        File(labelSources, "rime-ice-emoji.txt"),
        File(labelSources, "cyime-extra-aliases.tsv"),
        File(labelTools, "build_emoji_labels.py"),
        file("src/main/java/com/kingzcheung/xime/data/EmojiData.kt"),
    )
    inputs.files(sources)
    val script = File(labelTools, "build_emoji_labels.py")
    outputs.file(file("src/main/assets/expression/emoji_labels.tsv"))
    val stamp = layout.buildDirectory.file("expression-labels/$name.ok")
    outputs.file(stamp)
    // 光有上面那行不够：Gradle 只比对输出跟上次执行结束时是否一样，上次结束时印记就不在的话，
    // 这次不在也算「没变」。所以再加一条显式条件，印记不在就强制跑一次。
    outputs.upToDateWhen { stamp.get().asFile.isFile }
    doLast {
        generateLabel(labelPython, script, stamp.get().asFile, logger, "emoji_labels.tsv", generatedLabels)
    }
}

val buildKaomojiLabels by tasks.registering {
    group = "build setup"
    description = "由 KaomojiData 和分类同义词表生成 kaomoji_labels.tsv"
    val sources = listOf(
        file("src/main/java/com/kingzcheung/xime/data/KaomojiData.kt"),
        File(labelSources, "kaomoji-category-aliases.tsv"),
        File(labelTools, "build_kaomoji_labels.py"),
    )
    inputs.files(sources)
    val script = File(labelTools, "build_kaomoji_labels.py")
    outputs.file(file("src/main/assets/expression/kaomoji_labels.tsv"))
    val stamp = layout.buildDirectory.file("expression-labels/$name.ok")
    outputs.file(stamp)
    // 光有上面那行不够：Gradle 只比对输出跟上次执行结束时是否一样，上次结束时印记就不在的话，
    // 这次不在也算「没变」。所以再加一条显式条件，印记不在就强制跑一次。
    outputs.upToDateWhen { stamp.get().asFile.isFile }
    doLast {
        generateLabel(labelPython, script, stamp.get().asFile, logger, "kaomoji_labels.tsv", generatedLabels)
    }
}

val buildLabelPinyin by tasks.registering {
    group = "build setup"
    description = "由两份标签表生成 label_pinyin.tsv（每个标签的全拼，要 pypinyin 0.55.0）"
    // 全拼表读另外两份产物，顺序不能乱：先有标签，才有标签的拼音。
    dependsOn(buildEmojiLabels, buildKaomojiLabels)
    val sources = listOf(
        file("src/main/assets/expression/emoji_labels.tsv"),
        file("src/main/assets/expression/kaomoji_labels.tsv"),
        File(labelTools, "build_label_pinyin.py"),
    )
    inputs.files(sources)
    val script = File(labelTools, "build_label_pinyin.py")
    outputs.file(file("src/main/assets/expression/label_pinyin.tsv"))
    val stamp = layout.buildDirectory.file("expression-labels/$name.ok")
    outputs.file(stamp)
    // 光有上面那行不够：Gradle 只比对输出跟上次执行结束时是否一样，上次结束时印记就不在的话，
    // 这次不在也算「没变」。所以再加一条显式条件，印记不在就强制跑一次。
    outputs.upToDateWhen { stamp.get().asFile.isFile }
    doLast {
        generateLabel(labelPython, script, stamp.get().asFile, logger, "label_pinyin.tsv", generatedLabels)
    }
}

// 汇总一句：哪几份这次没重跑、用的是仓库里现成的那份。排在三份产物和它俩的服务之后，
// 自己没声明输入输出，所以每次构建都会跑一下 doLast。
val reportExpressionLabels by tasks.registering {
    group = "build setup"
    description = "汇总本次构建里三份标签表重跑了哪几份"
    dependsOn(buildEmojiLabels, buildKaomojiLabels, buildLabelPinyin)
    doLast {
        val skipped = listOf("emoji_labels.tsv", "kaomoji_labels.tsv", "label_pinyin.tsv")
            .filterNot { it in generatedLabels }
        if (skipped.isNotEmpty()) {
            logger.lifecycle("[表情标签] 这次没重跑：${skipped.joinToString("、")}，用仓库里已有的产物")
        }
    }
}

// 三份产物在 assets 打包之前就要到位，挂在 preBuild 之前；全拼表、汇总任务靠 dependsOn 排好顺序。
tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(reportExpressionLabels)
}
