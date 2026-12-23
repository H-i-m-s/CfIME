package com.kingzcheung.xime.service

/**
 * 新一段组合开始时交给候选引擎（26 键、双拼、14 键、九键首词历史）的左侧上文。
 *
 * 候选排序以前直接拿宿主输入框光标前的原始文字，有的宿主刚上屏还没回显（读回空串、或只回显了前一截），
 * 候选于是丢了刚选完的词；联想读的则是 [PredictionManager.lastCommittedText]——已经和光标回执对过的那一份。
 * 这里让两者对上：宿主读回的是旧快照时改用已上屏文字，其余情况以宿主为准。
 *
 * 引擎的按键线程也会读（见 XimeInputMethodService.readCandidateLeftContext），[known] 由那份 volatile
 * 字段取，不会读到没发布出去的旧值。
 */
internal object CandidateLeftContext {
    /**
     * 能不能读、读回来怎么取。[internalTarget] 键盘自己的输入框（剪贴板搜索等）、[t9Partial] 九键还有没决的
     * 数字段、[secret] 密码框：一律没有上文。[host] 现读宿主输入框光标前的文字，读不到、抛异常按 null 算。
     * [known] 联想记着的已上屏文字；[length] 交给引擎的字数上限。
     *
     * 不看候选栏上还留着的编码（[CandidateState.inputText]）：上一段编码是异步从界面上清掉的，新组合开始时
     * 它可能还在，而它本来就不在宿主输入框里，挡在这里只会把刚上屏的词一并挡掉。
     */
    fun read(
        internalTarget: Boolean,
        t9Partial: Boolean,
        secret: Boolean,
        host: () -> String?,
        known: String,
        length: Int,
    ): String? {
        if (internalTarget || t9Partial || secret) return null
        return resolve(runCatching(host).getOrNull(), known, length)
    }

    /**
     * 宿主读回的 [host] 和已知的已上屏文字 [known] 对一遍，取可信的那份（最多 [length] 字）：
     * - 宿主读不到（null）：不知道，返回 null，由引擎按「没有历史」算；
     * - 没有已上屏文字：宿主给什么用什么；
     * - 宿主读回空串、或只是 [known] 的前一截（刚上屏的一段宿主还没回显）：用 [known]；
     * - 其余（和 [known] 一致、宿主更完整、或者对不上——光标挪了位置、框里的字被外部改过）：以宿主为准，
     *   不拿过期记录当上文。
     */
    fun resolve(host: String?, known: String, length: Int): String? {
        if (host == null) return null
        if (known.isEmpty()) return host
        if (host.length <= known.length && known.startsWith(host)) return known.takeLast(length)
        return host
    }
}
