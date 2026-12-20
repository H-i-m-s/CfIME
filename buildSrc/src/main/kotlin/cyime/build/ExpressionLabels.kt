package cyime.build

import org.gradle.api.logging.Logger
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** 本次构建里成功重跑过的表情标签产物，供各生成任务与汇总任务共用。 */
abstract class ExpressionLabelRuns : BuildService<BuildServiceParameters.None> {
    private val generated = ConcurrentHashMap.newKeySet<String>()

    fun markGenerated(product: String) {
        generated.add(product)
    }

    fun generated(): Set<String> = generated.toSet()
}

object ExpressionLabelGenerator {
    /**
     * 跑一个生成脚本：成功返回 null，失败返回一句原因。python 起不来也走返回值，不往外抛。
     */
    private fun runLabelScript(python: String, script: File): String? {
        // 脚本按自己的 __file__ 定位仓库根目录，参数和输出路径都用默认值，这里只给脚本路径。
        val process = try {
            ProcessBuilder(python, script.absolutePath).redirectErrorStream(true).start()
        } catch (e: Exception) {
            return "跑不起来（$python：${e.message}）"
        }
        // 先等进程退出再读输出。反过来的话 readText 会一直阻塞到 stdout 关闭（等于进程结束），
        // 下面的十分钟超时永远立刻返回、形同虚设，脚本卡住就是整个构建卡住。
        // 这个顺序成立的前提是子进程的输出填不满管道缓冲（几十 KB）：现在三个脚本加起来只打印十几行统计。
        // 将来哪个脚本要吐大量日志，就得改成边读边等，否则它写满缓冲后会阻塞，我们这边等超时。
        if (!process.waitFor(10, TimeUnit.MINUTES)) {
            process.destroyForcibly()
            return "跑了十分钟还没结束，已中止"
        }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        if (process.exitValue() == 0) return null
        // 原因都印在 stderr（这里并进了 stdout），带最后一行回去：全拼表那步没装 pypinyin 就写在那里。
        val reason = output.lines().lastOrNull { it.isNotBlank() } ?: "没有任何输出"
        return "脚本退出码 ${process.exitValue()}：$reason"
    }

    /** 跑脚本，按结果写或删成功印记。失败时不动产物，构建照旧用仓库里已有的那份。 */
    fun generate(
        python: String,
        script: File,
        stamp: File,
        logger: Logger,
        product: String,
        runs: ExpressionLabelRuns,
    ): Boolean {
        val failure = runLabelScript(python, script)
        if (failure == null) {
            stamp.parentFile.mkdirs()
            stamp.createNewFile()
            runs.markGenerated(product)
            logger.lifecycle("[表情标签] 重新生成 $product")
            return true
        }
        stamp.delete()
        logger.warn("[表情标签] 没重生成 $product：$failure。这次用仓库里已有的产物")
        return false
    }
}
