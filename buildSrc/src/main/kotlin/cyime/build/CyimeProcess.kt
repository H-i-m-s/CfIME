package cyime.build

import java.io.File

object CyimeProcess {
    fun executeCommand(workingDir: File, command: String): String {
        return try {
            val parts = command.split(" ")
            val process = ProcessBuilder(parts)
                .directory(workingDir)
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().readText()
        } catch (e: Exception) {
            ""
        }
    }
}
