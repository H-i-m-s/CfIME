package com.kingzcheung.xime.tapmodel

import com.kingzcheung.xime.keyboard.LetterKeyRect
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 一次点按要不要改判成旁边的键，按位移场判定：返回 null 表示不改判，否则是应当改判成的位置号。
 *
 * 判定只看这一件事：把落点按场挪一下，再在挪过之后的位置上找最近的键。这里不假定手指是往左右还是往上下
 * 去了，也不看单颗键学到的偏移；于是斜着落的、四颗键交界处的、宽窄不一的键都走同一条路，
 * 结果只取决于「挪完以后离谁近」。
 *
 * [key] 是按下的那颗键的位置号（见 [TapOffsetData]），[x]、[y] 是落点在这颗键里的比例（0..1，左上角为 0），
 * [rects] 是各键的矩形，按位置号排（键盘根坐标），含只划界的非字母键（位置号 >= [TAP_FIELD_BOUNDARY_POSITION_BASE]），
 * [field] 是当前这张位移场（可以直接为空），
 * [layoutVersion] 是当前布局的版本号，[geometrySignature] 是当前几何本身的签名（与 [layoutVersion]
 * 同源，见 [TapOffsetLearning]），[band]、[margin] 是腹地半径与领先量（都以键宽为 1），
 * [enabled] 是开关。
 *
 * 位置号而不是字母：判定只回答「这一下是哪颗键」，与键帽上印着哪个字母无关；字母到最后一刻才用（见按键侧那张表）。
 *
 * 纯函数：不读快照、不碰存盘、不加锁、不建线程，一次调用除了返回值不建对象，
 * 遍历只发生在几何里的键上（最多 26 颗）。场里的大数在后台算好了（[rasterizeTapField]），
 * 这里只做一次双线性插值和一圈距离计算。
 *
 * 依次是：
 * 1. 开关关着、几何里取不到这颗键、几何量不全，都不改；
 * 2. 两根轴的落点偏差都不到 [band]，就还在键心附近的腹地，不改；
 * 3. 场为空、或者场的布局版本或几何签名与当前不符，不改——这等于退回纯几何，而纯几何不偏不倚就是不改；
 * 4. 落点换算成键盘根坐标；
 * 5. 在这一点上插出修正量；
 * 6. 落点减去修正量，得到「手指本来想按的位置」；
 * 7. 在这个位置上找最近的一颗键，距离按键自己的宽、高归一化；
 * 8. 最近的还是按下的那颗，不改；最近的是只划界的非字母键（位置号 >= [TAP_FIELD_BOUNDARY_POSITION_BASE]）
 *    也不改——划界键只参与竞争，永不作为改判目标；
 * 9. 最近键要近出 [margin] 才改判；
 * 10. 两者距离完全相等时算分不出胜负，不改。
 */
fun correctTapByField(
    key: Int,
    x: Float,
    y: Float,
    rects: Map<Int, LetterKeyRect>,
    field: TapField?,
    layoutVersion: Int,
    geometrySignature: String,
    band: Float,
    margin: Float,
    enabled: Boolean,
): Int? {
    // 开关关着就什么都不动；位置号本身是调用方给的，不必像字母那样先校验范围。
    if (!enabled) return null
    val cur = rects[key] ?: return null
    if (!cur.measurable) return null

    val nx = x - 0.5f
    val ny = y - 0.5f
    // 比例不是有限数（量测没量出来，或者调用方拿错了值）时，往后每一步都会算出 NaN，
    // 距离比较一律为假，「最近的键」就变成谁先被遍历到，结果是随机的。按不改判处理。
    if (!nx.isFinite() || !ny.isFinite()) return null
    // 两个门槛不是有限数时，下面的比较同样全为假，等于悄悄放行了所有按键，比不改判更糟。
    if (!band.isFinite() || !margin.isFinite()) return null

    // 腹地：两轴都离键心不到 band，手指还在键帽中间，没有往邻键去的意思。
    if (abs(nx) < band && abs(ny) < band) return null

    val grid = field ?: return null
    // 场是按某一份几何（某一版键位）量出来的：布局一换，同样的坐标就不再落在同一颗键上，场里的数会把落点
    // 挪到别处去，改判就会指向一颗看起来毫无关系的键。版本号与几何签名都得对得上：版本号是正常换几何时的
    // 判据，几何签名是兜底——万一版本号没跟着换（漏触发、被绕过），键位真变了签名也对不上，
    // 这时照样退回纯几何、不改判。
    if (grid.layoutVersion != layoutVersion || grid.geometrySignature != geometrySignature) return null

    // 落点换算成键盘根坐标：后面跟键心比距离、跟场里查修正量，都得用同一个坐标系。
    val tapX = cur.x + x * cur.width
    val tapY = cur.y + y * cur.height

    // 格是离散的，落点一般落在四格之间。取最近一格会在格与格的边界上跳一下：同一片地方相邻的
    // 两个落点得到差出半个格距的修正量，改判跟着在边界上来回翻。按小数部分加权插值不会。
    val column = ((tapX - grid.left) / grid.spacing - 0.5f).coerceIn(0f, (grid.columns - 1).toFloat())
    val row = ((tapY - grid.top) / grid.spacing - 0.5f).coerceIn(0f, (grid.rows - 1).toFloat())
    val column0 = column.toInt()
    val row0 = row.toInt()
    // 最右一列、最下一行的格中心离键盘区边界不到半格，可能落在边界之外：那里的右下角不许越界，
    // 钳在边上的格，与 [TapField] 里「边界外按边上的格取平」是同一句话。
    val column1 = minOf(column0 + 1, grid.columns - 1)
    val row1 = minOf(row0 + 1, grid.rows - 1)
    val fx = column - column0
    val fy = row - row0
    val correctionX = blend(
        grid.correctionX(column0, row0), grid.correctionX(column1, row0),
        grid.correctionX(column0, row1), grid.correctionX(column1, row1),
        fx, fy,
    )
    val correctionY = blend(
        grid.correctionY(column0, row0), grid.correctionY(column1, row0),
        grid.correctionY(column0, row1), grid.correctionY(column1, row1),
        fx, fy,
    )

    // 减而不是加：场里存的是「这一带的落点相对键心偏到哪儿去了」（往右、往下为正），
    // 落点减去它，剩下的才是手指本来想按的位置。
    val movedX = tapX - correctionX
    val movedY = tapY - correctionY

    var nearest = key
    var nearestDistance = Float.MAX_VALUE
    // 距离完全相等时谁都不算赢：Map 的迭代顺序由实现决定，靠顺序取胜会让同一份输入在同一台设备上
    // 都可能给出不同的结果，而这种差别事后没法复现。
    var tied = false
    for ((position, rect) in rects) {
        if (!rect.measurable) continue
        val distance = normalizedDistance(movedX, movedY, rect)
        if (distance < nearestDistance) {
            nearest = position
            nearestDistance = distance
            tied = false
        } else if (distance == nearestDistance) {
            tied = true
        }
    }
    if (tied) return null
    // 挪过之后还是按下的这颗，没什么可改的。
    if (nearest == key) return null
    // 最近的是只划界的非字母键（位置号 >= [TAP_FIELD_BOUNDARY_POSITION_BASE]）：它只参与几何竞争，
    // 让边缘字母不再往非字母区扩张，但永不被当作改判目标——交回原按键字母，与真实打字一致。
    if (nearest >= TAP_FIELD_BOUNDARY_POSITION_BASE) return null
    // 领先量用的是同一把尺子（归一化距离）：只近一点点不算数，统计噪声不至于把正常的按键
    // 翻成别的键。
    return if (normalizedDistance(movedX, movedY, cur) - nearestDistance > margin) nearest else null
}

/**
 * 四个角按小数部分加权：先沿横轴各插一次（上边、下边），再沿纵轴把两条结果插一次。
 *
 * 参数依次是左上、右上、左下、右下，与查表时的行列下标一致。
 */
private fun blend(left0: Float, right0: Float, left1: Float, right1: Float, fx: Float, fy: Float): Float {
    val top = left0 + (right0 - left0) * fx
    val bottom = left1 + (right1 - left1) * fx
    return top + (bottom - top) * fy
}

/**
 * 落点到一颗键的距离，按键自己的宽、高归一化。
 *
 * 不这么归一化，宽窄不一的键盘（一排放不下十颗、或者用户把某颗键改宽了）里，同一段绝对距离
 * 在宽键上只是一点点、在窄键上却是半个键，两者没法放在一起比。
 * 比的是键心而不是别的点：偏移已经由场在坐标上抵掉了，这里只回答「几何上更像哪颗」。
 */
private fun normalizedDistance(x: Float, y: Float, rect: LetterKeyRect): Float =
    hypot((x - rect.centerX) / rect.width, (y - rect.centerY) / rect.height)
