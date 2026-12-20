import cyime.build.CyimeDigest
import java.net.HttpURLConnection
import java.net.URI

// Immutable release asset ID, with content verification even if upstream removes
// or replaces the LTS tag. Data: amzxyz/RIME-LMDG, CC-BY-4.0, unmodified.
val grammarSha = "873cbbb359fcf4df8b200183683ddc8be7b321eac4c864f8d2c7fc3136d4279f"
val grammarAsset = "602588267"
val grammarName = "wanxiang-lts-zh-hans.gram"
val grammarOutput = layout.buildDirectory.dir("generated/t9-grammar/rime_chinese")
val prepareT9Grammar by tasks.registering {
    inputs.property("sha256", grammarSha)
    inputs.property("asset", grammarAsset)
    outputs.dir(grammarOutput)
    val grammarHash = grammarSha
    val assetId = grammarAsset
    val fileName = grammarName
    val outputRoot = grammarOutput.get().asFile
    val rootDir = rootProject.projectDir
    val offline = gradle.startParameter.isOffline
    doLast {
        val cached = File(rootDir, ".gradle/t9-grammar/$fileName")
        if (!cached.isFile || CyimeDigest.sha256(cached) != grammarHash) {
            check(!offline) { "Run prepareT9Grammar once online." }
            cached.parentFile.mkdirs()
            val pending = File(cached.parentFile, "$fileName.download")
            val connection = URI("https://api.github.com/repos/amzxyz/RIME-LMDG/releases/assets/$assetId")
                .toURL().openConnection() as HttpURLConnection
            connection.setRequestProperty("Accept", "application/octet-stream")
            connection.connectTimeout = 30000
            connection.readTimeout = 600000
            try {
                check(connection.responseCode == 200) { "Grammar download failed: ${connection.responseCode}" }
                connection.inputStream.use { i -> pending.outputStream().use { i.copyTo(it) } }
                check(CyimeDigest.sha256(pending) == grammarHash) { "T9 grammar checksum mismatch" }
                pending.copyTo(cached, overwrite = true)
            } finally {
                connection.disconnect()
                pending.delete()
            }
        }
        val output = outputRoot.apply { mkdirs() }
        cached.copyTo(File(output, fileName), overwrite = true)
    }
}
// Kept as an explicit preparation task for native replay/development. The grammar
// is an optional download in both APK editions, not a prerequisite for packaging.
