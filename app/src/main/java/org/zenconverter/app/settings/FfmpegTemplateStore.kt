package org.zenconverter.app.settings

import org.json.JSONArray
import org.json.JSONObject
import org.zenconverter.app.conversion.FfmpegParameterParser
import org.zenconverter.app.conversion.FfmpegTemplate
import org.zenconverter.app.conversion.TargetId
import org.zenconverter.app.conversion.parameterMuxers
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** One small versioned file in noBackupFilesDir. All calls run on the IO dispatcher. */
internal class FfmpegTemplateStore(directory: File) {
    private val file = File(directory, "ffmpeg-templates.json")

    fun list(): List<FfmpegTemplate> = synchronized(lock) {
        if (!file.exists()) return emptyList()
        val root = JSONObject(file.readText())
        require(root.getInt("version") in 1..2)
        val entries = root.getJSONArray("templates")
        List(entries.length()) { index ->
            val item = entries.getJSONObject(index)
            FfmpegTemplate(
                item.getString("id"), item.getString("name"),
                requireNotNull(TargetId.fromKey(item.getString("target"))?.takeIf { it in parameterMuxers }),
                item.getString("parameters")
            )
        }
    }

    fun save(template: FfmpegTemplate) = synchronized(lock) {
        require(template.fallback in parameterMuxers)
        FfmpegParameterParser(template.text, template.fallback).parse()
        val existing = list()
        require(template.name.isNotBlank() && existing.none { it.id != template.id && it.name == template.name })
        write(existing.filterNot { it.id == template.id } + template)
    }

    fun delete(id: String) = synchronized(lock) { write(list().filterNot { it.id == id }) }

    private fun write(templates: List<FfmpegTemplate>) {
        val entries = JSONArray()
        for (template in templates) {
            entries.put(JSONObject().apply {
                put("id", template.id)
                put("name", template.name)
                put("target", template.fallback.key)
                put("parameters", template.text)
            })
        }
        val json = JSONObject().put("version", 2).put("templates", entries)
        val temp = File.createTempFile("ffmpeg-templates", ".tmp", file.parentFile)
        try {
            temp.outputStream().use {
                it.write(json.toString().toByteArray(Charsets.UTF_8))
                it.fd.sync()
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    private companion object {
        val lock = Any()
    }
}
