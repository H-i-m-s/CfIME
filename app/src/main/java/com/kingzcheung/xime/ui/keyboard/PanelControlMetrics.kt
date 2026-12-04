package com.kingzcheung.xime.ui.keyboard

/**
 * 面板控件的尺寸：表情面板（一级页签、分类条、放大镜与关闭键）和剪贴板面板（顶栏的分类条与那几个按钮）共用这一份。
 *
 * 两边原来各写一套数字（表情那边 36 / 38 / 34 / 13sp / 6dp / 图标 20，剪贴板那边 32 / 13sp / 图标 16），
 * 表情搜索又是照着剪贴板搜索做的，于是同一个界面语言在两处慢慢分叉。现在只有这里写数，两边都读它。
 *
 * 只放数字（Int 的 dp、Float 的 sp），不放 Dp / TextUnit：算高度的逻辑（见 ExpressionSearchHeight.kt）
 * 要的是整数 dp，界面要的是 .dp / .sp，各自在用的那一侧换算，不会因为哪边先乘了密度而对不上。
 *
 * 三档高度：
 * - 一级行 [PANEL_TOP_ROW_HEIGHT_DP]：表情的页签 + 放大镜那一行，剪贴板的顶栏那一行；
 * - 二级行 [PANEL_CATEGORY_ROW_HEIGHT_DP]：分类条，分类项本体 [PANEL_CATEGORY_ITEM_HEIGHT_DP] 加上下各 [PANEL_CATEGORY_ROW_PADDING_DP]；
 * - 胶囊 [PANEL_CAPSULE_MIN_HEIGHT_DP]：分类项、页签那块可选中的底，取分类项本体那一档，两个面板的分类行视觉等高。
 */

/** 一级行：表情的页签 + 放大镜、剪贴板的顶栏。 */
internal const val PANEL_TOP_ROW_HEIGHT_DP = 40

/** 二级行里分类项的本体高度，也是分类胶囊的最小高度。 */
internal const val PANEL_CATEGORY_ITEM_HEIGHT_DP = 32

/** 二级行上下各留多少：分类项本体之外的那点空，选中短横线画在里面也不显得挤。 */
internal const val PANEL_CATEGORY_ROW_PADDING_DP = 2

/** 二级行总高：分类项本体加上下内边距。 */
internal const val PANEL_CATEGORY_ROW_HEIGHT_DP =
    PANEL_CATEGORY_ITEM_HEIGHT_DP + PANEL_CATEGORY_ROW_PADDING_DP * 2

/** 分类胶囊（表情页签、剪贴板分类条、固定内容那个小胶囊）的最小高度。 */
internal const val PANEL_CAPSULE_MIN_HEIGHT_DP = PANEL_CATEGORY_ITEM_HEIGHT_DP

/** 分类项、页签的字号。 */
internal const val PANEL_LABEL_SIZE_SP = 15f

/** 跟着字号走的行高（13sp 时是 18sp）：一行文字的分量，不被行高裁掉，也不把分类项撑高。 */
internal const val PANEL_LABEL_LINE_HEIGHT_SP = 21f

/** 分类项的左右内边距：字号 13sp 时是 6dp，放宽到 15sp 时 7dp，字不贴着胶囊边。 */
internal const val PANEL_LABEL_HORIZONTAL_PADDING_DP = 7

/** 二级选中项的短横线离文字底部的距离：跟着字号等比（13sp 时是 2dp）。 */
internal const val PANEL_UNDERLINE_GAP_DP = 2.3f

/** 短横线的粗细：同样跟着字号等比（13sp 时是 2dp）。 */
internal const val PANEL_UNDERLINE_THICKNESS_DP = 2.3f

/** 放大镜、关闭这类「一个图标一件事」的图标大小。 */
internal const val PANEL_ICON_DP = 24

/** 剪贴板顶栏其余按钮（排序切换、加号、更多）的图标：比放大镜小一档，但要看得清。 */
internal const val PANEL_TOOL_ICON_DP = 20

/** 一个图标按钮的占位与点击区：不小于 40×40，正好是一级行那么高。 */
internal const val PANEL_TOUCH_TARGET_DP = 40
