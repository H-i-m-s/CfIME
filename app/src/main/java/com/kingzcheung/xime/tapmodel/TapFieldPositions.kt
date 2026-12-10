package com.kingzcheung.xime.tapmodel

/**
 * 把布局的行（从上到下，每行是一颗颗键的字母，合并键写成整组，如 `"as"`）编成位置号：代表字母 → 位置号。
 *
 * 规则只有一条：行按上到下的顺序排，行内按左到右的顺序排，一颗键一个号，从 0 起——就是这套布局行结构里的
 * 行优先序号（见 [TapOffsetData.slots]）。合并键只占一个号，代表字母是组里第一个，和键表里的那是同一颗键
 * （见 `TapKey.position`）。
 *
 * 为什么号必须从布局的行结构来，而不能「这次排第几就算第几」：号要写进存盘、要跨进程认回来，还要能被两种
 * 字母排列共用。测量回调的先后、HashMap 的迭代顺序、重建过一次布局之后的次序，都不是布局的性质，拿它们
 * 编号，同一颗键下次可能拿到另一个号，存下来的数据就对错了键。行的先后与行内键的先后是布局自己写着的，
 * 反复重建也不变；换一种字母排列（同样三行 10/9/7 颗键）也一样——这正是二十六键的几套排列能共用同一份
 * 数据的原因（见 tapFieldFingerprint）。
 *
 * 设置里的学习情况页与键盘自己都用这一个函数：面板手上只有布局的行、键盘手上也只有布局的行，
 * 两边按同一把尺子编号，画出来的格子才能对上真正学到的那颗键。
 *
 * 两处不算键，不占号（也不该出现在行里）：不是字母的项、字母里混了非 a-z 的项。半角标点（`;` 之类）
 * 不是字母键，进了也只会把后面所有键的号推歪一位。
 *
 * 已知的取舍：分体键盘会把十四键的合并键拆成两颗（见 SplitKeyboardGeometry.splitStraddlingPairs），
 * 拆开的那两颗在布局的行里仍然是一个组、一个号，所以只有组里第一个字母还带着号，第二个没有位置——
 * 它既不判也不记，不会把两颗键的落点混进同一个号里。
 */
internal fun tapFieldPositions(rows: List<List<String>>): Map<Char, Int> {
    val positions = LinkedHashMap<Char, Int>()
    var next = 0
    for (row in rows) {
        for (entry in row) {
            val letters = entry.lowercase()
            // 不是字母、或者字母里混了非 a-z（标点、数字、空格）都不算这颗键盘上的位置。
            if (letters.isEmpty() || letters.any { it !in 'a'..'z' }) continue
            positions[letters[0]] = next
            next++
        }
    }
    return positions
}
```

Hmm: `internal` in tapmodel — used from ui.keyboard and ui.settings ✓ same module ✓.

Wait, one issue: `tapFieldPositions` name vs. `tapFieldPositions` map param in LetterGeometry — I'll name the param `tapPositions`.

Also: the KDoc references `SplitKeyboardGeometry` and `tapFieldFingerprint` — the latter is in settings package → KDoc link won't resolve; plain text is fine (KDoc links to unresolvable symbols just don't link; in Kotlin, `[X]` unresolved is only a lint warning). Existing code does this a lot ✓.

Now write the file.<｜end▁of▁thinking｜>

<｜｜DSML｜｜ calls>
<｜｜DSML｜｜ invoke name="write">
<｜｜DSML｜｜ parameter name="content" string="true">package com.kingzcheung.xime.tapmodel

/**
 * 把布局的行（从上到下，每行是一颗颗键的字母，合并键写成整组，如 `"as"`）编成位置号：代表字母 → 位置号。
 *
 * 规则只有一条：行按上到下的顺序排，行内按左到右的顺序排，一颗键一个号，从 0 起——就是这套布局行结构里的
 * 行优先序号（见 [TapOffsetData.slots]）。合并键只占一个号，代表字母是组里第一个，与键表里的是同一颗键
 * （见 `TapKey.position`）。
 *
 * 为什么号必须从布局的行结构来，而不能「这次排第几就算第几」：号要写进存盘、要跨进程认回来，还要能被两种
 * 字母排列共用。测量回调的先后、HashMap 的迭代顺序、重建过一次布局之后的次序，都不是布局的性质，拿它们
 * 编号，同一颗键下次可能拿到另一个号，存下来的数据就对错了键。行的先后与行内键的先后是布局自己写着的，
 * 反复重建也不变；换一种字母排列（同样三行十/九/七颗键）也不变——这正是二十六键的几套排列能共用同一份
 * 数据的原因（见 `tapFieldFingerprint`）。
 *
 * 设置里的学习情况页与键盘自己都用这一个函数：面板手上只有布局的行，键盘手上也只有布局的行，
 * 两边按同一把尺子编号，画出来的格子才对得上真正学到的那颗键。
 *
 * 两类项不算键，也不占号：不是字母的项、字母里混了非 a-z 的项（标点、数字、空格）。它们不该出现在这几个
 * 字母键盘的行里，真出现了也宁可跳过——占了号会把后面所有键的号推歪一位，而那一歪是静默的。
 *
 * 已知的取舍：分体键盘会把十四键的合并键拆成两颗（见 SplitKeyboardGeometry.splitStraddlingPairs），
 * 拆开的那两颗在布局的行里仍然是一个组、一个号，所以只有组里第一个字母还带着号，第二个没有位置——它既不判
 * 也不记。宁可少一颗，也不能让两颗键的落点挤进同一个号。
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
