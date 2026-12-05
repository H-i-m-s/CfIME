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

# 九键键盘的组合函数钉住，不让 R8 把里面的 lambda 内联进来。
# dex 指令的寄存器号只有 8 位，单个方法最多用 v0-v255；内联得越多寄存器越吃紧，
# 越过 255 后打包器会把第 256 号寄存器写进只认 8 位的指令，ART 字节码校验不通过，输入法进程直接崩。
# 这里属于预防：当前正式包里该函数是 238 个寄存器，距上限还有 17。
# 钉住不等于永久安全，函数继续长照样会再撞线，接近 245 时先拆函数，别指望这条规则兜底。
-keepclassmembers,allowobfuscation,allowshrinking class com.kingzcheung.xime.ui.keyboard.T9KeyboardLayoutKt {
    *** T9KeyboardContent*(...);
}

# 键盘主体拆出来的组合函数，同样钉住，不让 R8 再内联回父方法。
# 拆了不钉住等于没拆：第一次拆分后实测，五段里只有留白按钮独立成方法（父方法 313 降到 282），
# 另外四段全被内联回去。钉住之后父方法才能继续往下降。
-keepclassmembers,allowobfuscation,allowshrinking class com.kingzcheung.xime.ui.keyboard.KeyboardViewKt {
    *** KeyboardBottomLiftStrip(...);
    *** KeyboardQuickSendFormArea(...);
    *** KeyboardToolPanelArea(...);
    *** KeyboardClipboardSearchArea(...);
    *** KeyboardDeployOverlay(...);
}
