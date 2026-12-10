package com.kingzcheung.xime.tapmodel

/** 自定义布局统一记成这一段：用户自己起的名字不进指纹。 */
private const val CUSTOM_LAYOUT = "custom"

/** 指纹格式的版本。拼法变了就换掉，旧数据自然认不出来，不会被当成同一套键盘接着累加。 */
private const val SCHEME = "tap3"

/** 根标识最多写这么多个字符：指纹要写进一行文本，根标识却可能带进来很长的东西。 */
private const val MAX_ID_CHARS = 64

/**
 * 一套根布局的指纹，形如 `tap3|kb/zh/pinyin/qwerty`。
 *
 * 学到的落点按根布局分家：二十六键、十四键、十七键各一份，用户自建的布局自己不存数据，
 * 判定时按它声明的那套根来取（见 [TapOffsetStore]）。所以指纹只有两段——格式版本，加上
 * 调用方给的根标识 [rootId]——没有任何尺寸。
 *
 * 尺寸不进指纹是有意的：键盘区宽高比和键宽都会随用户调键盘高度、转屏、悬浮而变，进了指纹就是
 * 每调一次开一套新数据，八节的上限很快被占满，正在用的那套反被挤掉。现在同一套根换多少种形态
 * 都是同一节。
 *
 * [rootId] 是调用方认定的那一套根，清洗后原样写进指纹：只留字母数字和 `_ . - /`，别的字符换成
 * `_`，过长截断，空的时候写成 `_`。清洗是为了指纹能安全地落进文件的一行——制表符、换行、`|`
 * 会把那一行拆坏，读回来就认不出是哪一节了。同一个根每次算出来一模一样。
 */
fun tapLayoutFingerprint(rootId: String): String = "$SCHEME|${sanitize(rootId)}"

/**
 * 布局标识：语言、方案、布局各一段，如 `zh/pinyin/qwerty`。自建布局的名字换成 [CUSTOM_LAYOUT]，
 * 只按「这是自建的」分家——用户改个名字，不该把已经学到的落点丢掉。
 */
fun tapLayoutId(languageId: String, schemeId: String, layoutId: String, customLayout: Boolean): String =
    "${sanitize(languageId)}/${sanitize(schemeId)}/${if (customLayout) CUSTOM_LAYOUT else sanitize(layoutId)}"

/** 只留能安全放进一行的字符：指纹原样写进文本文件，分隔符、制表符、空白都得先换掉。 */
private fun sanitize(id: String): String = buildString {
    for (ch in id.take(MAX_ID_CHARS)) {
        append(if (ch.isLetterOrDigit() && ch.code < 128 || ch == '_' || ch == '.' || ch == '-' || ch == '/') ch else '_')
    }
}.ifEmpty { "_" }
