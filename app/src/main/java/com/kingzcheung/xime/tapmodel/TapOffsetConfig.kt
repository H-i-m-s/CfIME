package com.kingzcheung.xime.tapmodel

/**
 * 落点偏移学习与改判的全部调参点。数值都以键宽（或键高）为 1，换设备、换键盘尺寸后含义不变；
 * 调参只改这里的默认值，别的地方不再出现这些数。
 *
 * 这里同时管着两件事，它们解决的不是同一个问题：
 * - 收缩（[shrinkGlobal]、[shrinkKey]）解决「样本少」：攒得少的时候不敢相信这颗键的均值，先退回全区。
 * - 衰减（[halfLifeTaps]）解决「样本旧」：握姿、拿手机的方式会变，旧样本必须淡出，否则换一次握姿
 *   要重新按很久才拉得回来。收缩看 n 与 K 的比，衰减看每次按键乘掉的系数，谁也替代不了谁。
 *
 * 两个 K 的初值按手感定的，不是量出来的：攒到 K 个样本时，这一层才和它的上一层各占一半——
 * 全区层的上一层是 0（还没数据就是没偏移），键层的上一层是全区。
 * - [shrinkGlobal] 全区层（40）：所有键混在一起，各种习惯互相抵消，只当兜底；40 个样本就有一半
 *   分量，冷启动时先有个大致方向。
 * - [shrinkKey] 键层（50）：只算一颗键自己的样本，噪声比全区大，所以比全区慢一点才取代它。
 *
 * 衰减按「按键次数」算，不按时间：不需要时间戳，也不会被系统时钟跳变影响；代价是长期不打字的
 * 那段时间不会老化（没有按键就没有衰减），回来接着打时还带着上次握姿的记忆，要按一段才会换过来。
 * 这是已知的取舍。
 *
 * 另外三个是判定用的：
 *
 * - [limit] 截断：学出来的偏移最多算到四分之一格。人习惯偏一点是常态，偏得超过这个量说明
 *   统计里混进了别的东西（换手、换握姿），照那个值算会把键心附近也吃掉。
 * - [band] 边界带：横向、纵向的落点偏移都不到这个数，就还在键心附近的腹地，永不改判。
 *   取 0.3 是把正常落在键心附近的那一大批按键先挡掉，不用再算距离；只有贴着键边的一圈
 *   才继续往下判，真正能改判的还要更靠边——光靠 [limit] 那点偏移，0.3 处赢不出 [margin]。
 * - [margin] 领先量：邻键的期望中心要比当前键的近出这么多才改判。留 0.1 是为了让「近一点点」
 *   不算数，统计噪声不至于把正常的按键翻成别的字母。
 *
 * 最后两项是位移场（[rasterizeTapField]）的：它凭空算出一张表，从哪里取数、取多细归它自己定。
 */
data class TapOffsetConfig(
    val shrinkGlobal: Float = 40f,
    val shrinkKey: Float = 50f,
    /**
     * 半衰期（按次数）：每按 [halfLifeTaps] 次，旧数据的分量减半。衰减系数 λ = 0.5^(1/[halfLifeTaps])，
     * 稳态样本数 1/(1-λ)——2000 次时约 2885，这是公式的推论，不是写死的常量。
     * 取 2000 是按一个人一天几千下、习惯一两周才变一次估的：换握姿后大约几千下就能把偏移拉回来。
     */
    val halfLifeTaps: Float = 2000f,
    /**
     * 环缓冲容量（条）。写作侧只往这里塞记录，结算侧一次取走；满了丢新的，不覆盖旧样本。
     * 256 条大约是一两秒的打字量，够结算一秒钟跑一次的节奏。
     */
    val bufferCapacity: Int = 256,
    val limit: Float = 0.25f,
    val band: Float = 0.30f,
    val margin: Float = 0.10f,
    /**
     * 位移场的格距（dp）：整块键盘区按这个尺度切成小格，逐格存一个修正量。
     *
     * 取 4 是想比一颗键（30~50 dp）细一个量级：格子粗到半颗键时，同一颗键上下的落点会分进
     * 不同的格，改判在格边界上跳；细到 1 dp 时格数涨到十六倍，算力与内存都不划算，
     * 而插值本来就把格与格之间过渡掉了。与几何用同一种长度单位，见 [TapFieldGeometry]。
     */
    val fieldSpacing: Float = 4f,
    /**
     * 位移场的幂次：每格修正量按各键典型落点的距离倒数加权，权重的幂次就是它。
     *
     * 越大越接近硬边界（只有最近的那颗键说了算），两键之间没有过渡，落点在交界处会跳；
     * 越小越平缓，单颗键的偏移被邻键摊薄，精确插值那条性质也就没了。取 8 是两头都留了余地。
     */
    val fieldPower: Float = 8f,
) {
    init {
        // 收缩公式的分母是 n + K：K 必须为正，否则没有样本时会除零、有样本时也失去意义。
        // 半衰期同样必须为正，否则算出来的衰减系数不是 (0,1) 里的数，n 会发散或每次归零。
        // 容量为 0 的缓冲一条都写不进去，等于功能没开，直接拒掉。
        // 其余三个直接决定改不改判，负数或 NaN 会让截断失效，与其带着算错的模型跑，不如在构造时拒掉。
        require(shrinkGlobal.isFinite() && shrinkGlobal > 0f) { "shrinkGlobal: $shrinkGlobal" }
        require(shrinkKey.isFinite() && shrinkKey > 0f) { "shrinkKey: $shrinkKey" }
        require(halfLifeTaps.isFinite() && halfLifeTaps > 0f) { "halfLifeTaps: $halfLifeTaps" }
        require(bufferCapacity > 0) { "bufferCapacity: $bufferCapacity" }
        require(limit.isFinite() && limit >= 0f) { "limit: $limit" }
        require(band.isFinite() && band >= 0f) { "band: $band" }
        require(margin.isFinite() && margin >= 0f) { "margin: $margin" }
        // 格距为零或负数切不出格，切出来的格中心也会朝反方向排；幂次为零则权重处处是 1，
        // 所谓「最近的键说了算」就退化成所有键取平均。两者不是有限数时算出来的表整片是 NaN。
        require(fieldSpacing.isFinite() && fieldSpacing > 0f) { "fieldSpacing: $fieldSpacing" }
        require(fieldPower.isFinite() && fieldPower > 0f) { "fieldPower: $fieldPower" }
    }
}
