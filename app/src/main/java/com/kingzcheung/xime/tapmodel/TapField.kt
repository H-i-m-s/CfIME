package com.kingzcheung.xime.tapmodel

/**
 * 算好的一张位移场：整块键盘区按固定格距切成小格，每格的横向、纵向修正量（dp）事先算好。
 *
 * 判定线程只查这张表，不必在按键线程上对着每颗键算一圈带幂次的权重——那里算不动，
 * 也不该算：加权、求幂都要几十倍于一次查表的时间。表在后台算（[rasterizeTapField]）。
 *
 * 只有光栅化函数能造出这个类型（构造函数是模块内部的），所以里面的数一定走过限幅与有限性检查。
 * 建好之后不再改变：结算侧每算完一张就整体换一份新的，读的人要么看到旧的、要么看到新的，
 * 不会看到算到一半的表。
 *
 * 格中心在 left + (column + 0.5) × spacing、top + (row + 0.5) × spacing；列数、行数是格数
 * （键盘区宽高除以格距向上取整），所以最右一列、最下一行的中心离右边界、下边界不到半格，
 * 可能在内也可能在外：查表时把下标钳在两端即可，边界外那一侧按边上的格取平。
 */
class TapField internal constructor(
    /**
     * 这套几何是按哪一版键位量出来的，由调用方给，原样保存。
     *
     * 它不参与任何计算，只回答一件事：这张场还配不配当前布局。场里的数是坐标上的修正量，
     * 布局一换（换语言、改键宽、换横竖屏），同一对坐标就不再是同一颗键，照旧用这张场
     * 会把落点挪到别处去。判定侧每次拿当前布局报上来的版本跟这里比，对不上就不用。
     */
    val layoutVersion: Int,
    /**
     * 这套几何本身的签名（见 [TapFieldGeometry.geometrySignature]），按它算出来的场原样带着。
     *
     * 与 [layoutVersion] 一样只回答「这张场还配不配当前键位」，不参与任何计算；不同的是它直接来自
     * 几何里的各键矩形，即使版本号因漏换、被绕过而相同，键位真变了也照样对不上，判定退回不改判。
     */
    val geometrySignature: String,
    /** 键盘区左上角的横坐标（dp，键盘根坐标）。 */
    val left: Float,
    /** 键盘区左上角的纵坐标（dp，键盘根坐标）。 */
    val top: Float,
    /** 格距（dp）：相邻两格中心的距离，横纵相同。 */
    val spacing: Float,
    /** 列数（横向格数），至少 1。 */
    val columns: Int,
    /** 行数（纵向格数），至少 1。 */
    val rows: Int,
    correctionsX: FloatArray,
    correctionsY: FloatArray,
) {
    /** 横向修正量（dp，行优先）：往右为正。 */
    private val xs: FloatArray = correctionsX.copyOf()

    /** 纵向修正量（dp，行优先）：往下为正。 */
    private val ys: FloatArray = correctionsY.copyOf()

    init {
        // 表的位置与格距一旦不是有限的正数，格中心的坐标就是 NaN 或反向的，
        // 查表时算出来的下标会落在数组外面，与其在这里放过去、到判定时再崩，不如就地拒掉。
        require(left.isFinite() && top.isFinite()) { "left: $left, top: $top" }
        require(spacing.isFinite() && spacing > 0f) { "spacing: $spacing" }
        require(columns > 0) { "columns: $columns" }
        require(rows > 0) { "rows: $rows" }
        // 一格两轴各一个数：长度对不上说明调用方按另一套行列数拼的表，
        // 读出来的格会张冠李戴，而错位的数据比没有数据更难查。
        require(xs.size.toLong() == columns.toLong() * rows && ys.size == xs.size) {
            "xs: ${xs.size}, ys: ${ys.size}, ${columns} × $rows"
        }
        // 非有限值漏进来以后，查表得到的落点会是 NaN，判定再也不会给出任何结果。
        // 光栅化那边本该把这种格取零，这里是最后一道：真漏了一个就直接报错，不带着坏表往下跑。
        require(xs.all { it.isFinite() } && ys.all { it.isFinite() }) { "修正量里有非有限值" }
    }

    /** 第 [column] 列、第 [row] 行那一格的横向修正量（dp，往右为正）。 */
    fun correctionX(column: Int, row: Int): Float = xs[index(column, row)]

    /** 第 [column] 列、第 [row] 行那一格的纵向修正量（dp，往下为正）。 */
    fun correctionY(column: Int, row: Int): Float = ys[index(column, row)]

    private fun index(column: Int, row: Int): Int {
        require(column in 0 until columns && row in 0 until rows) { "格: $column, $row" }
        return row * columns + column
    }
}
