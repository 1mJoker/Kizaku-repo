import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Shared packaging logic for every provider module.
// Output: dist/<ProviderName>.zaku  = zip { manifest.json, classes.dex (or classes.jar as fallback) }

fun androidSdkRoot(): File? {
    val root = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT") ?: return null
    return File(root).takeIf { it.isDirectory }
}

fun locateD8(): File? {
    val sdk = androidSdkRoot() ?: return null
    val versions = File(sdk, "build-tools").listFiles()
        ?.filter { it.isDirectory }
        ?.sortedByDescending { it.name }
        ?: return null
    return versions.map { File(it, "d8") }.firstOrNull { it.isFile }
}

fun locateAndroidJar(): File? {
    val sdk = androidSdkRoot() ?: return null
    return File(sdk, "platforms").listFiles()
        ?.filter { File(it, "android.jar").isFile }
        ?.sortedByDescending { it.name.removePrefix("android-").substringBefore('.').toIntOrNull() ?: 0 }
        ?.firstOrNull()
        ?.let { File(it, "android.jar") }
}

val zakuProviderName: String = project.name

tasks.register("packageZaku") {
    group = "kizaku"
    description = "Packages $zakuProviderName into a .zaku extension archive"

    val jarTask = tasks.named<Jar>("jar")
    dependsOn(jarTask)

    doLast {
        val distDir = rootProject.file("dist").apply { mkdirs() }
        val zakuOut = File(distDir, "$zakuProviderName.zaku")
        val providerJar = jarTask.get().archiveFile.get().asFile
        val manifestFile = file("manifest.json")

        // Android cannot load plain JVM .class files, so convert the jar to classes.dex with d8.
        // If d8 is not available the build still succeeds and falls back to classes.jar.
        var dexFile: File? = null
        val d8 = locateD8()
        if (d8 == null) {
            logger.warn("[kizaku] d8 not found (ANDROID_HOME/build-tools). Packaging classes.jar instead of classes.dex.")
        } else {
            val dexDir = File(layout.buildDirectory.get().asFile, "zaku-dex").apply {
                deleteRecursively()
                mkdirs()
            }
            val cmd = mutableListOf(
                d8.absolutePath, "--release", "--min-api", "26",
                "--output", dexDir.absolutePath
            )
            locateAndroidJar()?.let { cmd += listOf("--lib", it.absolutePath) }
            configurations.getByName("compileClasspath").files
                .filter { it.exists() }
                .forEach { cmd += listOf("--classpath", it.absolutePath) }
            cmd += providerJar.absolutePath

            val process = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            val exit = process.waitFor()
            val produced = File(dexDir, "classes.dex")
            if (exit == 0 && produced.isFile) {
                dexFile = produced
            } else {
                logger.warn("[kizaku] d8 failed (exit $exit). Packaging classes.jar instead.\n$output")
            }
        }

        val finalDex: File? = dexFile
        ZipOutputStream(zakuOut.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            manifestFile.inputStream().use { it.copyTo(zos) }
            zos.closeEntry()

            if (finalDex != null) {
                zos.putNextEntry(ZipEntry("classes.dex"))
                finalDex.inputStream().use { it.copyTo(zos) }
            } else {
                zos.putNextEntry(ZipEntry("classes.jar"))
                providerJar.inputStream().use { it.copyTo(zos) }
            }
            zos.closeEntry()
        }
        println("Built ${zakuOut.absolutePath}")
    }
}
