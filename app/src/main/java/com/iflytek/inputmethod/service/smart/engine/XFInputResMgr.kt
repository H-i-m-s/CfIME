package com.iflytek.inputmethod.service.smart.engine

/**
 * 讯飞 JNI 占位类。只为让 libgeneralcore-jni-v1001.so 的 registerNatives 成功，
 * 方法体全部由 native 提供，Kotlin 侧不调用。
 *
 * 生成来源：D:\Agent\讯飞输入法\analysis\tmp\jni_tables.md
 * 不要手改：签名必须与 so 里的 JNINativeMethod 表逐字一致。
 */
internal object XFInputResMgr {
    // (IILjava/lang/String;II)V  thunk_FUN_001c3968
    external fun nativeResSetPath(p0: Int, p1: Int, p2: String?, p3: Int, p4: Int): Unit
    // (II[BIII)I  thunk_FUN_001c3e80
    external fun nativeResSetMem(p0: Int, p1: Int, p2: ByteArray, p3: Int, p4: Int, p5: Int): Int
    // (IILjava/lang/String;I)V  thunk_FUN_001c3bf8
    external fun nativeResSetAssetPath(p0: Int, p1: Int, p2: String?, p3: Int): Unit
    // (Landroid/content/res/AssetManager;)V  thunk_FUN_001c3e7c
    external fun nativeResSetAssetManager(p0: android.content.res.AssetManager?): Unit
    // (Z)I  thunk_FUN_001c44c4
    external fun nativeLoadEnglishRes(p0: Boolean): Int
    // (I)Z  thunk_FUN_001c4900
    external fun nativeResLoaded(p0: Int): Boolean
    // (Ljava/lang/String;)I  thunk_FUN_001c4938
    external fun nativeUserDicCheck(p0: String?): Int
    // ([BJ)I  thunk_FUN_001c499c
    external fun nativeUserDicCheckMem(p0: ByteArray, p1: Long): Int
    // (Ljava/lang/String;)V  thunk_FUN_001c4064
    external fun nativeSetHwrRes(p0: String?): Unit
    // ([II)I  thunk_FUN_001c42ac
    external fun nativeLoadResource(p0: IntArray, p1: Int): Int
    // ([I)V  thunk_FUN_001c44f8
    external fun nativeUnloadResource(p0: IntArray): Unit
    // ([I)V  thunk_FUN_001c46fc
    external fun nativeSavePrefernceRes(p0: IntArray): Unit
    // (I)I  thunk_FUN_001c4a44
    external fun nativeResCtrl(p0: Int): Int
    // (Ljava/lang/String;I)I  thunk_FUN_001c4a74
    external fun nativeLearnWord(p0: String?, p1: Int): Int
    // (Ljava/lang/String;I)I  thunk_FUN_001c4d30
    external fun nativeLearnCode(p0: String?, p1: Int): Int
    // (Ljava/lang/String;Z)[I  thunk_FUN_001c4fe0
    external fun nativeQueryWordInfo(p0: String?, p1: Boolean): IntArray
    // (Ljava/lang/String;Z)[I  thunk_FUN_001c52dc
    external fun nativeQueryWordInfoInUserDic(p0: String?, p1: Boolean): IntArray
    // (Ljava/lang/String;ZI)I  thunk_FUN_001c55d8
    external fun nativeDeleteCode(p0: String?, p1: Boolean, p2: Int): Int
    // (Ljava/lang/String;)I  thunk_FUN_001c5984
    external fun nativeDeleteUserCorrectWord(p0: String?): Int
    // (I)I  thunk_FUN_001c5c1c
    external fun nativeDeleteWords(p0: Int): Int
    // (Ljava/lang/String;)I  thunk_FUN_001c5c4c
    external fun nativeDecreaseCode(p0: String?): Int
    // (Ljava/lang/String;)I  thunk_FUN_001c5ef4
    external fun nativeLoadClassic(p0: String?): Int
    // (Ljava/lang/String;[B)I  thunk_FUN_001c6394
    external fun nativeLoadClassicEx(p0: String?, p1: ByteArray): Int
    // ([BII[B)I  thunk_FUN_001c67f8
    external fun nativeLoadClassicResMem(p0: ByteArray, p1: Int, p2: Int, p3: ByteArray): Int
    // ([BII[B)I  thunk_FUN_001c6a38
    external fun nativeGetClassicResInfoMem(p0: ByteArray, p1: Int, p2: Int, p3: ByteArray): Int
    // (Ljava/lang/String;)I  thunk_FUN_001c6c5c
    external fun nativeUnloadClassic(p0: String?): Int
    // (Ljava/lang/String;)I  thunk_FUN_001c6148
    external fun nativeLoadBlackList(p0: String?): Int
    // (Ljava/lang/String;[B)I  thunk_FUN_001c6eb0
    external fun nativeGetClassicInfo(p0: String?, p1: ByteArray): Int
    // (Ljava/lang/String;Ljava/lang/String;I)I  thunk_FUN_001c7390
    external fun nativeAddCustomPhrase(p0: String?, p1: String?, p2: Int): Int
    // (Ljava/lang/String;Ljava/lang/String;)I  thunk_FUN_001c78bc
    external fun nativeDeleteCustomPhrases(p0: String?, p1: String?): Int
    // (Ljava/lang/String;IZ)I  thunk_FUN_001c7de4
    external fun nativeImportAdapt(p0: String?, p1: Int, p2: Boolean): Int
    // (Ljava/lang/String;I)I  thunk_FUN_001c8084
    external fun nativeImportUserAss(p0: String?, p1: Int): Int
    // (III[B[I)I  thunk_FUN_001c714c
    external fun nativeGetUserWordsInfo(p0: Int, p1: Int, p2: Int, p3: ByteArray, p4: IntArray): Int
}
