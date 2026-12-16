package com.rennan.foco.galeria

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Dados da foto (data, hora, câmera, ISO, local...). Copiados da original para a foto
 * HDR ou editada, para ela não "perder a data" e ficar na ordem certa na Galeria.
 */
class Metadados(val tags: Map<String, String>, val dataTomada: Long?) {

    companion object {
        private val TAGS = listOf(
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_LENS_MAKE,
            ExifInterface.TAG_LENS_MODEL,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_APERTURE_VALUE,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_FLASH,
            ExifInterface.TAG_METERING_MODE,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_DATESTAMP,
        )

        fun deStream(entrada: InputStream): Metadados? = runCatching {
            val exif = ExifInterface(entrada)
            val tags = TAGS.mapNotNull { t -> exif.getAttribute(t)?.let { t to it } }.toMap()
            Metadados(tags, dataDoExif(tags))
        }.getOrNull()

        fun daFoto(ctx: Context, uri: Uri): Metadados? {
            val base = ctx.contentResolver.openInputStream(uri)?.use { deStream(it) }
            val data = runCatching {
                ctx.contentResolver.query(uri, arrayOf(MediaStore.Images.Media.DATE_TAKEN), null, null, null)
                    ?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
            }.getOrNull()
            return when {
                base == null && data == null -> null
                base == null -> Metadados(emptyMap(), data)
                else -> Metadados(base.tags, data ?: base.dataTomada)
            }
        }

        private fun dataDoExif(tags: Map<String, String>): Long? {
            val texto = tags[ExifInterface.TAG_DATETIME_ORIGINAL] ?: tags[ExifInterface.TAG_DATETIME] ?: return null
            return runCatching { SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(texto)?.time }.getOrNull()
        }
    }

    /** Grava os dados no JPEG recém-salvo. A orientação vira "normal" porque os pixels já estão girados. */
    fun gravar(ctx: Context, uri: Uri) {
        runCatching {
            ctx.contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                tags.forEach { (t, v) -> exif.setAttribute(t, v) }
                exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                exif.setAttribute(ExifInterface.TAG_SOFTWARE, "Foco")
                exif.saveAttributes()
            }
        }
    }
}
