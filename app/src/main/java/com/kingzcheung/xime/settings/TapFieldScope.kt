package com.kingzcheung.xime.settings

import com.kingzcheung.xime.tapmodel.tapLayoutFingerprint

/**
 * 这套键盘的落点数据存在哪一节：只看键盘形态，与语言、方案无关。
 *
 * 三种形态各一个根——二十六键 `kb/26`、十四键 `kb/14`、十七键 `kb/17`。同一个形态在任何语言、任何方案下算出来的
 * 都是同一个根：中文全拼、双拼、英文，以及别的语言别的方案，只要是二十六键就共用 `kb/26`；十四键的普通版本与
 * 它的双拼版本共用 `kb/14`。判定本身不看方案——它只回答「这一下按的是哪颗键」，改判完还是那颗键的代表字母，
 * 引擎照常解析——所以方案这一层不该是门槛。键盘侧（决定接不接按键、读写哪一节）与设置里的学习情况页
 * （决定这一页能不能用、看哪一节）读的都是这一个判断。
 *
 * 不接的形态——九键、手写、笔画、日文假名、数字键盘，以及十八键这类第四种形态——拿不到根，返回 null，
 * 也就没有这一节。
 *
 * **已知的将就**：二十六键里有别的字母排法（Colemak 这类）。它们也归到 `kb/26`，与 QWERTY 共用一套数据。
 * 偏移是按代表字母记的，同一颗字母换到另一个物理位置上就会错位，换过排法的键盘上校准会差一些。先不处理。
 */
fun tapFieldFingerprint(profile: InputProfile): String? =
    tapFieldRoot(profile.layout)?.let { tapLayoutFingerprint("kb/$it") }

/** 这套键盘算不算这三类：拿得到根就算，与 [tapFieldFingerprint] 判的是同一件事。 */
fun tapFieldSupported(profile: InputProfile): Boolean = tapFieldRoot(profile.layout) != null

/** 键盘形态 → 根标识。 */
private fun tapFieldRoot(layout: InputLayout): String? = when {
    layout.kind == LayoutKind.ALPHABETIC -> "26"
    layout == InputLayout.MERGED14 -> "14"
    layout == InputLayout.MERGED17 -> "17"
    else -> null
}
