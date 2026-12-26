package com.rennan.foco.galeria

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/** Fotos do app ficam em Imagens/Foco (aparecem também na Galeria da Samsung). */
object Fotos {
    const val PASTA = "Pictures/Foco"
    const val PASTA_VIDEO = "Movies/Foco"

    /** Fotos do Foco, ou todas as do celular ([todas], precisa da permissão de fotos). */
    fun listar(ctx: Context, todas: Boolean = false): List<Uri> = listarItens(ctx, todas).map { it.uri }

    /** Fotos e vídeos com a data (para separar a grade por dia). */
    fun listarItens(ctx: Context, todas: Boolean = false): List<ItemMidia> {
        // Fotos e vídeos juntos, do mais novo para o mais antigo.
        val itens = mutableListOf<Pair<Long, Uri>>()
        fun coletar(base: Uri, pasta: String) {
            runCatching {
                ctx.contentResolver.query(
                    base,
                    arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED),
                    if (todas) null else "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                    if (todas) null else arrayOf("$pasta%"),
                    null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val tomada = if (c.isNull(1)) 0L else c.getLong(1)
                        val data = if (tomada > 0) tomada else c.getLong(2) * 1000
                        itens += data to ContentUris.withAppendedId(base, c.getLong(0))
                    }
                }
            }
        }
        coletar(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, PASTA)
        coletar(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, PASTA_VIDEO)
        return itens.sortedByDescending { it.first }.map { ItemMidia(it.second, it.first) }
    }

    /** Salva como nova foto em JPEG 100 (a original nunca é sobrescrita). */
    fun salvarJpeg(ctx: Context, bmp: Bitmap, prefixo: String = "IMG_", dados: Metadados? = null): Uri? {
        val nome = prefixo +SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val valores = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nome)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, PASTA)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            dados?.dataTomada?.let { put(MediaStore.Images.Media.DATE_TAKEN, it) }
        }
        val cr = ctx.contentResolver
        val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valores) ?: return null
        val ok = runCatching {
            cr.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 100, it) } == true
        }.getOrDefault(false)
        if (!ok) {
            cr.delete(uri, null, null)
            return null
        }
        dados?.gravar(ctx, uri)
        cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri
    }

    /** Apaga direto as fotos do Foco. Fotos de outros apps precisam de confirmação do Android (veja pedidoParaApagar). */
    fun apagar(ctx: Context, uri: Uri): Boolean =
        runCatching { ctx.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)

    /** Pedido do sistema ("Permitir que o Foco mova esta foto para a lixeira?") para fotos de outros apps. */
    fun pedidoParaApagar(ctx: Context, uri: Uri): android.app.PendingIntent? =
        if (android.os.Build.VERSION.SDK_INT < 30) null
        else runCatching { MediaStore.createTrashRequest(ctx.contentResolver, listOf(uri), true) }.getOrNull()
}

object Imagens {
    /** Abre a foto já girada corretamente, com o lado maior limitado a [maxLado]. */
    fun carregar(ctx: Context, uri: Uri, maxLado: Int): Bitmap? {
        val cr = ctx.contentResolver
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, limites) }
        if (limites.outWidth <= 0 || limites.outHeight <= 0) return null

        var amostra = 1
        while (max(limites.outWidth, limites.outHeight) / amostra > maxLado) amostra *= 2

        val opcoes = BitmapFactory.Options().apply {
            inSampleSize = amostra
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opcoes) } ?: return null
        val graus = runCatching {
            cr.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        }.getOrDefault(0)
        if (graus == 0) return bmp

        val m = Matrix().apply { postRotate(graus.toFloat()) }
        val girada = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (girada !== bmp) bmp.recycle()
        return girada
    }
}

object Favoritos {
    private const val CHAVE = "favoritos"

    fun todos(ctx: Context): Set<String> =
        ctx.getSharedPreferences("foco", Context.MODE_PRIVATE).getStringSet(CHAVE, emptySet()).orEmpty().toSet()

    fun alternar(ctx: Context, uri: Uri): Set<String> {
        val atual = todos(ctx).toMutableSet()
        val chave = uri.toString()
        if (!atual.add(chave)) atual.remove(chave)
        ctx.getSharedPreferences("foco", Context.MODE_PRIVATE).edit().putStringSet(CHAVE, atual).apply()
        return atual
    }
}

/** true se o endereço é de um vídeo (e não de uma foto). */
data class ItemMidia(val uri: Uri, val data: Long)

fun Uri.ehVideo(): Boolean = toString().contains("/video/")
