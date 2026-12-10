package com.kingzcheung.xime.settings

import com.kingzcheung.xime.tapmodel.tapLayoutFingerprint
import com.kingzcheung.xime.tapmodel.tapLayoutId

/**
 * 这套键盘参不参与落点校准：二十六键全拼的中文拼音。
 *
 * 键盘侧（决定了接不接按键）与设置里的学习情况页（决定了这一页能不能用）都读这一个判断：
 * 两处对「哪套键盘算数」只能有一种说法，否则一边接上了按键、另一边说这套不支持。
 *
 * 开关不在这个判断里（见 [TapFieldCalibrationPreferences]），中英切换时的英文态也不在——那是键盘自己
 * 此刻在打什么，不属于「这套键盘是不是二十六键全拼」这件事。
 */
fun tapFieldSupported(profile: InputProfile): Boolean =
    profile.language == InputLanguage.CHINESE &&
        profile.scheme == InputScheme.PINYIN &&
        profile.layout.kind == LayoutKind.ALPHABETIC

/**
 * 这套键盘的落点数据存在哪一节（见 [tapLayoutFingerprint]）：根标识由语言、方案、布局拼成，形如
 * `kb/zh/pinyin/qwerty`。
 *
 * 自建字母布局用它自己的布局标识分家（各自的标识是 ASCII，见 CustomKeyboardLayouts），不并成一段；
 * 血缘留给后面单独一单。键盘侧决定读写哪一节与面板要知道看哪一节都调这里，拼法只有一处。
 */
fun tapFieldFingerprint(profile: InputProfile): String = tapLayoutFingerprint(
    "kb/" + tapLayoutId(profile.language.id, profile.scheme.id, profile.layout.id, customLayout = false),
)
