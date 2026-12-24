package com.rennan.foco.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.rennan.foco.Registro
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Estilos do Reacender (inspirados em looks de câmera; nada a ver com as marcas). */
enum class Estilo(val rotulo: String) {
    NENHUM("Nenhum"),
    G7X("G7X"),
    FLASH("Flash noturno"),
    DIGICAM("Digicam"),
    SOL("Sol suave"),
    AZUL("Hora azul"),
    ESTUDIO("Estúdio"),
}

/**
 * Mapas de luz em baixa resolução: onde está o rosto, onde está a pessoa e o brilho (glow).
 * Calculados uma vez por foto; servem para a prévia e para o arquivo final em qualquer tamanho.
 */
class Mapas(val w: Int, val h: Int, val rosto: FloatArray, val pessoa: FloatArray)

object Reacender {
    private const val GRADE = 128

    /** Encontra o rosto e recorta a pessoa do fundo (tudo no celular, sem internet). */
    fun mapas(foto: Bitmap): Mapas {
        val escala = 512f / max(foto.width, foto.height)
        val pequena = Bitmap.createScaledBitmap(foto, max(1, (foto.width * escala).roundToInt()), max(1, (foto.height * escala).roundToInt()), true)
        val gw = GRADE
        val gh = max(1, (GRADE * foto.height / foto.width.toFloat()).roundToInt())

        // Rosto (maior da foto). Sem rosto: centro um pouco acima do meio.
        var cx = 0.5f
        var cy = 0.4f
        var fw = 0.3f
        var fh = 0.36f
        runCatching {
            val detector = FaceDetection.getClient(
                FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE).build(),
            )
            val rostos = Tasks.await(detector.process(InputImage.fromBitmap(pequena, 0)))
            detector.close()
            rostos.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }?.let { r ->
                cx = r.boundingBox.exactCenterX() / pequena.width
                cy = r.boundingBox.exactCenterY() / pequena.height
                fw = r.boundingBox.width() / pequena.width.toFloat()
                fh = r.boundingBox.height() / pequena.height.toFloat()
            }
        }.onFailure { Registro.anotar("Reacender: rosto não detectado (${it.message})") }

        val rosto = FloatArray(gw * gh)
        for (y in 0 until gh) for (x in 0 until gw) {
            val dx = (x / (gw - 1f) - cx) / (fw * 0.95f)
            val dy = (y / (gh - 1f) - cy) / (fh * 1.0f)
            rosto[y * gw + x] = exp(-(dx * dx + dy * dy))
        }

        // Pessoa (recorte por IA). Se falhar, usa uma mancha larga em volta do rosto e do tronco.
        var pessoa: FloatArray? = null
        runCatching {
            val seg = Segmentation.getClient(
                SelfieSegmenterOptions.Builder()
                    .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                    .enableRawSizeMask()
                    .build(),
            )
            val mascara = Tasks.await(seg.process(InputImage.fromBitmap(pequena, 0)))
            seg.close()
            val mw = mascara.width
            val mh = mascara.height
            val buf = mascara.buffer.apply { rewind() }.asFloatBuffer()
            val bruto = FloatArray(mw * mh).also { buf.get(it) }
            pessoa = FloatArray(gw * gh) { i ->
                val x = i % gw
                val y = i / gw
                val mx = (x / (gw - 1f) * (mw - 1)).roundToInt().coerceIn(0, mw - 1)
                val my = (y / (gh - 1f) * (mh - 1)).roundToInt().coerceIn(0, mh - 1)
                bruto[my * mw + mx]
            }
        }.onFailure { Registro.anotar("Reacender: recorte da pessoa indisponível (${it.message})") }
        val p = pessoa ?: FloatArray(gw * gh) { i ->
            val dx = ((i % gw) / (gw - 1f) - cx) / 0.42f
            val dy = ((i / gw) / (gh - 1f) - (cy + 0.12f)) / 0.48f
            exp(-(dx * dx + dy * dy))
        }
        repeat(3) { suavizar(p, gw, gh, 2) }
        if (pequena !== foto) pequena.recycle()
        return Mapas(gw, gh, rosto, p)
    }

    private fun suavizar(m: FloatArray, w: Int, h: Int, r: Int) {
        val t = m.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            var n = 0
            for (oy in -r..r) for (ox in -r..r) {
                val xx = x + ox
                val yy = y + oy
                if (xx in 0 until w && yy in 0 until h) { s += t[yy * w + xx]; n++ }
            }
            m[y * w + x] = s / n
        }
    }

    private fun amostrar(m: FloatArray, w: Int, h: Int, u: Float, v: Float): Float {
        val fx = u * (w - 1)
        val fy = v * (h - 1)
        val x0 = fx.toInt().coerceIn(0, w - 1)
        val y0 = fy.toInt().coerceIn(0, h - 1)
        val x1 = min(x0 + 1, w - 1)
        val y1 = min(y0 + 1, h - 1)
        val tx = fx - x0
        val ty = fy - y0
        val a = m[y0 * w + x0] * (1 - tx) + m[y0 * w + x1] * tx
        val b = m[y1 * w + x0] * (1 - tx) + m[y1 * w + x1] * tx
        return a * (1 - ty) + b * ty
    }

    private fun ombro(a: Float, k: Float): Float = if (a < k) a else k + (1 - k) * (1 - exp(-(a - k) / (1 - k)))

    /** Transforma uma cor (0–1) conforme o estilo. Escreve o resultado em [out]. */
    private fun transformar(
        r0: Float, g0: Float, b0: Float, mR: Float, mP: Float, u: Float, v: Float,
        e: Estilo, t: Float, out: FloatArray,
    ) {
        var r = r0
        var g = g0
        var b = b0
        fun flash(rosto: Float, fundo: Float) {
            val f = fundo + (1 - fundo) * mP
            val k = 1 + rosto * mR
            val add = 0.04f * rosto * mR
            r = r * f * k + add; g = g * f * k + add; b = b * f * k + add
        }
        fun cont(c: Float) { r = (r - 0.5f) * c + 0.5f; g = (g - 0.5f) * c + 0.5f; b = (b - 0.5f) * c + 0.5f }
        fun sat(s: Float) {
            val l = 0.299f * r + 0.587f * g + 0.114f * b
            r = l + (r - l) * s; g = l + (g - l) * s; b = l + (b - l) * s
        }
        when (e) {
            Estilo.NENHUM -> Unit
            Estilo.G7X -> {
                flash(0.5f * t, 1 - 0.25f * t)
                r *= 1 + 0.1f * t; b *= 1 - 0.12f * t
                sat(1 + 0.15f * t); cont(1 - 0.1f * t)
                r = ombro(r, 0.78f); g = ombro(g, 0.78f); b = ombro(b, 0.78f)
            }
            Estilo.FLASH -> {
                flash(0.9f * t, 1 - 0.8f * t)
                r *= 1 + 0.06f * t; b *= 1 - 0.06f * t
                cont(1 + 0.1f * t)
                r = ombro(r, 0.75f); g = ombro(g, 0.75f); b = ombro(b, 0.75f)
            }
            Estilo.DIGICAM -> {
                flash(0.4f * t, 1 - 0.15f * t)
                sat(1 - 0.3f * t)
                val base = 0.11f * t
                val k = 1 - 0.18f * t
                r = base + k * r; g = base + k * g; b = base + k * b
                g *= 1 + 0.05f * t; b *= 1 - 0.06f * t
            }
            Estilo.SOL -> {
                val dir = (1.2f - (u + v) * 0.9f).coerceIn(0f, 1f)
                r += (0.2f * dir + 0.16f * mR) * t * 0.6f
                g += (0.11f * dir + 0.1f * mR) * t * 0.6f
                cont(1 - 0.15f * t)
                r = ombro(r, 0.8f); g = ombro(g, 0.8f); b = ombro(b, 0.8f)
                r *= 1 + 0.06f * t; b *= 1 - 0.18f * t
            }
            Estilo.AZUL -> {
                val esc = 1 - 0.3f * t
                val fr = r * (1 - 0.3f * t) * esc
                val fg = g * (1 - 0.13f * t) * esc
                val fb = b * (1 + 0.3f * t) * esc
                r = fr * (1 - mP) + r * mP
                g = fg * (1 - mP) + g * mP
                b = fb * (1 - mP) + b * (1 + 0.05f * t) * mP
                cont(1 + 0.1f * t); sat(1 - 0.08f * t)
            }
            Estilo.ESTUDIO -> {
                val l = 0.299f * r + 0.587f * g + 0.114f * b
                val sombra = ((0.5f - l).coerceIn(0f, 0.5f)) * 2
                val add = sombra * 0.3f * t * mP
                val k = (1 - 0.17f * t) + 0.17f * t * mP
                r = (r + add) * k; g = (g + add) * k; b = (b + add) * k
            }
        }
        out[0] = r; out[1] = g; out[2] = b
    }

    private fun forcaBrilho(e: Estilo, t: Float) = when (e) {
        Estilo.G7X -> 0.3f * t
        Estilo.FLASH -> 0.55f * t
        Estilo.SOL -> 0.45f * t
        else -> 0f
    }

    private fun granulado(e: Estilo, t: Float) = when (e) {
        Estilo.G7X -> 0.012f * t
        Estilo.FLASH -> 0.025f * t
        Estilo.DIGICAM -> 0.05f * t
        else -> 0f
    }

    /**
     * Aplica o estilo direto na foto (deve ser mutável), em faixas, para caber até em fotos de 50 MP.
     * [intensidade] de 0 a 1. [comData] escreve a data laranja no canto (estilo câmera antiga).
     */
    fun aplicar(foto: Bitmap, estilo: Estilo, intensidade: Float, m: Mapas, comData: Boolean) {
        if (estilo == Estilo.NENHUM) return
        val t = intensidade.coerceIn(0f, 1f) * 1.4f // 0,6 na régua ≈ intensidade da prévia aprovada
        val w = foto.width
        val h = foto.height
        val out = FloatArray(3)

        // Brilho (glow) calculado numa grade pequena: partes claras depois do estilo, borradas.
        val forca = forcaBrilho(estilo, t)
        var gr: FloatArray? = null
        var gg: FloatArray? = null
        var gb: FloatArray? = null
        if (forca > 0f) {
            val pq = Bitmap.createScaledBitmap(foto, m.w, m.h, true)
            val px = IntArray(m.w * m.h)
            pq.getPixels(px, 0, m.w, 0, 0, m.w, m.h)
            if (pq !== foto) pq.recycle()
            val rr = FloatArray(px.size); val ggg = FloatArray(px.size); val bb = FloatArray(px.size)
            for (i in px.indices) {
                val c = px[i]
                val u = (i % m.w) / (m.w - 1f)
                val v = (i / m.w) / (m.h - 1f)
                transformar(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f,
                    m.rosto[i], m.pessoa[i], u, v, estilo, t, out)
                val l = 0.299f * out[0] + 0.587f * out[1] + 0.114f * out[2]
                val peso = ((l - 0.7f) / 0.3f).coerceIn(0f, 1f)
                rr[i] = out[0] * peso; ggg[i] = out[1] * peso; bb[i] = out[2] * peso
            }
            repeat(3) { suavizar(rr, m.w, m.h, 2); suavizar(ggg, m.w, m.h, 2); suavizar(bb, m.w, m.h, 2) }
            gr = rr; gg = ggg; gb = bb
        }

        val grao = granulado(estilo, t)
        val faixa = 64
        val linha = IntArray(w * faixa)
        var y0 = 0
        while (y0 < h) {
            val n = min(faixa, h - y0)
            foto.getPixels(linha, 0, w, 0, y0, w, n)
            for (yy in 0 until n) {
                val y = y0 + yy
                val v = y / (h - 1f).coerceAtLeast(1f)
                for (x in 0 until w) {
                    val i = yy * w + x
                    val c = linha[i]
                    val u = x / (w - 1f).coerceAtLeast(1f)
                    val mR = amostrar(m.rosto, m.w, m.h, u, v)
                    val mP = amostrar(m.pessoa, m.w, m.h, u, v)
                    transformar(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f,
                        mR, mP, u, v, estilo, t, out)
                    var r = out[0]; var g = out[1]; var b = out[2]
                    if (gr != null) {
                        r += amostrar(gr, m.w, m.h, u, v) * forca
                        g += amostrar(gg!!, m.w, m.h, u, v) * forca
                        b += amostrar(gb!!, m.w, m.h, u, v) * forca
                    }
                    if (grao > 0f) {
                        val hsh = (x * 73856093) xor (y * 19349663)
                        val ruido = ((hsh and 0xFFFF) / 65535f - 0.5f) * 2f * grao
                        r += ruido; g += ruido; b += ruido
                    }
                    linha[i] = (c and 0xFF000000.toInt()) or
                        ((r * 255).roundToInt().coerceIn(0, 255) shl 16) or
                        ((g * 255).roundToInt().coerceIn(0, 255) shl 8) or
                        (b * 255).roundToInt().coerceIn(0, 255)
                }
            }
            foto.setPixels(linha, 0, w, 0, y0, w, n)
            y0 += n
        }

        if (comData && estilo == Estilo.DIGICAM) {
            val texto = SimpleDateFormat("dd MM ''yy", Locale.US).format(Date())
            val tinta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFF9628.toInt()
                textSize = w * 0.045f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setShadowLayer(w * 0.004f, 0f, 0f, 0x66FF6400)
            }
            val largura = tinta.measureText(texto)
            Canvas(foto).drawText(texto, w - largura - w * 0.05f, h - h * 0.04f, tinta)
        }
    }

    /** Cor aproximada do estilo para a prévia ao vivo da câmera (o efeito completo é aplicado depois do clique). */
    fun matrizPrevia(e: Estilo): FloatArray? = when (e) {
        Estilo.NENHUM, Estilo.ESTUDIO -> null
        Estilo.G7X -> floatArrayOf(1.08f, 0f, 0f, 0f, 8f, 0f, 1.0f, 0f, 0f, 4f, 0f, 0f, 0.9f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
        Estilo.FLASH -> floatArrayOf(1.12f, 0f, 0f, 0f, -14f, 0f, 1.08f, 0f, 0f, -14f, 0f, 0f, 1.04f, 0f, -14f, 0f, 0f, 0f, 1f, 0f)
        Estilo.DIGICAM -> floatArrayOf(0.8f, 0.1f, 0.02f, 0f, 22f, 0.06f, 0.86f, 0.02f, 0f, 24f, 0.06f, 0.1f, 0.72f, 0f, 18f, 0f, 0f, 0f, 1f, 0f)
        Estilo.SOL -> floatArrayOf(1.08f, 0f, 0f, 0f, 18f, 0f, 1.0f, 0f, 0f, 8f, 0f, 0f, 0.84f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
        Estilo.AZUL -> floatArrayOf(0.84f, 0f, 0f, 0f, 0f, 0f, 0.92f, 0f, 0f, 0f, 0f, 0f, 1.14f, 0f, 6f, 0f, 0f, 0f, 1f, 0f)
    }
}
