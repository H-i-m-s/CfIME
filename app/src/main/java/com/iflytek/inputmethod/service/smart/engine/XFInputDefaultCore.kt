package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputDefaultCore {
    // (Ljava/lang/String;ILjava/lang/String;)I  FUN_0017f248
    external fun nativeGlobalInit(p0: String?, p1: Int, p2: String?): Int
    // (ICIIII[B)I  FUN_0017f280
    external fun nativeProcessKey(p0: Int, p1: Char, p2: Int, p3: Int, p4: Int, p5: Int, p6: ByteArray): Int
    // (I[CIIII[B)I  FUN_0017f36c
    external fun nativeProcessKeys(p0: Int, p1: CharArray, p2: Int, p3: Int, p4: Int, p5: Int, p6: ByteArray): Int
    // (ICIII[B)I  FUN_0017f3fc
    external fun nativeEitKey(p0: Int, p1: Char, p2: Int, p3: Int, p4: Int, p5: ByteArray): Int
    // ([I[II[B)I  FUN_0017f310
    external fun nativeProcessSwypePoints(p0: IntArray, p1: IntArray, p2: Int, p3: ByteArray): Int
    // (I[B)I  FUN_0017f47c
    external fun nativeClearResult(p0: Int, p1: ByteArray): Int
    // (Ljava/lang/String;[B)I  FUN_0017f4c0
    external fun nativeAssociate(p0: String?, p1: ByteArray): Int
    // (Ljava/lang/String;Ljava/lang/String;[B)I  FUN_0017f504
    external fun nativeAssociateWord(p0: String?, p1: String?, p2: ByteArray): Int
    // (Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;[B)I  FUN_0017f558
    external fun nativeAssociateByDelWord(p0: String?, p1: String?, p2: String?, p3: ByteArray): Int
    // (IZZLjava/lang/String;I[BZ)I  FUN_0017f5b4
    external fun nativeChoose(p0: Int, p1: Boolean, p2: Boolean, p3: String?, p4: Int, p5: ByteArray, p6: Boolean): Int
    // (I[B)I  FUN_0017f644
    external fun nativeSyllableChoose(p0: Int, p1: ByteArray): Int
    // (II)I  FUN_0017f688
    external fun nativeControl(p0: Int, p1: Int): Int
    // (ILjava/lang/String;[B)I  FUN_0017f6cc
    external fun nativeControlStr(p0: Int, p1: String?, p2: ByteArray): Int
    // (Z[B)I  FUN_0017f720
    external fun nativeStrokeFilter(p0: Boolean, p1: ByteArray): Int
    // ([B)I  FUN_0017f764
    external fun nativeUpdateCloud(p0: ByteArray): Int
    // TODO 未解出：名字=<obj 0x843b68>  签名=(II[B)I  实现=FUN_0017f7a0
    //      需连设备在讯飞进程里读 JNINativeMethod 表补全；缺这一项整类注册会失败
    // ([BI[B)I  FUN_0017f7f4
    external fun nativeGetDecodeResult(p0: ByteArray, p1: Int, p2: ByteArray): Int
    // ([BI)I  FUN_0017f848
    external fun nativeRefreshResult(p0: ByteArray, p1: Int): Int
    // ()V  FUN_0017f88c
    external fun nativeInvalidateCache(): Unit
    // (I)V  FUN_0017f8b8
    external fun nativeResetContext(p0: Int): Unit
    // (I)V  FUN_0017f8f4
    external fun nativeUpdate(p0: Int): Unit
    // (I)Ljava/lang/String;  FUN_0017f930
    external fun nativeVersion(p0: Int): String?
    // ([B)I  FUN_0017f96c
    external fun nativeGetChosenInfo(p0: ByteArray): Int
    // (I)V  FUN_0017f9a8
    external fun nativeCrash(p0: Int): Unit
    // (IZ)Ljava/lang/String;  FUN_0017ff90
    external fun nativeGetAssociateString(p0: Int, p1: Boolean): String?
    // (Z)V  FUN_0017ffd4
    external fun nativeFlushPreDecodeCache(p0: Boolean): Unit
    // (IZ)Z  FUN_00180034
    external fun nativeParamEnable(p0: Int, p1: Boolean): Boolean
}
