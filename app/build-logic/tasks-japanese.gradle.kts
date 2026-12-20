import cyime.build.CyimeDigest
import cyime.build.CyimeDownload
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// Japanese conversion: azooKey (tools/azookey). Its dictionary comes from the pinned upstream commit, with
// the Mozc nouns it lacks merged into louds/, and is bundled in each APK as one zip; JapaneseSchemas
// extracts it on the phone.
val azooKeyDictionaryCommit = "4d418525b090cf49c219819d05a7e3cc2a4346eb"
// SHA-256 over the sorted lines "<path>\0<sha256 of file>\n" of the Dictionary/ files (3382 files, 25,315,483 bytes).
val azooKeyDictionaryContentHash = "72336c1a22b96fc7e06ae710e84dd3b9223799fe7fea213b7617fa3f67ea6dd9"
// louds/ files with the Mozc nouns azooKey lacks (names such as 暁山, places, organisations; ~400k words),
// built by tools/azookey/build-dictionary.sh. They replace every upstream louds/ file except charID.chid.
// Found like the libraries below (local copy by SHA-256 first, else downloaded).
val azooKeyLoudsZipHash = "ebbb69a26d958a6d3498d1422f6c1315530a08ee730877cfdc33d0248c20e510"
// Content hash (same scheme) of the merged dictionary: dictionary.version, checked again on the phone.
val azooKeyMergedDictionaryHash = "7776faa0dc60bea48b2e24824d6e45924bed3a85a0b8263d7d4859d39f9a9745"
// Own asset root holding only azookey/: the old generated/japanese-assets root kept the jaroomaji
// dictionaries (rime_japanese/, ~89 MB) from earlier builds, which would otherwise still be packaged.
val japaneseAssetRoot = layout.buildDirectory.dir("generated/japanese-azookey-assets/azookey")
val retiredJapaneseAssetRoot = layout.buildDirectory.dir("generated/japanese-assets")
// The merged dictionary and the engine are published for on-demand download (BuiltinModelCatalog):
// japanese-dictionary-<hash8>.zip and japanese-engine-azookey-<hash8>-<abi>.tar.bz2. Builds use them too,
// so building from source needs no files that only exist on the maintainer's computer (GitHub #377).
val azooKeyPublishedDictionaryName = "japanese-dictionary-${azooKeyMergedDictionaryHash.take(8)}.zip"
val prepareJapaneseDictionaries by tasks.registering {
    group = "build setup"
    description = "Fetch and verify the pinned azooKey dictionary for offline APK assets"
    inputs.property("commit", azooKeyDictionaryCommit)
    inputs.property("contentHash", azooKeyDictionaryContentHash)
    inputs.property("loudsZip", azooKeyLoudsZipHash)
    val targetRoot = japaneseAssetRoot.get().asFile
    val zip = File(targetRoot, "dictionary.zip")
    val version = File(targetRoot, "dictionary.version")
    outputs.files(zip, version)
    val dictionaryContentHash = azooKeyDictionaryContentHash
    val commit = azooKeyDictionaryCommit
    val loudsZipHash = azooKeyLoudsZipHash
    val mergedHash = azooKeyMergedDictionaryHash
    val publishedDictionaryName = azooKeyPublishedDictionaryName
    val offline = gradle.startParameter.isOffline
    outputs.upToDateWhen { zip.isFile && version.isFile && version.readText() == mergedHash }
    val retiredRoot = retiredJapaneseAssetRoot.get().asFile
    val loudsZipName = "azookey-louds-mozc-${azooKeyLoudsZipHash.take(8)}.zip"
    val localDirs = listOfNotNull(providers.gradleProperty("cyime.azookeyLibDir").orNull,
        providers.environmentVariable("CYIME_AZOOKEY_LIB_DIR").orNull).map { File(it) } +
        rootProject.file("tools/prebuilt/azookey")
    doLast {
        // Content hash of a dictionary zip, same scheme as azooKeyDictionaryContentHash / azooKeyMergedDictionaryHash.
        fun azooKeyZipContentHash(file: File): String {
            val files = sortedMapOf<String, String>()
            ZipInputStream(file.inputStream().buffered()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    if (!entry.isDirectory) files[entry.name] = CyimeDigest.sha256(input.readBytes())
                }
            }
            return CyimeDigest.sha256(files.entries.joinToString("") { (path, hash) -> "$path\u0000$hash\n" }.toByteArray())
        }
        retiredRoot.deleteRecursively()
        if (zip.isFile && version.isFile && version.readText() == mergedHash) return@doLast
        targetRoot.mkdirs()
        val published = File(targetRoot, "$publishedDictionaryName.download")
        try {
            val fetched = CyimeDownload.publishedModelUrls(publishedDictionaryName).any { url ->
                runCatching { CyimeDownload.fetchHttp(url, published, "merged azooKey dictionary", offline, logger) }.isSuccess &&
                    runCatching { azooKeyZipContentHash(published) }.getOrNull() == mergedHash
            }
            if (fetched) {
                java.nio.file.Files.move(published.toPath(), zip.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                version.writeText(mergedHash)
                return@doLast
            }
        } finally {
            published.delete()
        }
        // Fallback: rebuild it from the pinned upstream commit and the louds/ zip.
        val archive = File(targetRoot, "upstream.zip.download")
        try {
            CyimeDownload.fetchHttp("https://github.com/ensan-hcl/azooKey_dictionary_storage/archive/$commit.zip",
                archive, "pinned azooKey dictionary", offline, logger)
            // GitHub archives are not byte-stable, so the files themselves are checked.
            val files = sortedMapOf<String, ByteArray>()
            ZipInputStream(archive.inputStream().buffered()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    val path = entry.name.substringAfter('/')
                    if (entry.isDirectory || !path.startsWith("Dictionary/")) continue
                    val relative = path.removePrefix("Dictionary/")
                    if (relative.substringAfterLast('/').startsWith(".")) continue
                    files[relative] = input.readBytes()
                }
            }
            val manifest = files.entries.joinToString("") { (path, bytes) -> "$path\u0000${CyimeDigest.sha256(bytes)}\n" }
            check(CyimeDigest.sha256(manifest.toByteArray()) == dictionaryContentHash) { "azooKey dictionary content mismatch" }
            val louds = localDirs.map { File(it, loudsZipName) }.firstOrNull { it.isFile && CyimeDigest.sha256(it) == loudsZipHash }
                ?: File(targetRoot, "$loudsZipName.download").also { pending ->
                    val urls = CyimeDownload.publishedModelUrls(loudsZipName)
                    val fetched = urls.any { url ->
                        runCatching { CyimeDownload.fetchHttp(url, pending, "azooKey dictionary with Mozc words", offline, logger) }.isSuccess &&
                            CyimeDigest.sha256(pending) == loudsZipHash
                    }
                    check(fetched) { "$loudsZipName unavailable or SHA-256 mismatch" }
                }
            try {
                files.keys.removeAll { it.startsWith("louds/") && it != "louds/charID.chid" }
                ZipInputStream(louds.inputStream().buffered()).use { input ->
                    while (true) {
                        val entry = input.nextEntry ?: break
                        if (!entry.isDirectory && entry.name.startsWith("louds/")) files[entry.name] = input.readBytes()
                    }
                }
            } finally {
                if (louds.name.endsWith(".download")) louds.delete()
            }
            val merged = files.entries.joinToString("") { (path, bytes) -> "$path\u0000${CyimeDigest.sha256(bytes)}\n" }
            check(CyimeDigest.sha256(merged.toByteArray()) == mergedHash) { "merged azooKey dictionary mismatch" }
            val pending = File(targetRoot, "dictionary.zip.pending")
            ZipOutputStream(pending.outputStream().buffered()).use { output ->
                output.setLevel(9)
                files.forEach { (path, bytes) ->
                    output.putNextEntry(ZipEntry(path).apply { time = 0L })
                    output.write(bytes)
                    output.closeEntry()
                }
            }
            java.nio.file.Files.move(pending.toPath(), zip.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            version.writeText(mergedHash)
        } finally {
            archive.delete()
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareJapaneseDictionaries) }

// libCyAzooKey.so, built by tools/azookey/build-android.sh (Swift has no x86 32-bit Android target;
// there the translator finds no library and the romaji is shown unconverted).
// A local copy is used first when its SHA-256 matches: <dir>/<abi>/libCyAzooKey.so or <dir>/libCyAzooKey-<hash8>-<abi>.so,
// with <dir> from -Pcyime.azookeyLibDir, CYIME_AZOOKEY_LIB_DIR, or tools/prebuilt/azookey
// (see tools/prebuilt/MANIFEST.md). Otherwise it is downloaded.
val azooKeyLibraryHashes = mapOf(
    "arm64-v8a" to "16907c1acf748d8b0b731106fcc65c07d70f72eb04d6a5430718b39604b53b50",
    "armeabi-v7a" to "01f5b76a443b22993de965aa3c4d0eeca67afb1b087451ca9b7bc585cd318f19",
    "x86_64" to "6589da4104294f49b430b1a65000b6e6a064841298bad6ef9303ebc3518287dc",
)
val azooKeyLibraryRoot = layout.buildDirectory.dir("generated/azookey-jniLibs")
val prepareAzooKeyLibraries by tasks.registering {
    group = "build setup"
    description = "Fetch and verify the prebuilt azooKey converter libraries"
    inputs.property("checksums", azooKeyLibraryHashes)
    val targetRoot = azooKeyLibraryRoot.get().asFile
    val libraries = azooKeyLibraryHashes.mapValues { (abi, _) -> File(targetRoot, "$abi/libCyAzooKey.so") }
    val libraryHashes = azooKeyLibraryHashes
    val offline = gradle.startParameter.isOffline
    val localDirs = listOfNotNull(providers.gradleProperty("cyime.azookeyLibDir").orNull,
        providers.environmentVariable("CYIME_AZOOKEY_LIB_DIR").orNull).map { File(it) } +
        rootProject.file("tools/prebuilt/azookey")
    outputs.files(libraries.values)
    outputs.upToDateWhen {
        libraryHashes.all { (abi, hash) -> libraries.getValue(abi).let { it.isFile && CyimeDigest.sha256(it) == hash } }
    }
    doLast {
        libraryHashes.forEach { (abi, hash) ->
            val target = libraries.getValue(abi)
            if (target.isFile && CyimeDigest.sha256(target) == hash) return@forEach
            target.parentFile.mkdirs()
            val name = "libCyAzooKey-${hash.take(8)}-$abi.so"
            val local = localDirs.flatMap { listOf(File(it, "$abi/libCyAzooKey.so"), File(it, name)) }
                .firstOrNull { it.isFile && CyimeDigest.sha256(it) == hash }
            if (local != null) {
                logger.lifecycle("Using local azooKey library $abi: $local")
                local.copyTo(target, overwrite = true)
                return@forEach
            }
            val pending = File(target.parentFile, "$name.download")
            try {
                val urls = CyimeDownload.publishedModelUrls(name)
                val fetched = urls.any { url ->
                    runCatching { CyimeDownload.fetchHttp(url, pending, "azooKey library $abi", offline, logger) }.isSuccess &&
                        CyimeDigest.sha256(pending) == hash
                }
                if (fetched) {
                    java.nio.file.Files.move(pending.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                    return@forEach
                }
                // Fallback: the engine archive published for on-demand download holds the same library.
                val archiveName = "japanese-engine-azookey-${hash.take(8)}-$abi.tar.bz2"
                val archive = File(target.parentFile, "$archiveName.download")
                val unpacked = File(target.parentFile, "$archiveName.unpacked")
                try {
                    val extracted = CyimeDownload.publishedModelUrls(archiveName).any { url ->
                        unpacked.deleteRecursively()
                        unpacked.mkdirs()
                        runCatching { CyimeDownload.fetchHttp(url, archive, "azooKey engine archive $abi", offline, logger) }.isSuccess &&
                            ProcessBuilder("tar", "-xjf", archive.absolutePath, "-C", unpacked.absolutePath)
                                .redirectErrorStream(true).start().let { it.inputStream.readBytes(); it.waitFor() } == 0 &&
                            File(unpacked, "japanese-engine/libCyAzooKey.so").let { it.isFile && CyimeDigest.sha256(it) == hash }
                    }
                    check(extracted) { "azooKey library $abi unavailable or SHA-256 mismatch: $name / $archiveName" }
                    File(unpacked, "japanese-engine/libCyAzooKey.so").copyTo(target, overwrite = true)
                } finally {
                    archive.delete()
                    unpacked.deleteRecursively()
                }
            } finally {
                pending.delete()
            }
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareAzooKeyLibraries) }
