# 性能探针的类名不混淆。
#
# 出包后要按类名在 dex 字符串池里确认探针还在（见 AGENTS.md「性能探针只进测试包」）：名字被混淆过就搜不到，
# 会把「探针还在」误判成「被删了」。
#
# 这份规则只在编译真实实现时才加载（见 app/build.gradle.kts 里按 cyime.perfProbe 判断的那一段）。
# 无探针包里这些类本来就该被 R8 整个删掉，带上这条规则反而会让它不敢删。
-keepnames class com.kingzcheung.xime.perf.** { *; }
