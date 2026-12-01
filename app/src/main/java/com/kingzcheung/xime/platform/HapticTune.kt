package com.kingzcheung.xime.platform

/**
 * 本机能给出的振动调节方式。设置页据此决定给连续滑杆、档位选择器，还是都不给。
 *
 * 各家给的粒度不一样：小米的 HapticFeedbackUtil 收的是 0..1 的强度比例，OPPO、魅族、华为按整数档走各自
 * 的效果编号，锤子只有一个效果。设置页不该把这层差异摊给用户，所以先在平台层归一成三种形态，
 * 页面只认「连续 / 几档 / 不能调」。
 */
sealed interface HapticTune {

    /** 连续强度，取值 0..255，0 表示用引擎默认强度。 */
    data object Continuous : HapticTune

    /** 固定档位，取值 1..[levels]。 */
    data class Stepped(val levels: Int) : HapticTune
}
