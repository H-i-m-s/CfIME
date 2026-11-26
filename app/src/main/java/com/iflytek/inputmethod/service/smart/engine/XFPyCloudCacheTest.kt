package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFPyCloudCacheTest {
    // (ILjava/lang/String;)V  FUN_001801e0
    external fun nativeTestImportCacheFromFile(p0: Int, p1: String?): Unit
    // (ILjava/lang/String;)V  FUN_00180358
    external fun nativeTestExportCacheToFile(p0: Int, p1: String?): Unit
    // (ILjava/lang/String;)V  FUN_00180598
    external fun nativeTestSelectCache(p0: Int, p1: String?): Unit
}
