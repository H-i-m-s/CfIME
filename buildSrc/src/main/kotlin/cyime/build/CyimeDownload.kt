package cyime.build

import org.gradle.api.logging.Logger
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

object CyimeDownload {
    fun fetchHttp(url: String, target: File, what: String, offline: Boolean, logger: Logger) {
        check(!offline) { "Missing $what; run the build once online." }
        logger.lifecycle("Downloading $what: $url")
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 30_000
        connection.readTimeout = 600_000
        try {
            check(connection.responseCode == 200) { "$what HTTP ${connection.responseCode}: $url" }
            connection.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
        } finally {
            connection.disconnect()
        }
    }

    fun publishedModelUrls(name: String): List<String> = listOf(
        "https://github.com/Cyletix/CyIME/releases/download/models/$name",
        "https://www.modelscope.cn/models/Cyletix/cyime-model/resolve/master/$name",
    )
}
