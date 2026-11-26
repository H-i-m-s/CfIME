package com.iflytek.inputmethod.service.smart.engine

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 阶段 0：最小加载验证。
 *
 * 只做一件事：把 libgeneralcore-jni-v1001.so 加载进来，看 JNI_OnLoad 是否正常返回。
 *
 * 三种结局（对应项目指引 5-阶段 0）：
 *   正常       → 日志出现 XF_LOAD_OK，进阶段 1
 *   抛异常     → 日志出现 XF_LOAD_FAIL + UnsatisfiedLinkError，说明某个占位类没对上
 *   进程崩溃   → 有校验或反调试，这条路断
 *
 * 这个测试故意不 assert：加载失败也要能把信息打出来，不让 JUnit 提前中断。
 */
@RunWith(AndroidJUnit4::class)
class XfEngineLoadTest {

    private val tag = "XfEngineLoad"

    @Test
    fun loadGeneralCore() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        Log.e(tag, "=== 阶段 0 开始 ===")
        Log.e(tag, "应用包名: ${ctx.packageName}")
        Log.e(tag, "支持的 ABI: ${android.os.Build.SUPPORTED_ABIS.joinToString()}")

        val nativeDir = ctx.applicationInfo.nativeLibraryDir
        val soFile = java.io.File(nativeDir, "libgeneralcore-jni-v1001.so")
        Log.e(tag, "so 路径: ${soFile.absolutePath}  存在=${soFile.exists()}  大小=${soFile.length()}")

        // 先确认占位类在不在：任何一条缺失都会让 registerNatives 返回 0
        val classNames = listOf(
            "XFInputCommonInfo", "XFPyCloudCacheTest", "XFInputCoreRegister",
            "XFInputDefaultCore", "XFInputExtendCore", "XFInputExtraCore",
            "XFInputSearchSceneCore", "XFInputHwrCore", "XFInputTimerCallback",
            "XFInputNetCallback", "XFInputIptLogMgr", "XFInputResMgr",
            "XFInputCoreConfig", "XFPyinCloudCacheLogicChangeThreadCallback",
            "XFPyJniChangeThreadWorkCallback", "XFInputDataMgr",
        )
        var missing = 0
        for (n in classNames) {
            val fq = "com.iflytek.inputmethod.service.smart.engine.$n"
            try {
                Class.forName(fq)
            } catch (t: Throwable) {
                missing++
                Log.e(tag, "占位类缺失: $fq (${t.javaClass.simpleName})")
            }
        }
        Log.e(tag, "占位类检查: ${classNames.size - missing}/${classNames.size} 就位")

        try {
            System.loadLibrary("generalcore-jni-v1001")
            Log.e(tag, "XF_LOAD_OK  JNI_OnLoad 正常返回")
        } catch (t: Throwable) {
            Log.e(tag, "XF_LOAD_FAIL  ${t.javaClass.name}: ${t.message}")
            t.stackTrace.take(5).forEach { Log.e(tag, "    at $it") }
            return
        }

        // 加载成功后再摸一下手写那个类，确认 native 方法已经绑上
        try {
            val clazz = Class.forName("com.iflytek.inputmethod.service.smart.engine.XFInputHwrCore")
            val methods = clazz.declaredMethods.map { it.name }.sorted()
            Log.e(tag, "XFInputHwrCore 声明的方法: $methods")
        } catch (t: Throwable) {
            Log.e(tag, "反射失败: ${t.message}")
        }

        Log.e(tag, "=== 阶段 0 结束 ===")
    }
}
