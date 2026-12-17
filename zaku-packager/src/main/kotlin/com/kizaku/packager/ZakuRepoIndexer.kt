package com.kizaku.packager

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.zip.ZipFile

fun main(args: Array<String>) {
    val rootDir = File(args.firstOrNull() ?: ".")
    val repoJsonFile = File(rootDir, "repo.json")
    require(repoJsonFile.exists()) { "Missing repo.json at ${repoJsonFile.absolutePath}" }

    val gson = GsonBuilder().setPrettyPrinting().create()
    val repoObj = JsonParser.parseString(repoJsonFile.readText()).asJsonObject

    val iconMedia = repoObj.getAsJsonObject("iconMedia")
    val iconImageRel = iconMedia?.get("imageUrl")?.asString
    require(!iconImageRel.isNullOrBlank()) { "repo.json iconMedia.imageUrl is required" }

    val distDir = File(rootDir, "dist").apply { mkdirs() }
    val zakuFiles = distDir.listFiles { file -> file.extension == "zaku" }
        ?.sortedBy { it.name }
        .orEmpty()

    val pluginsArray = com.google.gson.JsonArray()

    for (zakuFile in zakuFiles) {
        ZipFile(zakuFile).use { zip ->
            val manifestEntry = zip.getEntry("manifest.json")
                ?: error("Invalid .zaku archive (${zakuFile.name}): missing manifest.json")
            val manifestText = zip.getInputStream(manifestEntry).bufferedReader().readText()
            val manifest = JsonParser.parseString(manifestText).asJsonObject

            val record = JsonObject().apply {
                addProperty("id", manifest.get("id").asString)
                addProperty("internalName", manifest.get("internalName").asString)
                addProperty("name", manifest.get("name").asString)
                addProperty("description", manifest.get("description").asString)
                addProperty("version", manifest.get("version").asString)
                addProperty("versionCode", manifest.get("versionCode").asInt)
                addProperty("apiVersion", manifest.get("apiVersion")?.asInt ?: 1)
                addProperty("baseUrl", manifest.get("baseUrl").asString)
                addProperty("language", manifest.get("language")?.asString ?: "en")
                add("categories", manifest.getAsJsonArray("categories"))
                if (manifest.has("tvTypes")) {
                    add("tvTypes", manifest.getAsJsonArray("tvTypes"))
                }
                addProperty("entryClass", manifest.get("entryClass").asString)
                addProperty("packageUrl", "dist/${zakuFile.name}")
                addProperty("sha256", sha256Hex(zakuFile))
                addProperty("fileSize", zakuFile.length())
                addProperty("developerId", manifest.get("developerId").asString)
                if (manifest.has("iconMedia")) {
                    add("iconMedia", manifest.get("iconMedia"))
                }
            }
            pluginsArray.add(record)
        }
    }

    val indexRoot = JsonObject().apply {
        addProperty("repoId", repoObj.get("repoId").asString)
        addProperty("generatedAt", Instant.now().toString())
        addProperty("engineMinApi", 1)
        add("plugins", pluginsArray)
    }

    val outFile = File(rootDir, "plugins.json")
    outFile.writeText(gson.toJson(indexRoot) + "\n")
    println("Generated plugins.json with ${pluginsArray.size()} .zaku providers.")
}

private fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(8192)
        var read = input.read(buffer)
        while (read > 0) {
            digest.update(buffer, 0, read)
            read = input.read(buffer)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
