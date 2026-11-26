package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputHwrCore {
    // ()V  thunk_FUN_001c0564
    external fun nativeStartRecognize(): Unit
    // ([F[FZ)I  thunk_FUN_001c0584
    external fun nativeSubmitPoints(p0: FloatArray, p1: FloatArray, p2: Boolean): Int
    // (Z[B)I  thunk_FUN_001c0834
    external fun nativeEndRecognize(p0: Boolean, p1: ByteArray): Int
    // ([B)I  thunk_FUN_001c088c
    external fun nativeUpdate(p0: ByteArray): Int
    // ()V  thunk_FUN_001c08cc
    external fun nativeReleaseResource(): Unit
    // (IIII)V  thunk_FUN_001c08ec
    external fun nativeSetWrittingArea(p0: Int, p1: Int, p2: Int, p3: Int): Unit
    // (I)V  thunk_FUN_001c093c
    external fun nativeSetRecoManner(p0: Int): Unit
}
