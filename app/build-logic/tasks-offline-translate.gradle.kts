import cyime.build.CyimeDigest
import cyime.build.CyimeDownload

// libcytranslate.so (offline translation engine: slimt + tools/offline_translate/cytranslate.cc), built by
// tools/offline_translate/build-android.sh and bundled prebuilt like libCyAzooKey.so. Only arm64-v8a:
// on other CPUs the library is absent and the translate plugin reports offline translation as unsupported.
// The models themselves are not bundled; they are downloaded from the market (translate-zh-en, translate-en-zh).
//
// A local copy is used first when its SHA-256 matches: <dir>/<abi>/libcytranslate.so or
// <dir>/libcytranslate-<hash8>-<abi>.so, with <dir> from -Pcyime.translateLibDir, CYIME_TRANSLATE_LIB_DIR or
// tools/prebuilt/cytranslate (see tools/prebuilt/MANIFEST.md).
// Otherwise it is downloaded from Release `models` / ModelScope.
// Empty map = no library yet: the APK builds without it (offline translation unsupported everywhere).
//
// 11-29：Release `models` 里这两份库已经 404，近几个版本的安装包也没有 x86_64 的一份，条目删掉，只留 arm64。
// arm64 这份取自 1.15.108 官方 arm64 安装包的 lib/arm64-v8a/libcytranslate.so（打包时已 strip），
// 存在 tools/prebuilt/cytranslate/arm64-v8a/libcytranslate.so，hash 按它算。
// 代价：CI 上没有这个文件，正式发布构建拿不到同样 hash 的库；要恢复发布，需把该文件传成 Release `models`
// 的资产，或另编一份 hash 一致的原件。
val offlineTranslateLibraryHashes = mapOf<String, String>(
    "arm64-v8a" to "a95f931495a5e87e5af29b04b7fbee09ce7fce2231c5c1e86c2363b3a99eb252",
)
val offlineTranslateLibraryRoot = layout.buildDirectory.dir("generated/translate-jniLibs")
val prepareOfflineTranslateLibraries by tasks.registering {
    group = "build setup"
    description = "Fetch and verify the prebuilt offline translation libraries"
    inputs.property("checksums", offlineTranslateLibraryHashes)
    val targetRoot = offlineTranslateLibraryRoot.get().asFile
    val libraries = offlineTranslateLibraryHashes.mapValues { (abi, _) -> File(targetRoot, "$abi/libcytranslate.so") }
    val hashes = offlineTranslateLibraryHashes
    val offline = gradle.startParameter.isOffline
    val releaseRequested = gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }
    val localDirs = listOfNotNull(providers.gradleProperty("cyime.translateLibDir").orNull,
        providers.environmentVariable("CYIME_TRANSLATE_LIB_DIR").orNull).map { File(it) } +
        rootProject.file("tools/prebuilt/cytranslate")
    outputs.dir(targetRoot)
    outputs.upToDateWhen {
        hashes.all { (abi, hash) -> libraries.getValue(abi).let { it.isFile && CyimeDigest.sha256(it) == hash } }
    }
    doLast {
        // A library no longer listed (ABI dropped, map emptied) must not stay in the APK.
        targetRoot.listFiles()?.filter { it.isDirectory && it.name !in hashes }?.forEach { it.deleteRecursively() }
        hashes.forEach { (abi, hash) ->
            val target = libraries.getValue(abi)
            if (target.isFile && CyimeDigest.sha256(target) == hash) return@forEach
            target.parentFile.mkdirs()
            val name = "libcytranslate-${hash.take(8)}-$abi.so"
            val local = localDirs.flatMap { listOf(File(it, "$abi/libcytranslate.so"), File(it, name)) }
                .firstOrNull { it.isFile && CyimeDigest.sha256(it) == hash }
            if (local != null) {
                logger.lifecycle("Using local offline translation library $abi: $local")
                local.copyTo(target, overwrite = true)
                return@forEach
            }
            val pending = File(target.parentFile, "$name.download")
            try {
                val urls = CyimeDownload.publishedModelUrls(name)
                val fetched = urls.any { url ->
                    runCatching { CyimeDownload.fetchHttp(url, pending, "offline translation library $abi", offline, logger) }.isSuccess &&
                        CyimeDigest.sha256(pending) == hash
                }
                if (!fetched) {
                    // Building from source without the prebuilt library: the APK is still usable, only offline
                    // translation reports itself unsupported on this ABI (GitHub #377). Release builds still need it.
                    check(!releaseRequested) { "offline translation library $abi unavailable or SHA-256 mismatch: $name" }
                    logger.warn("offline translation library $abi unavailable ($name); building without offline translation for $abi")
                    return@forEach
                }
                java.nio.file.Files.move(pending.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } finally {
                pending.delete()
            }
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareOfflineTranslateLibraries) }
