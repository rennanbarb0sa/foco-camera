package com.rennan.foco.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.Surface
import com.rennan.foco.Registro
import com.rennan.foco.galeria.Fotos
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

private fun novoVideo(ctx: Context, prefixo: String): Uri? {
    val nome = prefixo + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val valores = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, nome)
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        put(MediaStore.MediaColumns.RELATIVE_PATH, Fotos.PASTA_VIDEO)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    return ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, valores)
}

private fun liberar(ctx: Context, uri: Uri) {
    ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
}

/**
 * Câmera lenta: o vídeo é gravado em 60 fps e aqui os tempos de cada quadro são esticados [fator] vezes,
 * sem perder qualidade (não recomprime). O som é descartado, como na câmera lenta da Samsung.
 */
object CameraLenta {
    fun converter(ctx: Context, origem: Uri, fator: Int = 2): Uri? {
        val extrator = MediaExtractor()
        var destino: Uri? = null
        return runCatching {
            extrator.setDataSource(ctx, origem, null)
            val trilhaVideo = (0 until extrator.trackCount).firstOrNull {
                extrator.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return null
            extrator.selectTrack(trilhaVideo)
            val formato = extrator.getTrackFormat(trilhaVideo)
            destino = novoVideo(ctx, "FOCO_LENTA_") ?: return null
            ctx.contentResolver.openFileDescriptor(destino!!, "rw")!!.use { pfd ->
                val mux = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                if (formato.containsKey(MediaFormat.KEY_ROTATION)) mux.setOrientationHint(formato.getInteger(MediaFormat.KEY_ROTATION))
                val t = mux.addTrack(formato)
                mux.start()
                val tamanho = if (formato.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    max(formato.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE), 1 shl 20)
                } else {
                    8 shl 20
                }
                val buf = ByteBuffer.allocate(tamanho)
                val info = MediaCodec.BufferInfo()
                while (true) {
                    val n = extrator.readSampleData(buf, 0)
                    if (n < 0) break
                    val chave = (extrator.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                    info.set(0, n, extrator.sampleTime * fator, if (chave) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    mux.writeSampleData(t, buf, info)
                    extrator.advance()
                }
                mux.stop()
                mux.release()
            }
            liberar(ctx, destino!!)
            destino
        }.onFailure {
            Registro.anotar("Falha na câmera lenta: ${it.message}")
            destino?.let { d -> runCatching { ctx.contentResolver.delete(d, null, null) } }
        }.also { extrator.release() }.getOrNull()
    }
}

/**
 * Timelapse: recebe uma foto a cada intervalo e monta um vídeo de 30 quadros por segundo.
 * Ex.: 1 foto por segundo durante 1 minuto = 2 segundos de vídeo.
 */
class GravadorTimelapse private constructor(
    private val ctx: Context,
    private val uri: Uri,
    private val pfd: ParcelFileDescriptor,
    private val largura: Int,
    private val altura: Int,
) {
    private val muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val codec: MediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val superficie: Surface
    private var trilha = -1
    private var iniciou = false
    private var quadrosSaida = 0L
    var quadros = 0
        private set

    init {
        val formato = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, largura, altura).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 16_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec.configure(formato, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        superficie = codec.createInputSurface()
        codec.start()
    }

    /** Desenha a foto (cortada para preencher o quadro) e manda para o codificador. */
    fun adicionar(foto: Bitmap) {
        val canvas = superficie.lockHardwareCanvas()
        try {
            val escala = max(largura / foto.width.toFloat(), altura / foto.height.toFloat())
            val w = (largura / escala).toInt()
            val h = (altura / escala).toInt()
            val x = (foto.width - w) / 2
            val y = (foto.height - h) / 2
            canvas.drawBitmap(foto, Rect(x, y, x + w, y + h), Rect(0, 0, largura, altura), null)
        } finally {
            superficie.unlockCanvasAndPost(canvas)
        }
        quadros++
        drenar(false)
    }

    private fun drenar(fim: Boolean) {
        if (fim) codec.signalEndOfInputStream()
        val info = MediaCodec.BufferInfo()
        var esperas = 0
        while (true) {
            val i = codec.dequeueOutputBuffer(info, 10_000)
            when {
                i == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!fim || ++esperas > 300) return
                }
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    trilha = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    iniciou = true
                }
                i >= 0 -> {
                    val saida = codec.getOutputBuffer(i)
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && iniciou && saida != null) {
                        // Cada quadro dura 1/30 s, não importa quanto tempo passou entre as fotos.
                        info.presentationTimeUs = quadrosSaida * 1_000_000L / FPS
                        quadrosSaida++
                        saida.position(info.offset)
                        saida.limit(info.offset + info.size)
                        muxer.writeSampleData(trilha, saida, info)
                    }
                    codec.releaseOutputBuffer(i, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    /** Fecha o vídeo. Devolve o endereço dele, ou null se não houve quadros. */
    fun finalizar(): Uri? {
        runCatching { drenar(true) }
        runCatching { codec.stop() }
        runCatching { codec.release() }
        runCatching { superficie.release() }
        val ok = iniciou && quadrosSaida > 0
        runCatching { if (iniciou) muxer.stop() }
        runCatching { muxer.release() }
        runCatching { pfd.close() }
        return if (ok) {
            liberar(ctx, uri)
            uri
        } else {
            runCatching { ctx.contentResolver.delete(uri, null, null) }
            null
        }
    }

    companion object {
        const val FPS = 30

        /** Cria o gravador no tamanho certo pela orientação da primeira foto (1080×1920 ou 1920×1080). */
        fun criar(ctx: Context, primeira: Bitmap): GravadorTimelapse? = runCatching {
            val emPe = primeira.height >= primeira.width
            val uri = novoVideo(ctx, "FOCO_TIMELAPSE_") ?: return null
            val pfd = ctx.contentResolver.openFileDescriptor(uri, "rw") ?: return null
            GravadorTimelapse(ctx, uri, pfd, if (emPe) 1080 else 1920, if (emPe) 1920 else 1080)
        }.onFailure { Registro.anotar("Falha ao iniciar o timelapse: ${it.message}") }.getOrNull()
    }
}
