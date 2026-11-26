package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputCoreConfig {
    // (II)V  thunk_FUN_001ba9f8
    external fun nativeSetInt(p0: Int, p1: Int): Unit
    // (I)I  thunk_FUN_001bad0c
    external fun nativeGetInt(p0: Int): Int
    // (IZ)V  thunk_FUN_001baa54
    external fun nativeSetBool(p0: Int, p1: Boolean): Unit
    // (I)Z  thunk_FUN_001bad3c
    external fun nativeGetBool(p0: Int): Boolean
    // (ILjava/lang/String;)V  thunk_FUN_001baab4
    external fun nativeSetStr(p0: Int, p1: String?): Unit
}
