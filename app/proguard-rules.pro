# App ProGuard rules
-dontobfuscate

-optimizations !class/merging/*

# Keep utility classes used by Application and services
-keep class com.kingzcheung.xime.util.** { *; }

# luaj 插件运行时: 库注册依赖反射（bind 通过 getConstructor/getMethod 按名查找实现类），
# R8 无法静态发现 Bit32LibV 等实现类，整体保留不裁剪
-keep class org.luaj.vm2.** { *; }

# luaj 可选依赖（Android 上不存在）：JSR-223 script / bcel 后端 / JDK 内部类
-dontwarn javax.script.**
-dontwarn org.apache.bcel.**
-dontwarn com.sun.nio.file.**
-dontwarn kotlin.Cloneable$DefaultImpls

# Keep Kotlin stdlib classes used by plugins via parent classloader
# Plugins use compileOnly(plugin-core), so Kotlin stdlib resolves from host app.
# R8 strips unused stdlib methods — these rules ensure plugins can call them.
-keep class kotlin.Metadata { *; }

-keep class com.kingzcheung.xime.plugin.** { *; }
-keepclassmembers class com.kingzcheung.xime.plugin.** { *; }

-keep class com.kingzcheung.xime.rime.** { *; }
-keep class com.kingzcheung.xime.**Jni** { *; }

-keepattributes SourceFile,LineNumberTable

-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean

-processkotlinnullchecks remove
# Kotlin configuration fields are read by sherpa-onnx JNI.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# OCR native bindings construct these classes and access their members by name.
-keep class ai.onnxruntime.** { *; }
-keep class org.opencv.** { *; }

# CPU 测速：电脑上的校准脚本用 app_process 直接跑 main（tools/ime_lab/cpu_bench_calibrate.py），正式包也要留着。
-keep class com.kingzcheung.xime.runtime.adaptation.CpuBenchmark {
    public static void main(java.lang.String[]);
    native <methods>;
}

# ---- 寄存器上限：钉住大函数，不让 R8 把 lambda 内联进来 ----
# dex 指令的寄存器号只有 8 位，单个方法最多用 v0-v255；内联得越多寄存器越吃紧，
# 越过 255 后打包器会把第 256 号寄存器写进只认 8 位的指令，ART 字节码校验不通过，输入法进程直接崩。
# 11-30 那个正式包就是这么崩的：九键主体被内联到 257 个寄存器，最后一个参数落在 v256，
# R8 写进只有 8 位的指令时 256 截成了 v0，ART 报「register v0 has type Float but expected Integer」，
# 整个九键布局类加载不了。钉住后 lambda 留在外面，方法体照常优化、照常裁剪。
# 钉住不等于永久安全：函数继续长照样会再撞线，接近 245 时先拆函数，别指望这条规则兜底。
-keepclassmembers,allowobfuscation,allowshrinking class com.kingzcheung.xime.ui.keyboard.T9KeyboardLayoutKt {
    *** T9KeyboardContent*(...);
}

# 键盘主体拆出来的组合函数同样钉住，不让 R8 再内联回父方法。
# 拆了不钉住等于没拆：第一次拆分后实测，五段里只有留白按钮独立成方法，其余四段全被内联回去。
# 上游 12-01 又加了下方的按钮排，内容 lambda 到了 261 个寄存器（上一个包 252），
# 把那一排的外壳挪成单独的宿主函数后还有 257，所以键盘主体和它的 lambda 一并钉住。
-keepclassmembers,allowobfuscation,allowshrinking class com.kingzcheung.xime.ui.keyboard.KeyboardViewKt {
    *** KeyboardView*(...);
    *** KeyboardBottomLiftStrip(...);
    *** KeyboardQuickSendFormArea(...);
    *** KeyboardToolPanelArea(...);
    *** KeyboardClipboardSearchArea(...);
    *** KeyboardBottomRowHost*(...);
    *** KeyboardVoiceNoticeLayer*(...);
    *** KeyboardSchemePreparingLayer*(...);
    *** KeyboardDeployOverlay*(...);
}

# 性能探针：类名不混淆。出包后要按类名在 dex 字符串池里确认它们还在
# （见 AGENTS.md「性能探针只进测试包」）；名字被混淆过就搜不到，会把「探针还在」误判成「被删了」。
-keepnames class com.kingzcheung.xime.perf.** { *; }
