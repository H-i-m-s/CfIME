package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputExtraCore {
    // (Z)V  FUN_00180078
    external fun nativeStartInput(p0: Boolean): Unit
    // ()V  FUN_001800b4
    external fun nativeFinishInput(): Unit
    // (I)V  FUN_001800e0
    external fun nativeCursorChange(p0: Int): Unit
    // (I)V  FUN_0018011c
    external fun nativeResetBusinessCache(p0: Int): Unit
    // (Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V  FUN_00180184
    external fun nativeSetCombinationWord(p0: String?, p1: String?, p2: String?, p3: String?): Unit
    // ()V  FUN_00180158
    external fun nativeDeleteRecordCommittedText(): Unit
}
