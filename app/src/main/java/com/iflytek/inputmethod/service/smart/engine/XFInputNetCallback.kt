package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputNetCallback {
    // (I[BLjava/lang/String;Ljava/lang/String;)I  FUN_0017f9c8
    external fun nativeOnNetSuccess(p0: Int, p1: ByteArray, p2: String?, p3: String?): Int
    // (IILjava/lang/String;)I  FUN_0017fa24
    external fun nativeOnNetError(p0: Int, p1: Int, p2: String?): Int
    // (I)I  FUN_0017fa78
    external fun nativeOnNetCanceled(p0: Int): Int
}
