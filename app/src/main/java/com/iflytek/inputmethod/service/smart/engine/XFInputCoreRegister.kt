package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputCoreRegister {
    // (Lcom/iflytek/inputmethod/service/smart/engine/XFInputCoreDelegate;)V  FUN_0017f11c
    external fun nativeSetInputCoreDelegate(p0: XFInputCoreDelegate?): Unit
    // (Lcom/iflytek/inputmethod/service/smart/engine/XFInputCommonWork;)V  FUN_0017f158
    external fun nativeRegistCommonWork(p0: XFInputCommonWork?): Unit
    // (Ljava/lang/Object;)I  FUN_0017f194
    external fun nativeSetPhnListener(p0: Any?): Int
    // (Lcom/iflytek/inputmethod/service/smart/engine/XFPyJniChangeThreadWork;)V  FUN_0017f1d0
    external fun nativeRegistPyJniChangeThreadWork(p0: XFPyJniChangeThreadWork?): Unit
    // (Lcom/iflytek/inputmethod/service/smart/engine/XFInputTextConnection;)V  FUN_0017f20c
    external fun nativeRegistInputTextConnection(p0: XFInputTextConnection?): Unit
}
