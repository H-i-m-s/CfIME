package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputDataMgr {
    // TODO 未解出：名字=registFuncPersonalizationStateListener  签名=None  实现=FUN_00180764
    //      需连设备在讯飞进程里读 JNINativeMethod 表补全；缺这一项整类注册会失败
}
