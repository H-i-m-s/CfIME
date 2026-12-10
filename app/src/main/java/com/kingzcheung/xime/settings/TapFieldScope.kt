package com.kingzcheung.xime.settings

import com.kingzcheung.xime.tapmodel.tapLayoutFingerprint
import com.kingzcheung.xime.tapmodel.tapLayoutId

/**
 * 这套键盘参不参与落点校准：中文拼音的二十六键、十四键、十七键。
 *
 * 键盘侧（决定了接不接按键）与设置里的学习情况页（决定了这一页能不能用）都读这一个判断：
 * 两处对「哪套键盘算数」只能有一种说法，否则一边接上了按键、另一边说这套不支持。
 *
 * 十四键、十七键是合并键布局（一个键帽两个字母），它们能算进来的依据是判定那条前提仍然成立：
 * 判定用的几何里每颗键只留第一个字母（见 [com.kingzcheung.xime.ui.keyboard.tapFieldRectsOf]），
 * 于是又是一颗键一个字母、一个位置，比较分得出胜负。十四键的双拼版本是声韵不是字母，不接；
 * 十八键、乱序十七各有自己的键位，不在这一单；九键、英文、手写、自建合并键布局也都不接。
 *
 * 开关不在这个判断里（见 [TapFieldCalibrationPreferences]），中英切换时的英文态也不在——那是键盘自己
 * 此刻在打什么，不属于「这套键盘是不是这几套之一」这件事。
 */
fun tapFieldSupported(profile: InputProfile): Boolean {
    if (profile.language != InputLanguage.CHINESE || profile.scheme != InputScheme.PINYIN) return false
    return profile.layout.kind == LayoutKind.ALPHABETIC ||
        profile.layout == InputLayout.MERGED14 ||
        profile.layout == InputLayout.MERGED17
}

/**
 * 这套键盘的落点数据存在哪一节（见 [tapLayoutFingerprint]）：根标识由语言、方案、布局拼成，形如
 * `kb/zh/pinyin/qwerty`，十四键是 `kb/zh/pinyin/qwerty_14`、十七键是 `kb/zh/pinyin/qwerty_17`——
 * 三段取的是布局自己的标识，三套各一节，不会混到一起。
 *
 * 自建字母布局用它自己的布局标识分家（各自的标识是 ASCII，见 CustomKeyboardLayouts），不并成一段；
 * 血缘留给后面单独一单。键盘侧决定读写哪一节与面板要知道看哪一节都调这里，拼法只有一处。
 */
fun tapFieldFingerprint(profile: InputProfile): String = tapLayoutFingerprint(
    "kb/" + tapLayoutId(profile.language.id, profile.scheme.id, profile.layout.id, customLayout = false),
)
