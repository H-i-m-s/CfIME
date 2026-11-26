package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFPyJniChangeThreadWorkCallback {
    // (IZ)V  FUN_00180710
    external fun nativeExecute(p0: Int, p1: Boolean): Unit
    // (I)V  FUN_00180740
    external fun nativeFinishExecute(p0: Int): Unit
}
