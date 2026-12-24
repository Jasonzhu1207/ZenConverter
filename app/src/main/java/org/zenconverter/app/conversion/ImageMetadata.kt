package org.zenconverter.app.conversion

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface as Exif
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.ChronoField
import java.time.temporal.TemporalAccessor
import java.time.temporal.TemporalQueries
import java.util.Locale
import java.util.concurrent.CancellationException

/** Only runs on a completed raster export. The source URI is always read-only. */
internal object ImageMetadata {
    private val dateFormat = DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)
    private val dates = setOf(Exif.TAG_DATETIME_ORIGINAL, Exif.TAG_DATETIME_DIGITIZED, Exif.TAG_DATETIME)

    // Copy descriptive values, never the old preview, byte offsets, encoding, color
    // layout or opaque MakerNote pointers. The decoder already applied orientation.
    private val tags = dates + listOf(
        Exif.TAG_OFFSET_TIME_ORIGINAL, Exif.TAG_OFFSET_TIME_DIGITIZED, Exif.TAG_OFFSET_TIME,
        Exif.TAG_SUBSEC_TIME_ORIGINAL, Exif.TAG_SUBSEC_TIME_DIGITIZED, Exif.TAG_SUBSEC_TIME,
        Exif.TAG_IMAGE_DESCRIPTION, Exif.TAG_ARTIST, Exif.TAG_COPYRIGHT, Exif.TAG_USER_COMMENT,
        Exif.TAG_MAKE, Exif.TAG_MODEL, Exif.TAG_SOFTWARE, Exif.TAG_CAMERA_OWNER_NAME,
        Exif.TAG_BODY_SERIAL_NUMBER, Exif.TAG_IMAGE_UNIQUE_ID, Exif.TAG_LENS_MAKE,
        Exif.TAG_LENS_MODEL, Exif.TAG_LENS_SPECIFICATION, Exif.TAG_LENS_SERIAL_NUMBER,
        Exif.TAG_X_RESOLUTION, Exif.TAG_Y_RESOLUTION, Exif.TAG_RESOLUTION_UNIT,
        Exif.TAG_EXPOSURE_TIME, Exif.TAG_F_NUMBER, Exif.TAG_EXPOSURE_PROGRAM,
        Exif.TAG_PHOTOGRAPHIC_SENSITIVITY, Exif.TAG_SENSITIVITY_TYPE, Exif.TAG_ISO_SPEED,
        Exif.TAG_STANDARD_OUTPUT_SENSITIVITY, Exif.TAG_RECOMMENDED_EXPOSURE_INDEX,
        Exif.TAG_SHUTTER_SPEED_VALUE, Exif.TAG_APERTURE_VALUE, Exif.TAG_BRIGHTNESS_VALUE,
        Exif.TAG_EXPOSURE_BIAS_VALUE, Exif.TAG_MAX_APERTURE_VALUE, Exif.TAG_SUBJECT_DISTANCE,
        Exif.TAG_METERING_MODE, Exif.TAG_LIGHT_SOURCE, Exif.TAG_FLASH, Exif.TAG_FOCAL_LENGTH,
        Exif.TAG_FLASH_ENERGY, Exif.TAG_FOCAL_PLANE_X_RESOLUTION, Exif.TAG_FOCAL_PLANE_Y_RESOLUTION,
        Exif.TAG_FOCAL_PLANE_RESOLUTION_UNIT, Exif.TAG_EXPOSURE_INDEX, Exif.TAG_SENSING_METHOD,
        Exif.TAG_CUSTOM_RENDERED, Exif.TAG_EXPOSURE_MODE, Exif.TAG_WHITE_BALANCE,
        Exif.TAG_DIGITAL_ZOOM_RATIO, Exif.TAG_FOCAL_LENGTH_IN_35MM_FILM, Exif.TAG_SCENE_CAPTURE_TYPE,
        Exif.TAG_GAIN_CONTROL, Exif.TAG_CONTRAST, Exif.TAG_SATURATION, Exif.TAG_SHARPNESS,
        Exif.TAG_SUBJECT_DISTANCE_RANGE, Exif.TAG_GPS_LATITUDE_REF, Exif.TAG_GPS_LATITUDE,
        Exif.TAG_GPS_LONGITUDE_REF, Exif.TAG_GPS_LONGITUDE, Exif.TAG_GPS_ALTITUDE_REF,
        Exif.TAG_GPS_ALTITUDE, Exif.TAG_GPS_TIMESTAMP, Exif.TAG_GPS_DATESTAMP,
        Exif.TAG_GPS_SATELLITES, Exif.TAG_GPS_STATUS, Exif.TAG_GPS_MEASURE_MODE, Exif.TAG_GPS_DOP,
        Exif.TAG_GPS_SPEED_REF, Exif.TAG_GPS_SPEED, Exif.TAG_GPS_TRACK_REF, Exif.TAG_GPS_TRACK,
        Exif.TAG_GPS_IMG_DIRECTION_REF, Exif.TAG_GPS_IMG_DIRECTION, Exif.TAG_GPS_MAP_DATUM,
        Exif.TAG_GPS_DEST_LATITUDE_REF, Exif.TAG_GPS_DEST_LATITUDE, Exif.TAG_GPS_DEST_LONGITUDE_REF,
        Exif.TAG_GPS_DEST_LONGITUDE, Exif.TAG_GPS_DEST_BEARING_REF, Exif.TAG_GPS_DEST_BEARING,
        Exif.TAG_GPS_DEST_DISTANCE_REF, Exif.TAG_GPS_DEST_DISTANCE, Exif.TAG_GPS_PROCESSING_METHOD,
        Exif.TAG_GPS_AREA_INFORMATION, Exif.TAG_GPS_DIFFERENTIAL, Exif.TAG_GPS_H_POSITIONING_ERROR
    )

    fun preserve(resolver: ContentResolver, source: Uri, output: File, width: Int, height: Int) {
        try {
            val jpeg = output.extension == "jpg" || output.extension == "jfif"
            val values = readAttributes(resolver, source, jpeg)
            if (values.isEmpty()) return
            val candidate = File.createTempFile("metadata-", ".tmp", output.parentFile)
            try {
                fun write(attributes: Map<String, String>) {
                    output.copyTo(candidate, overwrite = true)
                    val result = Exif(candidate)
                    for ((tag, value) in attributes) {
                        optional { result.setAttribute(tag, value) }
                    }
                    result.setAttribute(Exif.TAG_ORIENTATION, Exif.ORIENTATION_NORMAL.toString())
                    result.setAttribute(Exif.TAG_PIXEL_X_DIMENSION, width.toString())
                    result.setAttribute(Exif.TAG_PIXEL_Y_DIMENSION, height.toString())
                    result.saveAttributes()
                }
                try {
                    write(values)
                } catch (failure: IOException) {
                    // AndroidX wraps a JPEG APP1 overflow in IOException. Retry once
                    // without the largest EXIF field. XMP has its own APP1 segment.
                    if (!jpeg || failure.cause !is IllegalStateException) throw failure
                    val largest = values.filterKeys { it !in dates && it != Exif.TAG_XMP }
                        .maxByOrNull { it.value.length } ?: return
                    write(values - largest.key)
                }

                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(candidate.path, bounds)
                if (bounds.outWidth != width || bounds.outHeight != height) return
                Files.move(candidate.toPath(), output.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING)
            } finally {
                candidate.delete()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the encoded image on unsupported metadata, storage or provider failures.
        } catch (_: OutOfMemoryError) {
            // Some metadata blocks are larger than the image itself.
        }
    }

    private inline fun <T> optional(read: () -> T): T? = try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun readAttributes(resolver: ContentResolver, source: Uri, jpeg: Boolean): Map<String, String> {
        val values = mutableMapOf<String, String>()
        val exif = optional { resolver.openInputStream(source)?.use { Exif(it) } }
        if (exif != null) {
            for (tag in tags) {
                val value = optional {
                    // Ignore defaults synthesized by the reader for untagged files.
                    if ((exif.getAttributeRange(tag)?.firstOrNull() ?: -1L) < 0) return@optional null
                    val raw = exif.getAttribute(tag)?.takeIf { it.isNotBlank() } ?: return@optional null
                    if (tag in dates) LocalDateTime.parse(raw.replace('-', ':'), dateFormat).format(dateFormat)
                    else raw
                }
                if (value != null) values[tag] = value
            }
            val xmp = optional { exif.getAttributeBytes(Exif.TAG_XMP)?.let { ImageXmp.read(it, jpeg) } }
            xmp?.packet?.let { values[Exif.TAG_XMP] = it }
            if (Exif.TAG_DATETIME_ORIGINAL !in values && xmp?.captured != null) {
                values.setCaptureTime(xmp.captured)
            }
        }
        if (Exif.TAG_DATETIME_ORIGINAL !in values) {
            MediaFileTimes.takenMillis(resolver, source)?.let { millis ->
                values.setCaptureTime(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
            }
        }
        return values
    }

    private fun MutableMap<String, String>.setCaptureTime(time: TemporalAccessor) {
        if (time.get(ChronoField.YEAR) !in 1..9999) return
        this[Exif.TAG_DATETIME_ORIGINAL] = dateFormat.format(time)
        remove(Exif.TAG_OFFSET_TIME_ORIGINAL)
        remove(Exif.TAG_SUBSEC_TIME_ORIGINAL)
        time.query(TemporalQueries.offset())?.let { this[Exif.TAG_OFFSET_TIME_ORIGINAL] = it.id.replace("Z", "+00:00") }
        val nanos = time.get(ChronoField.NANO_OF_SECOND)
        if (nanos != 0) {
            this[Exif.TAG_SUBSEC_TIME_ORIGINAL] = nanos.toString().padStart(9, '0').trimEnd('0').padEnd(3, '0')
        }
    }
}
