// Keep local engine changes reproducible without publishing commits to upstream submodules.
val applyCyimeSourcePatches by tasks.registering {
    val patches = listOf(
        Triple("src/main/jni/librime", file("src/main/jni/librime"), rootProject.file("patches/cyime-librime.patch")),
        Triple("src/main/jni/librime-lua-deps", file("src/main/jni/librime-lua-deps"), rootProject.file("patches/cyime-lua-android.patch")),
        Triple("src/main/assets/rime", file("src/main/assets/rime"), rootProject.file("patches/cyime-rime-schema.patch")),
    )
    doLast {
        fun git(workDir: File, vararg args: String): Int {
            val process = ProcessBuilder(listOf("git") + args)
                .directory(workDir)
                .redirectErrorStream(true)
                .start()
            process.inputStream.readBytes()
            return process.waitFor()
        }
        for ((directory, source, patch) in patches) {
            if (git(source, "apply", "--reverse", "--check", patch.absolutePath) == 0) continue
            check(git(source, "apply", "--check", patch.absolutePath) == 0) {
                "${patch.name} conflicts with $directory; preserve the local changes and resolve before building."
            }
            check(git(source, "apply", patch.absolutePath) == 0) { "Failed to apply ${patch.name}" }
        }
    }
}
tasks.configureEach {
    if (name == "preBuild" || name.startsWith("configureCMake") || name.startsWith("buildCMake")) {
        dependsOn(applyCyimeSourcePatches)
    }
}
