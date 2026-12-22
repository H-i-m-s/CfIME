package com.kingzcheung.xime.ui.settings

/**
 * 分区屏里一个子标签：key 是路由与搜索落点用的稳定名，label 是界面上芯片上的字。
 *
 * 原来芯片标签和默认子页散在分区屏各处的手写 `when` 与整数下标里，
 * 搜索索引又按名字去猜该停在哪一页；同一份结构有两套写法，改一边忘另一边就会跳到错页。
 */
internal data class SettingsSubTab(val key: String, val label: String)

/**
 * 分区屏的一个主标签：分页条和子标签芯片都按这份声明画。
 *
 * [routeOnlySubKeys] 是能写在路由 tab 里、但界面上不画成芯片的子键（如主键盘按键区 › 布局的 `zhuyin`）。
 */
internal data class SettingsPrimaryTab(
    val key: String,
    val label: String,
    val subTabs: List<SettingsSubTab> = emptyList(),
    val routeOnlySubKeys: List<String> = emptyList(),
) {
    /** 没指定子标签时停的子页：第一个子标签；该主标签没有子标签时为 null。 */
    val defaultSubKey: String? get() = subTabs.firstOrNull()?.key

    /** 这个主标签允许出现在落点里的全部子键（芯片子标签 + 只走路由的子键）。 */
    val subKeys: List<String> get() = subTabs.map { it.key } + routeOnlySubKeys
}

/**
 * 四个分区的结构只在 [SettingsZoneStructure] 里声明一次：分区 → 主标签 → 子标签。
 * 分页条顺序、芯片顺序与文案、默认子页、路由 tab 是否认得，都从这里读。
 */
internal object SettingsZoneStructure {
    private val byZone: Map<SettingsZone, List<SettingsPrimaryTab>> = mapOf(
        SettingsZone.PREEDIT to listOf(
            SettingsPrimaryTab("display", "显示"),
            SettingsPrimaryTab("function", "功能"),
        ),
        SettingsZone.CANDIDATE to listOf(
            SettingsPrimaryTab("display", "候选显示"),
            SettingsPrimaryTab("smart", "联想与纠错"),
            SettingsPrimaryTab("toolbar", "工具栏"),
        ),
        SettingsZone.KEYBOARD to listOf(
            SettingsPrimaryTab(
                key = "skin",
                label = "外观",
                subTabs = listOf(
                    SettingsSubTab("color", "自由调色"),
                    SettingsSubTab("theme", "主题材质"),
                    SettingsSubTab("image", "贴图配置"),
                    SettingsSubTab("font", "字体显示"),
                ),
            ),
            SettingsPrimaryTab("keys", "布局", routeOnlySubKeys = listOf("zhuyin")),
            SettingsPrimaryTab("size", "尺寸"),
            SettingsPrimaryTab(
                key = "function",
                label = "功能",
                subTabs = listOf(
                    SettingsSubTab("gesture", "通用手势"),
                    SettingsSubTab("glide", "滑行输入"),
                    SettingsSubTab("qwerty", "26 键与双拼"),
                ),
            ),
            SettingsPrimaryTab(
                key = "sound",
                label = "音震光效",
                subTabs = listOf(
                    SettingsSubTab("click", "按键音"),
                    SettingsSubTab("haptic", "振动反馈"),
                    SettingsSubTab("visual", "动效与光效"),
                ),
            ),
        ),
        SettingsZone.BOTTOM_LIFT to listOf(
            SettingsPrimaryTab("lift", "留白与快捷按钮"),
        ),
    )

    fun tabs(zone: SettingsZone): List<SettingsPrimaryTab> = byZone.getValue(zone)

    fun primary(zone: SettingsZone, key: String): SettingsPrimaryTab? =
        tabs(zone).firstOrNull { it.key == key }

    /** 主标签声明的芯片子标签（不含只走路由的子键）。 */
    fun subTabs(zone: SettingsZone, primaryKey: String): List<SettingsSubTab> =
        primary(zone, primaryKey)?.subTabs.orEmpty()

    /**
     * 路由 tab 里明确写的、认得的主标签 key；没写或不认识返回 null。
     * 分区屏拿它认这一页实例对应哪一页（请求只由同一主标签的新页处理）。
     */
    fun routePrimary(zone: SettingsZone, tab: String?): String? {
        val key = tab?.substringBefore(':') ?: return null
        return key.takeIf { primary(zone, key) != null }
    }

    /**
     * 按路由 tab 解析这一页初始的主标签与子标签：
     * - tab 为空 → 该分区第一个主标签、它的默认子页；
     * - 主标签不认识 → 落到第一个主标签；
     * - 子标签不认识或没写 → 落到该主标签的默认子页。
     */
    fun resolve(zone: SettingsZone, tab: String?): SettingsZoneTabSelection {
        val all = tabs(zone)
        val requestedPrimary = tab?.substringBefore(':')?.takeIf { it.isNotBlank() }
        val primary = all.firstOrNull { it.key == requestedPrimary } ?: all.first()
        val requestedSub = tab?.substringAfter(':', "")?.takeIf { it.isNotBlank() }
        val sub = if (requestedSub != null && requestedSub in primary.subKeys) {
            requestedSub
        } else {
            primary.defaultSubKey
        }
        return SettingsZoneTabSelection(primary.key, sub)
    }

    /** 落点是否合法：分区里要有这个主标签；写了子标签时必须是该主标签声明的子标签或路由子键。 */
    fun isValidPlace(place: SettingsPlace): Boolean {
        val primary = primary(place.zone, place.primary) ?: return false
        val sub = place.sub ?: return true
        return sub in primary.subKeys
    }

    /** 落点最终停在的子标签 key：落点没写子标签时取该主标签的默认子页。 */
    fun resolvedSubKey(place: SettingsPlace): String? {
        val primary = primary(place.zone, place.primary) ?: return null
        return place.sub ?: primary.defaultSubKey
    }
}

/** 路由解析出来的初始页：[primaryKey] 是主标签 key，[subKey] 是子标签 key（该主标签没有子标签时为 null）。 */
internal data class SettingsZoneTabSelection(val primaryKey: String, val subKey: String?)

/**
 * 搜索落点：目标分区、主标签与子标签的稳定 key。
 *
 * 落点与导航路由由 [route] 一处生成，索引里不再手写 `zone/<分区>?tab=<主标签>:<子标签>` 字符串，
 * 这样落点和路由不会一个改了一个没改。主标签与子标签是否合法由 [SettingsZoneStructure.isValidPlace] 按声明校验。
 */
internal data class SettingsPlace(
    val zone: SettingsZone,
    val primary: String,
    val sub: String? = null,
) {
    /** 由落点生成导航路由：无子标签 `zone/<分区>?tab=<主标签>`，有子标签再加 `:<子标签>`。 */
    fun route(): String = SettingsRoutes.zone(zone.key, if (sub == null) primary else "$primary:$sub")

    fun isValid(): Boolean = SettingsZoneStructure.isValidPlace(this)
}
