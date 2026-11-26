package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputIptLogMgr {
    // (II)V  FUN_0017fbdc
    external fun nativeInit(p0: Int, p1: Int): Unit
    // ()V  FUN_0017fc4c
    external fun nativeLogStart(): Unit
    // ()V  FUN_0017fc6c
    external fun nativeLogEnd(): Unit
    // ([C[CZ)[I  FUN_0017fc8c
    external fun nativeLogInfo(p0: CharArray, p1: CharArray, p2: Boolean): IntArray
    // ()V  FUN_0017fd5c
    external fun nativeReset(): Unit
    // (I)V  FUN_0017fd7c
    external fun nativeSetCursorPos(p0: Int): Unit
    // (I)V  FUN_0017fda0
    external fun nativeSetLayout(p0: Int): Unit
    // (I)V  FUN_0017fdc4
    external fun nativeSetHwTmt(p0: Int): Unit
    // (II)V  FUN_0017fde8
    external fun nativeUpdateControl(p0: Int, p1: Int): Unit
    // (ILjava/lang/String;Ljava/lang/String;IZI)I  thunk_FUN_001c9a2c
    external fun nativeIptlog_ExtendChoose(p0: Int, p1: String?, p2: String?, p3: Int, p4: Boolean, p5: Int): Int
    // (IILjava/lang/String;II)I  thunk_FUN_001c9eb0
    external fun nativeIptlog_iExtendPycShow(p0: Int, p1: Int, p2: String?, p3: Int, p4: Int): Int
    // (II)I  thunk_FUN_001ca18c
    external fun nativeIptlogCtrl(p0: Int, p1: Int): Int
}
