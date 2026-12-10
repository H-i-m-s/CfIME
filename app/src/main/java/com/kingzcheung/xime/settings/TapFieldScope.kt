package com.kingzcheung.xime.settings

import com.kingzcheung.xime.tapmodel.tapLayoutFingerprint

/**
 * 这套键盘有几个位置（26 / 14 / 17）：就是这颗键盘上有几颗字母键，也就是存盘那一节里有几个位置行。
 *
 * 只看键盘形态，与语言、方案无关。三种形态——二十六键、十四键、十七键；同一个形态在任何语言、任何方案下都是
 * 同一个数：中文全拼、双拼、英文，以及别的语言别的方案，只要是二十六键就是 26；十四键的普通版本与它的双拼
 * 版本都是 14。判定本身不看方案——它只回答「这一下按的是哪颗键」，改判完还是那颗键的代表字母，引擎照常解析——
 * 所以方案这一层不该是门槛。
 *
 * 不接的形态——九键、手写、笔画、日文假名、数字键盘，以及十八键这类第四种形态——给 0：没有这一套位置可言。
 *
 * **位置号是行的序号，不是字母的序号**（见 [com.kingzcheung.xime.tapmodel.tapFieldPositions]）：同一套行结构
 * 换个字母排列（Colemak 这类），同一颗物理键还是同一个号，数据照样对得上——这正是按位置记的好处。
 * 还没处理的只有「血缘」：自建布局把行结构改过（多一颗、少一颗、换地方），号还是那几个号，指的却是另一颗键。
 */
fun tapFieldSlots(profile: InputProfile): Int = when {
    profile.layout.kind == LayoutKind.ALPHABETIC -> 26
    profile.layout == InputLayout.MERGED14 -> 14
    profile.layout == InputLayout.MERGED17 -> 17
    else -> 0
}

/**
 * 这套键盘的落点数据存在哪一节：根标识按位置数拼（`kb/26`、`kb/14`、`kb/17`），与 [tapFieldSlots] 判的是同一件事
 * ——拿得到位置就有节，没有就没有，两个判断不可能互相打架。
 *
 * 键盘侧（决定接不接按键、读写哪一节）与设置里的学习情况页（决定这一页能不能用、看哪一节）读的都是这里。
 */
fun tapFieldFingerprint(profile: InputProfile): String? =
    tapFieldSlots(profile).takeIf { it > 0 }?.let { tapLayoutFingerprint("kb/$it") }

/** 这套键盘算不算这三类：位置数大于零就算，与 [tapFieldFingerprint] 判的是同一件事。 */
fun tapFieldSupported(profile: InputProfile): Boolean = tapFieldSlots(profile) > 0
