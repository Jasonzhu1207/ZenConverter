package org.zenconverter.app.conversion

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringWriter
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAccessor

/** Transfer the descriptive part of an XMP packet, including packets with a stale preview. */
internal class ImageXmp(val packet: String?, val captured: TemporalAccessor?) {
    companion object {
        private val dateNames = listOf("DateTimeOriginal", "DateCreated", "CreateDate")
        private val staleProperties = setOf(
            "Orientation", "ImageWidth", "ImageLength", "PixelXDimension", "PixelYDimension",
            "Thumbnails", "HasExtendedXMP", "Directory", "NativeDigest"
        )

        private fun portable(name: String): Boolean =
            name !in staleProperties && !name.startsWith("MicroVideo") && !name.startsWith("MotionPhoto")

        fun read(bytes: ByteArray, jpeg: Boolean): ImageXmp? {
            val xml = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF').trimEnd('\u0000')
            if ('\uFFFD' in xml || "<!DOCTYPE" in xml) return null
            val parser = Xml.newPullParser().apply { setInput(xml.reader()) }
            val text = StringWriter()
            val writer = Xml.newSerializer().apply { setOutput(text) }
            val dates = mutableMapOf<String, String>()
            var current: String? = null
            var skipDepth = 0
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (skipDepth > 0) {
                    if (parser.eventType == XmlPullParser.END_TAG && parser.depth == skipDepth) skipDepth = 0
                    continue
                }
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        if (!portable(parser.name)) {
                            skipDepth = parser.depth
                            continue
                        }
                        val first = parser.getNamespaceCount(parser.depth - 1)
                        for (i in first until parser.getNamespaceCount(parser.depth)) {
                            writer.setPrefix(parser.getNamespacePrefix(i).orEmpty(), parser.getNamespaceUri(i))
                        }
                        writer.startTag(parser.namespace, parser.name)
                        current = parser.name.takeIf { it in dateNames }
                        for (i in 0 until parser.attributeCount) {
                            val name = parser.getAttributeName(i)
                            if (!portable(name)) continue
                            val value = parser.getAttributeValue(i)
                            if (name in dateNames) dates[name] = value
                            writer.attribute(parser.getAttributeNamespace(i), name, value)
                        }
                    }
                    XmlPullParser.TEXT -> {
                        current?.let { dates[it] = parser.text }
                        writer.text(parser.text)
                    }
                    XmlPullParser.END_TAG -> {
                        current = null
                        writer.endTag(parser.namespace, parser.name)
                    }
                }
            }
            writer.flush()
            // AndroidX accepts ASCII XMP. XML character references preserve Unicode text.
            val packet = buildString {
                text.toString().codePoints().forEach { code ->
                    if (code < 128) append(code.toChar()) else append("&#").append(code).append(';')
                }
            }.takeIf { it.isNotEmpty() && (!jpeg || it.length <= 65504) } // JPEG APP1 minus the XMP header.
            val captured = dateNames.firstNotNullOfOrNull { name ->
                dates[name]?.let { runCatching { DateTimeFormatter.ISO_DATE_TIME.parse(it.trim()) }.getOrNull() }
            }
            return ImageXmp(packet, captured)
        }
    }
}
