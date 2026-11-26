package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputCommonInfo {
    // (Ljava/lang/String;)V  FUN_0017ee50
    external fun nativeSetSentenceAssociateCloudUrl(p0: String?): Unit
    // (Ljava/lang/String;)V  FUN_0017ee8c
    external fun nativeSetPinyinVoiceCloudUrl(p0: String?): Unit
    // (Ljava/lang/String;)V  FUN_0017eec8
    external fun nativeSetUid(p0: String?): Unit
    // (Ljava/lang/String;)V  FUN_0017ef04
    external fun nativeSetAppid(p0: String?): Unit
    // (Ljava/lang/String;)V  FUN_0017ef40
    external fun nativeSetClientVersion(p0: String?): Unit
    // (Ljava/lang/String;)V  FUN_0017ef7c
    external fun nativeSetOsid(p0: String?): Unit
    // (I)Ljava/lang/String;  FUN_0017efb8
    external fun nativeGetInfo(p0: Int): String?
}
