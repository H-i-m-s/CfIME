package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import com.kingzcheung.xime.ui.i18n.Text
import com.kingzcheung.xime.ui.i18n.UntranslatedContent
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.association.AssociationManager
import com.kingzcheung.xime.association.PersonalAssociationBooster
import kotlin.math.log2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 不再推荐的搭配（设置 › 智能联想 › 用户学习数据）：长按联想词选过「不再推荐」的「上文 → 词」都列在这里，可以逐条撤掉。
 * 屏蔽本身是会淡掉的学习数据，长期没再触发的记录在装载时就被丢掉，所以列出来的就是此刻还在压分的那一批。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedAssociationsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // null = 还没读完：先转圈。读完是空列表才是真的没有记录，两种状态分开显示，免得读完前先闪一句「还没有」。
    var pairs by remember { mutableStateOf<List<PersonalAssociationBooster.BlockedPair>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmingClear by remember { mutableStateOf(false) }

    // 读盘一律放后台线程：表里最多一千多条，主线程读会卡住整页。
    // 每次改动都重读一遍盘，界面上的列表就是磁盘上的样子，不在本地另维护一份增删后的状态。
    suspend fun reload() {
        pairs = withContext(Dispatchers.IO) { AssociationManager.blockedAssociations(context) }
    }
    LaunchedEffect(Unit) { reload() }

    /** 删一条，删完立刻重读：那一行当场消失，不用退出去再进来。 */
    fun remove(pair: PersonalAssociationBooster.BlockedPair) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    AssociationManager.removeBlockedAssociation(context, pair.ctx, pair.word)
                }
                reload()
            } finally {
                busy = false
            }
        }
    }

    // 全部撤销逐个删：撤销只有「按上文 + 词删一条」这一条路，不另做清空整张表的接口，两处行为不会分叉。
    fun clearAll() {
        if (busy) return
        val targets = pairs.orEmpty()
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    targets.forEach { AssociationManager.removeBlockedAssociation(context, it.ctx, it.word) }
                }
                reload()
            } finally {
                busy = false
            }
        }
    }

    // 二次确认：和设置页其它不可撤销的操作同一套写法（同一页的导入确认也是这个）。
    if (confirmingClear) AlertDialog(
        onDismissRequest = { confirmingClear = false },
        title = { Text("撤销全部不再推荐的搭配？") },
        text = { Text("${pairs.orEmpty().size} 条搭配都会恢复推荐。撤销后只能重新长按屏蔽。") },
        confirmButton = {
            Button(onClick = {
                confirmingClear = false
                clearAll()
            }) { Text("全部撤销") }
        },
        dismissButton = { OutlinedButton(onClick = { confirmingClear = false }) { Text("取消") } },
    )

    val current = pairs
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("不再推荐的搭配") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                actions = {
                    // 空表时没什么可撤的：置灰，不弹一个撤 0 条的确认框。
                    TextButton(
                        onClick = { confirmingClear = true },
                        enabled = !busy && current?.isNotEmpty() == true,
                    ) { Text("全部撤销") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        val listState = rememberSettingsSearchListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.settingsGutterScroll(listState)
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
        ) {
            item {
                SettingsNote("这里是你选过不再推荐的搭配。删掉一条就恢复推荐。长期不用的会自己消失。")
            }
            when {
                current == null -> item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "正在读取…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                current.isEmpty() -> item {
                    Text(
                        "还没有屏蔽任何搭配。在候选栏长按联想词可以添加。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
                else -> {
                    // 行本身不套卡片：(index, count) 让同一组行连成一张卡片，行多了也只排看得见的那几行。
                    item { SettingsGroupTitle("已屏蔽 ${current.size} 条搭配", Modifier.padding(top = 8.dp)) }
                    itemsIndexed(current, key = { _, pair -> "${pair.ctx}\t${pair.word}" }) { index, pair ->
                        SettingsGroupRow(index, current.size) {
                            // 上文和词是用户自己的内容，不进翻译表：英文界面下别把「确定」翻成 OK。
                            UntranslatedContent {
                                SettingsListRow(
                                    title = "${pair.ctx} → ${pair.word}",
                                    detail = blockedPairDetail(pair),
                                ) {
                                    IconButton(onClick = { remove(pair) }, enabled = !busy) {
                                        Icon(
                                            Icons.TwoTone.DeleteOutline,
                                            contentDescription = "撤销「${pair.ctx} → ${pair.word}」",
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 行内那行小字：这条屏蔽大概还能压多久，以及上次被记下的时间。
 *
 * 「还能压多久」是从衰减公式反推的，不是估的：强度每 45 天减半（半衰期 HALF_LIFE_DAYS），
 * 残余强度低到 0.03 就会在装载时被丢掉（MIN_BLOCK_STRENGTH，也就是失效门槛）。
 * 所以从当前强度衰到门槛要翻 (强度 ÷ 门槛) 倍，每一倍 45 天，剩余天数 = 45 × log2(强度 ÷ 0.03)。
 * 刚屏蔽时按上文长度分别约：1 字 100 天、2 字 134 天、3 字 149 天、4 字 159 天；
 * 同一个搭配反复屏蔽会叠加分数，显示的也就更久。
 *
 * 下面两个数是拷自 [PersonalAssociationBooster] 的半衰期与门槛：那边一改，这里必须同步改，
 * 否则显示的「还能压多久」就和排序时实际扣分对不上。
 */
private fun blockedPairDetail(pair: PersonalAssociationBooster.BlockedPair): String {
    // 与 [PersonalAssociationBooster] 的 HALF_LIFE_DAYS、MIN_BLOCK_STRENGTH 保持一致。
    val halfLifeDays = 45.0
    val threshold = 0.03
    // 已经低于门槛的不再算天数：下次装载就会被丢掉，什么时候消失只看什么时候再开键盘。
    val remainingText = if (pair.strength < threshold) "即将失效" else {
        // 浮点误差可能让刚屏蔽的两字搭配算出 134.99 天，直接取整不做四舍五入：差一两天不影响「约」。
        val leftDays = (halfLifeDays * log2(pair.strength / threshold)).toInt()
        when {
            leftDays < 1 -> "即将失效"
            leftDays <= 30 -> "还能压约 $leftDays 天"
            leftDays / 30 <= 12 -> "还能压约 ${leftDays / 30} 个月"
            else -> "还能压一年以上"
        }
    }
    // 文件里没写时刻的老记录别算成几万个月前，直接说时间不详。
    if (pair.lastUsedMs <= 0L) return "$remainingText · 时间不详"
    val ageDays = (System.currentTimeMillis() - pair.lastUsedMs).coerceAtLeast(0L) / 86_400_000L
    val whenText = when {
        ageDays <= 0L -> "今天记下"
        ageDays < 30L -> "$ageDays 天前记下"
        else -> "${ageDays / 30} 个月前记下"
    }
    return "$remainingText · $whenText"
}

