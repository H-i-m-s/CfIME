package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputExtendCore {
    // (ILjava/lang/String;)I  FUN_0017fe4c
    external fun nativeSentenceAssociate(p0: Int, p1: String?): Int
    // (Z)V  FUN_0017fe90
    external fun nativeCancelSentenceAssociate(p0: Boolean): Unit
    // ([B)I  FUN_0017fed4
    external fun nativeSentenceAssociateGetResult(p0: ByteArray): Int
}
