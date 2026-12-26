package com.kingzcheung.xime.tapmodel

/**
 * 非字母「划界键」的位置号起点：位置号 >= 这个数的键只进几何与最近键竞争，不进统计数组、
 * 不落盘、也不作为 [correctTapByField] 的返回值。
 *
 * 字母位置号仍是从 0 起的槽位号（14 / 17 / 26，最多 26 个，远不到这里），所以划界键另起高位段，
 * 绝不挤占或移位字母号——旧存档仍按原来的位置号认键，原样兼容。划界键按自己稳定的槽位标识
 * 排序后从 [TAP_FIELD_BOUNDARY_POSITION_BASE] 起依次编号（见 [com.kingzcheung.xime.ui.keyboard.LetterGeometry.tapFieldKeys]）。
 */
const val TAP_FIELD_BOUNDARY_POSITION_BASE: Int = 1000

/**
 * 把**来源那套布局**的标准排布（从上到下的行，每行是一颗颗键，合并键写成整组如 `"as"`）编成位置号：
 * 代表字母 → 位置号。
 *
 * 规则只有一条：行按上到下的顺序排，行内按左到右的顺序排，一颗键一个号，从 0 起——就是来源那套布局里的
 * 行优先序号（见 [TapOffsetData.slots]）。合并键只占一个号，代表字母是组里第一个。
 *
 * 为什么号必须从布局的行来，而不能「这次排第几就算第几」：号要写进存盘、要跨进程认回来，还要能被不同的
 * 字母排列共用。测量回调的先后、HashMap 的迭代顺序、重建过一次布局之后的次序，都不是布局的性质，拿它们
 * 编号，同一颗键下次可能拿到另一个号，存下来的数据就对错了键。
 *
 * 为什么是「来源」那套的行，而不是当前这套：当前布局可以合并两颗键、挪动字母，行里的次序随时会变；来源那套
 * 是它复制自的标准排布，不会跟着改。字母只用来查位置——当前这颗键的第一个字母在来源排布里是第几颗，它就是
 * 第几个位置。于是合并两颗之后，被合并掉的那个字母的位置空着，后面的键一位都不动。
 *
 * 来源那套自己可能是合并布局（十四键的来源是十四键）：这时它的标准排布就是它合并后的样子，按它的键数算位置，
 * 合并键取组里第一个字母去查。所以这张表的大小是来源那套的键数（二十六、十四、十七），不是二十六定死。
 *
 * 两类项不算键，也不占号：不是字母的项、字母里混了非 a-z 的项（标点、数字、空格）。它们不该出现在这几个
 * 字母键盘的行里，真出现了也宁可跳过——占了号会把后面所有键的号推歪一位，而那一歪是静默的。
 *
 * 查不到就查不到：表里没有的字母，那颗键没有位置，既不判也不记（键表那边见 `TapKey.position`）。
 *
 * 已知的取舍：分体键盘会把十四键的合并键拆成两颗（见 SplitKeyboardGeometry.splitStraddlingPairs），
 * 拆开的那两颗在行里仍然是一个组、一个号，所以只有组里第一个字母还带着号，第二个没有位置——它既不判也不记。
 * 宁可少一颗，也不能让两颗键的落点挤进同一个号里。
 */
internal fun tapFieldPositions(rows: List<List<String>>): Map<Char, Int> {
    val positions = LinkedHashMap<Char, Int>()
    var next = 0
    for (row in rows) {
        for (entry in row) {
            val letters = entry.lowercase()
            if (letters.isEmpty() || letters.any { it !in 'a'..'z' }) continue
            positions[letters[0]] = next
            next++
        }
    }
    return positions
}
