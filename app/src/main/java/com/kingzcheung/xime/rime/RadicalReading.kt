package com.kingzcheung.xime.rime

import android.content.Context
import com.kingzcheung.xime.handwriting.HanziPinyin
import com.kingzcheung.xime.settings.RadicalReadingPlace
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 拆字注音：候选旁边（位置一）借候选注释这条通道送出去，候选行上方（位置二）和展开页另有去处。
 *
 * 拆字输入（Rime 方案里的 uU／u'u，26 键全拼和小鹤双拼上才有；以及 App 侧工具栏另开的拆字模式）
 * 的候选来自拆字词典，方案里已经把候选注释擦掉了，注释本来就是空串，正好拿去放读音。
 * 读音规则一条都不在这里重写，全用 [HanziPinyin]（和手写候选同一套）：
 * 表还没读进来时它给空列表，这一帧就不加读音，等下一帧自然补上。
 *
 * 管三种位置：候选旁边用 [shouldShow]，候选行上方用 [shouldShowAbove]，展开页用 [shouldShowInExpanded]。
 * 展开页的候选是另一条数据（expandedCandidates），注释另由服务层在装载时换成读音。
 * 候选行上方只显示当前高亮那一个字的读音，由候选栏按拼音样式自己画（见 CandidateBar），不走候选注释这条通道。
 * 候选注释设置（显示／自动／隐藏、拼音／释义）在本模块里一概不读：注释栏画不画由界面按那个设置自己定。
 */

/** 拆字输入：26 键全拼打出来是 uU…，双拼的 u 音节带分隔符，是 u'u…。 */
internal fun isRadicalInput(inputText: String): Boolean =
    inputText.startsWith("uU") || inputText.startsWith("u'u")

/**
 * 这一帧算不算拆字输入。两条路并列：
 * 一是 Rime 方案里的 uU／u'u 拆字（看编码前缀），
 * 二是 App 侧的拆字模式（候选状态里的标记，那里编码栏只显示用户按下的部件码，没有前缀可看）。
 */
internal fun isRadicalSession(inputText: String, radicalLookup: Boolean): Boolean =
    radicalLookup || isRadicalInput(inputText)

/** 这一帧要不要把候选注释换成读音：开关开着、位置是候选旁边、而且真的是拆字输入。 */
internal fun shouldShow(context: Context, radicalInput: Boolean): Boolean =
    SettingsPreferences.radicalReading(context) &&
        SettingsPreferences.radicalReadingPlace(context) == RadicalReadingPlace.ROW &&
        radicalInput

/**
 * 候选行上方这一帧要不要显示读音：开关开着、位置是候选行上方、而且真的是拆字输入。
 * 这里只管开关和位置；显示哪一条、查不到怎么办由候选栏定（只给当前高亮那个候选，查不到就不画读音、编码照常显示）。
 */
internal fun shouldShowAbove(context: Context, radicalInput: Boolean): Boolean =
    SettingsPreferences.radicalReading(context) &&
        SettingsPreferences.radicalReadingPlace(context) == RadicalReadingPlace.ABOVE &&
        radicalInput

/**
 * 候选行上方（位置二）当前高亮候选的读音：开关/位置没生效、高亮候选为空、读音表还没读进来时都是空串。
 * 高亮换字时 [candidate] 变了读音自然跟着换；屏幕候选栏和实体键盘候选卡共用这一支。
 */
internal fun radicalReadingAbove(
    shown: Boolean,
    candidate: String,
    lookup: (List<String>) -> List<String>,
): String = if (!shown || candidate.isEmpty()) "" else lookup(listOf(candidate)).firstOrNull().orEmpty()

/**
 * 展开页那一帧要不要把候选注释换成读音：开关开着、位置是候选旁边或只在展开页、而且真的是拆字输入。
 * 收起态不用这个（[shouldShow] 只认候选旁边）。
 */
internal fun shouldShowInExpanded(context: Context, radicalInput: Boolean): Boolean {
    if (!SettingsPreferences.radicalReading(context)) return false
    val place = SettingsPreferences.radicalReadingPlace(context)
    return (place == RadicalReadingPlace.ROW || place == RadicalReadingPlace.EXPANDED) &&
        radicalInput
}

/**
 * 每个候选一条读音，和 [texts] 一一对应；查不到读音的那条给空串（候选本身照样留着）。
 * 返回空列表表示读音表还没读完，调用方照原注释显示，别拿空表去顶候选列表。
 */
internal fun commentsFor(context: Context, texts: List<String>): List<String> {
    HanziPinyin.load(context)
    return HanziPinyin.comments(texts)
}
