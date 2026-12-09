package com.kingzcheung.xime.tapmodel

/**
 * 落点偏移学习与改判的全部调参点。数值都以键宽（或键高）为 1，换设备、换键盘尺寸后含义不变；
 * 调参只改这里的默认值，别的地方不再出现这些数。
 *
 * 两个 K 是收缩系数：攒到 K 个样本时，这一层才和它的上一层各占一半——全区层的上一层是 0
 * （还没数据就是没偏移），键层的上一层是全区。初值按手感定的，不是量出来的：
 *
 * - [shrinkGlobal] 全区层（40）：所有键混在一起，各种习惯互相抵消，只当兜底；40 个样本就有一半
 *   分量，冷启动时先有个大致方向。
 * - [shrinkKey] 键层（50）：只算一颗键自己的样本，噪声比全区大，所以比全区慢一点才取代它。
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
 */
data class TapOffsetConfig(
    val shrinkGlobal: Float = 40f,
    val shrinkKey: Float = 50f,
    val limit: Float = 0.25f,
    val band: Float = 0.30f,
    val margin: Float = 0.10f,
) {
    init {
        // 收缩公式的分母是 n + K：K 必须为正，否则没有样本时会除零、有样本时也失去意义。
        // 其余三个直接决定改不改判，负数或 NaN 会让截断失效，与其带着算错的模型跑，不如在构造时拒掉。
        require(shrinkGlobal.isFinite() && shrinkGlobal > 0f) { "shrinkGlobal: $shrinkGlobal" }
        require(shrinkKey.isFinite() && shrinkKey > 0f) { "shrinkKey: $shrinkKey" }
        require(limit.isFinite() && limit >= 0f) { "limit: $limit" }
        require(band.isFinite() && band >= 0f) { "band: $band" }
        require(margin.isFinite() && margin >= 0f) { "margin: $margin" }
    }
}
