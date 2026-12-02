package com.kingzcheung.xime.delivery

/**
 * 能替输入法把图片带出去的应用，目前只有 QQ 系三家。
 *
 * 输入法自己送不进 QQ 的聊天输入框（发图片内容它不收，剪贴板里的图片地址它也不认），
 * 能走通的只有 QQ 自己的转发页：把图片当成一次分享交给它，用户在里面选好友发送。
 * 转发页由各家的「跳转入口」承接，本注册表记的就是这个入口。
 *
 * 三家的入口类名相同，依据是讯飞输入法对这三个包用的是同一个入口类常量，只换包名。
 * 轻聊版与 TIM 是否真存在这个类没有验证过，运行时靠启动失败兜底（见 [ImageForwarder]）。
 * 显示名只用于跟用户说话的提示文案，不参与任何判断。
 */
enum class ImageForwardTarget(val packageName: String, val entryClass: String, val displayName: String) {
    QQ("com.tencent.mobileqq", "com.tencent.mobileqq.activity.JumpActivity", "QQ"),
    QQ_LITE("com.tencent.qqlite", "com.tencent.mobileqq.activity.JumpActivity", "QQ 轻聊版"),
    TIM("com.tencent.tim", "com.tencent.mobileqq.activity.JumpActivity", "TIM"),
    ;

    companion object {
        /** 空值与不在册的包名一律返回 null，交给调用方当作「没有转发入口」。 */
        fun byPackage(packageName: String?): ImageForwardTarget? =
            entries.firstOrNull { it.packageName == packageName }
    }
}
