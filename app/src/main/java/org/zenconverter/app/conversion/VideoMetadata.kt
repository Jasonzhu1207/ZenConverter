package org.zenconverter.app.conversion

import java.time.DateTimeException
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale

/** Metadata for one source, shared by its segments. Never serialize it into a preset. */
internal class VideoMetadata(
    private val tags: List<Pair<String, String>>,
    videoTags: List<Pair<String, String>>,
    mediaStoreDate: () -> Long?
) {
    private fun tag(name: String) = tags.firstOrNull { it.first.equals(name, true) }?.second

    private val captured = sequenceOf(
        tag("creation_time"),
        tag("com.apple.quicktime.creationdate"),
        videoTags.firstOrNull { it.first.equals("creation_time", true) }?.second,
        tag("date")
    ).filterNotNull().mapNotNull(::parseTimestamp).firstOrNull()
        ?: mediaStoreDate()?.let(Instant::ofEpochMilli)

    fun appendTo(arguments: MutableList<String>, target: TargetId?, fromFrames: Boolean = false) {
        if (needsExtendedTags(target)) {
            // Use mdta only for extra keys or fractional times. Older Android readers
            // recognize titles in the default MP4 atoms but not in mdta.
            arguments.addAll(listOf("-movflags", "+use_metadata_tags"))
        }
        if (!fromFrames) {
            // Automatic mapping drops creation_time. The first source also owns merge metadata.
            arguments.addAll(listOf("-map_metadata", "0"))
        }
        for ((key, value) in tags) {
            val normalized = key.lowercase(Locale.ROOT)
            if (normalized in regeneratedTags) {
                if (!fromFrames) arguments.addAll(listOf("-metadata", "$key="))
            } else if (fromFrames && normalized != "creation_time" && '=' !in key && '\u0000' !in key && '\u0000' !in value) {
                // RIFE encodes a JPEG sequence, so mapping input 0 would copy frame tags.
                arguments.addAll(listOf("-metadata", "$key=$value"))
            }
        }
        if (captured != null) {
            arguments.addAll(listOf("-metadata", "creation_time=$captured"))
        } else if (tag("creation_time") != null) {
            arguments.addAll(listOf("-metadata", "creation_time="))
        }
        if (tag("location") == null) {
            tag("com.apple.quicktime.location.ISO6709")?.takeIf { it.matches(coordinates) }?.let {
                arguments.addAll(listOf("-metadata", "location=$it"))
            }
        }
    }

    private fun needsExtendedTags(target: TargetId?): Boolean {
        val native = when (target) {
            TargetId.Mp4 -> mp4Tags
            TargetId.Mov -> movTags
            else -> return false
        }
        return (captured?.nano ?: 0) != 0 || tags.any { (key, _) -> key.lowercase(Locale.ROOT) !in native }
    }

    private companion object {
        val regeneratedTags = setOf("major_brand", "minor_version", "compatible_brands", "duration", "rotate", "encoder")
        val commonTags = regeneratedTags + setOf(
            "creation_time", "title", "artist", "album", "date", "comment", "genre", "copyright", "location", "location-eng"
        )
        val mp4Tags = commonTags + setOf(
            "album_artist", "composer", "grouping", "lyrics", "description", "synopsis",
            "show", "episode_id", "network", "track", "disc"
        )
        val movTags = commonTags + setOf("make", "model")
        val compactOffset = Regex("""([+-]\d{2})(\d{2})$""")
        val coordinates = Regex("""[+-]\d{2}(?:\.\d+)?[+-]\d{3}(?:\.\d+)?(?:[+-]\d+(?:\.\d+)?)?/?""")

        fun parseTimestamp(value: String): Instant? {
            // Do not turn a bare year or an unspecified local time into a new instant.
            val iso = value.trim().replace(' ', 'T').replace(compactOffset, "$1:$2")
            return try {
                OffsetDateTime.parse(iso).toInstant()
            } catch (_: DateTimeException) {
                null
            }
        }
    }
}
