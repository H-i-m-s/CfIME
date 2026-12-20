import cyime.build.CyimeProcess

tasks.register("clearPlugins", DefaultTask::class) {
    group = "plugin-dev"
    description = "Clear all plugin data from device (requires connected device with adb)"
    val workingDir = rootDir

    doLast {
        val packageName = "com.sss.cfime"
        val pluginsDir = "/data/data/$packageName/files/plugins"

        println("=== Clearing CyIME plugin data ===")

        val devicesCheck = CyimeProcess.executeCommand(workingDir, "adb devices")
        if (!devicesCheck.contains("device")) {
            println("ERROR: No connected device detected")
        } else {
            println("Clearing plugin directory...")
            CyimeProcess.executeCommand(workingDir, "adb shell rm -rf $pluginsDir")

            println("Clearing plugin config...")
            CyimeProcess.executeCommand(workingDir, "adb shell rm -rf /data/data/$packageName/shared_prefs/plugin_*.xml")
            CyimeProcess.executeCommand(workingDir, "adb shell rm -rf /data/data/$packageName/shared_prefs/plugins.xml")

            println("=== Done ===")
            println("Please restart CyIME app to reload plugins")
        }
    }
}

tasks.register("uninstallApp", DefaultTask::class) {
    group = "plugin-dev"
    description = "Completely uninstall CyIME app (clear all data)"
    val workingDir = rootDir

    doLast {
        val packageName = "com.sss.cfime"

        println("=== Completely uninstalling CyIME app ===")

        val devicesCheck = CyimeProcess.executeCommand(workingDir, "adb devices")
        if (!devicesCheck.contains("device")) {
            println("ERROR: No connected device detected")
        } else {
            println("Uninstalling $packageName...")
            val result = CyimeProcess.executeCommand(workingDir, "adb uninstall $packageName")
            println(result)

            println("=== Done ===")
            println("All app data cleared. Reinstall to start fresh.")
        }
    }
}
