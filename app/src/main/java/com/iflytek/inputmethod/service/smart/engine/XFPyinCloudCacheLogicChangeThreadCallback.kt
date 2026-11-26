package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFPyinCloudCacheLogicChangeThreadCallback {
    // (I)V  FUN_001804d0
    external fun nativeLoadPinyinCloudCache(p0: Int): Unit
    // (I)V  FUN_001804f4
    external fun nativeAppendNewCacheData(p0: Int): Unit
    // (I)V  FUN_00180518
    external fun nativeChangeFileCacheItemTimeBySelect(p0: Int): Unit
    // (I)V  FUN_0018053c
    external fun nativeClearIOLogic(p0: Int): Unit
    // ()V  FUN_00180560
    external fun nativeRemoveMapSavedInHideInputView(): Unit
    // (I)V  FUN_00180574
    external fun nativeFilterCloudCacheInRunable(p0: Int): Unit
}
