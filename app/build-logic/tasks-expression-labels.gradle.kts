import cyime.build.ExpressionLabelGenerator
import cyime.build.ExpressionLabelRuns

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
// 不去读任务状态（那个 API 在 Gradle 9 已弃用）。
val expressionLabelRuns = gradle.sharedServices.registerIfAbsent(
    "cyimeExpressionLabelRuns",
    ExpressionLabelRuns::class.java,
) {}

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
    val python = labelPython
    val script = File(labelTools, "build_emoji_labels.py")
    outputs.file(file("src/main/assets/expression/emoji_labels.tsv"))
    val stampFile = layout.buildDirectory.file("expression-labels/$name.ok").get().asFile
    outputs.file(stampFile)
    // 光有上面那行不够：Gradle 只比对输出跟上次执行结束时是否一样，上次结束时印记就不在的话，
    // 这次不在也算「没变」。所以再加一条显式条件，印记不在就强制跑一次。
    outputs.upToDateWhen { stampFile.isFile }
    val runs = expressionLabelRuns
    usesService(runs)
    doLast {
        ExpressionLabelGenerator.generate(python, script, stampFile, logger, "emoji_labels.tsv", runs.get())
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
    val python = labelPython
    val script = File(labelTools, "build_kaomoji_labels.py")
    outputs.file(file("src/main/assets/expression/kaomoji_labels.tsv"))
    val stampFile = layout.buildDirectory.file("expression-labels/$name.ok").get().asFile
    outputs.file(stampFile)
    // 光有上面那行不够：Gradle 只比对输出跟上次执行结束时是否一样，上次结束时印记就不在的话，
    // 这次不在也算「没变」。所以再加一条显式条件，印记不在就强制跑一次。
    outputs.upToDateWhen { stampFile.isFile }
    val runs = expressionLabelRuns
    usesService(runs)
    doLast {
        ExpressionLabelGenerator.generate(python, script, stampFile, logger, "kaomoji_labels.tsv", runs.get())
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
    val python = labelPython
    val script = File(labelTools, "build_label_pinyin.py")
    outputs.file(file("src/main/assets/expression/label_pinyin.tsv"))
    val stampFile = layout.buildDirectory.file("expression-labels/$name.ok").get().asFile
    outputs.file(stampFile)
    // 光有上面那行不够：Gradle 只比对输出跟上次执行结束时是否一样，上次结束时印记就不在的话，
    // 这次不在也算「没变」。所以再加一条显式条件，印记不在就强制跑一次。
    outputs.upToDateWhen { stampFile.isFile }
    val runs = expressionLabelRuns
    usesService(runs)
    doLast {
        ExpressionLabelGenerator.generate(python, script, stampFile, logger, "label_pinyin.tsv", runs.get())
    }
}

// 汇总一句：哪几份这次没重跑、用的是仓库里现成的那份。排在三份产物和它俩的服务之后，
// 自己没声明输入输出，所以每次构建都会跑一下 doLast。
val reportExpressionLabels by tasks.registering {
    group = "build setup"
    description = "汇总本次构建里三份标签表重跑了哪几份"
    dependsOn(buildEmojiLabels, buildKaomojiLabels, buildLabelPinyin)
    val runs = expressionLabelRuns
    usesService(runs)
    doLast {
        val skipped = listOf("emoji_labels.tsv", "kaomoji_labels.tsv", "label_pinyin.tsv")
            .filterNot { it in runs.get().generated() }
        if (skipped.isNotEmpty()) {
            logger.lifecycle("[表情标签] 这次没重跑：${skipped.joinToString("、")}，用仓库里已有的产物")
        }
    }
}

// 三份产物在 assets 打包之前就要到位，挂在 preBuild 之前；全拼表、汇总任务靠 dependsOn 排好顺序。
tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(reportExpressionLabels)
}
