package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect

/**
 * 一套键盘量出来的几何：各字母键的矩形、键盘区的四条边、这一版键位的版本号。
 *
 * 由调用方在布局量好之后送进模型（见 [TapOffsetModel.setGeometry]），模型自己不去问布局：
 * 这个模型是纯 Kotlin、在电脑上就能测的，一旦伸到界面那一层去要坐标，结算的测试就得先起一块键盘，
 * 也就再也没法在没有设备的情况下验证。
 *
 * 长度全部用同一种单位，按 [TapOffsetConfig.fieldSpacing] 的口径是 dp。矩形、四条边、格距混用
 * dp 与像素时，算出来的修正量会差一个 density 倍，判定照那个量挪落点，挪出半颗键，改判就全乱了。
 *
 * 构造之后不再改变：模型把它存下来，结算线程每算一张场读一遍，读到的永远是一套完整的几何。
 */
class TapFieldGeometry(
    /**
     * 这一版键位的版本号，由调用方给，模型原样带进场快照（见 [TapFieldSnapshot.layoutVersion]）。
     * 判定侧拿它跟当前布局比，对不上就不用这张场：坐标一样时不一定是同一颗键。
     */
    val layoutVersion: Int,
    /** 各键的矩形（同一种长度单位，左上角加宽、高），按位置号排（见 [TapOffsetData]）。 */
    keys: Map<Int, LetterKeyRect>,
    /** 键盘区左边界。 */
    val left: Float,
    /** 键盘区上边界。 */
    val top: Float,
    /** 键盘区右边界。 */
    val right: Float,
    /** 键盘区下边界。 */
    val bottom: Float,
    /**
     * 划界键（位置号 >= [TAP_FIELD_BOUNDARY_POSITION_BASE]）的短标签：位置号 → 占位文字。
     * 只给设置页示意图的占位格画字用，判定与场都不读它；字母键不在里面。
     */
    labels: Map<Int, String> = emptyMap(),
) {
    /** 拷一份：量布局的一方之后复用或清空自己那张表，不该把已经存下来的几何改掉。 */
    val rects: Map<Int, LetterKeyRect> = LinkedHashMap(keys)

    /** 拷一份划界键的短标签，见构造参数 [labels]。 */
    val labels: Map<Int, String> = LinkedHashMap(labels)

    /**
     * 这套几何是哪一套键位的签名：由它自己的 [rects] 用 [tapFieldGeometrySignature] 算出来，
     * 不接受调用方另传，保证签名与几何里的坐标同源。位移场带着算场时这份几何的签名，
     * 判定时拿它和当前几何的签名比，对不上就不用那张场（见 [correctTapByField]）。
     */
    val geometrySignature: String = tapFieldGeometrySignature(rects)

    init {
        // 四条边只要有一项不是有限数，格中心就可能是 NaN；退化的矩形一个格都切不出来。
        require(left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()) {
            "键盘区: $left, $top, $right, $bottom"
        }
        require(right > left && bottom > top) { "键盘区: $left, $top, $right, $bottom" }
        // 空表不是一套几何，是量布局失败了：照它算出来的场处处为零，看起来像在工作，其实什么都没学。
        require(this.rects.isNotEmpty()) { "没有键" }
        for ((position, rect) in this.rects) {
            // 位置号从 0 开始，负数说明量布局那边把下标算错了。
            require(position >= 0) { "position: $position" }
            // 量不全的矩形换算不出中心与宽高，光栅化会直接把它判坏。
            require(rect.measurable) { "位置 $position: ${rect.x}, ${rect.y}, ${rect.width}, ${rect.height}" }
        }
    }
}
