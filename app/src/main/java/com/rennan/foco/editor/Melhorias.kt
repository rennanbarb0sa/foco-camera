package com.rennan.foco.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Valores de -1 a 1 (0 = original). */
data class Ajustes(
    val luz: Float = 0f,
    val contraste: Float = 0f,
    val cor: Float = 0f,
    val calor: Float = 0f,
)

object Melhorias {

    /** Matriz de cor 4x5 usada tanto na prévia quanto no arquivo final. */
    fun matriz(a: Ajustes): FloatArray {
        val m = ColorMatrix()
        m.setSaturation(1f + a.cor)

        val k = if (a.contraste >= 0f) 1f + a.contraste * 0.8f else 1f + a.contraste * 0.5f
        val t = 128f * (1f - k)
        m.postConcat(ColorMatrix(floatArrayOf(
            k, 0f, 0f, 0f, t,
            0f, k, 0f, 0f, t,
            0f, 0f, k, 0f, t,
            0f, 0f, 0f, 1f, 0f,
        )))

        val luz = a.luz * 70f
        val q = a.calor * 0.12f
        m.postConcat(ColorMatrix(floatArrayOf(
            1f + q, 0f, 0f, 0f, luz + a.calor * 8f,
            0f, 1f, 0f, 0f, luz,
            0f, 0f, 1f - q, 0f, luz - a.calor * 8f,
            0f, 0f, 0f, 1f, 0f,
        )))
        return m.array
    }

    /**
     * Aplica os ajustes direto na foto, em faixas de 64 linhas.
     * Não cria uma segunda cópia, então funciona até em fotos de 50 MP.
     */
    fun aplicarNoLugar(b: Bitmap, a: Ajustes) {
        val m = matriz(a)
        val w = b.width
        val faixa = 64
        val buf = IntArray(w * faixa)
        var y = 0
        while (y < b.height) {
            val h = min(faixa, b.height - y)
            b.getPixels(buf, 0, w, 0, y, w, h)
            for (i in 0 until w * h) {
                val c = buf[i]
                val al = (c ushr 24) and 0xFF
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val bl = c and 0xFF
                val nr = (m[0] * r + m[1] * g + m[2] * bl + m[3] * al + m[4]).toInt().coerceIn(0, 255)
                val ng = (m[5] * r + m[6] * g + m[7] * bl + m[8] * al + m[9]).toInt().coerceIn(0, 255)
                val nb = (m[10] * r + m[11] * g + m[12] * bl + m[13] * al + m[14]).toInt().coerceIn(0, 255)
                buf[i] = (al shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
            b.setPixels(buf, 0, w, 0, y, w, h)
            y += h
        }
    }

    fun aplicar(origem: Bitmap, a: Ajustes): Bitmap {
        val saida = Bitmap.createBitmap(origem.width, origem.height, Bitmap.Config.ARGB_8888)
        val tinta = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matriz(a))
        }
        Canvas(saida).drawBitmap(origem, 0f, 0f, tinta)
        return saida
    }

    /**
     * Melhoria com um toque: estica o histograma (contraste), centraliza o brilho,
     * dá um pouco de vida às cores e corrige foto azulada.
     */
    fun automatico(b: Bitmap): Ajustes {
        val largura = 256
        val altura = max(1, b.height * largura / b.width)
        val p = Bitmap.createScaledBitmap(b, largura, altura, true)
        val px = IntArray(largura * altura)
        p.getPixels(px, 0, largura, 0, 0, largura, altura)
        if (p !== b) p.recycle()

        val hist = IntArray(256)
        var somaR = 0L
        var somaB = 0L
        var somaL = 0L
        for (c in px) {
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val bl = c and 0xFF
            val l = (r * 299 + g * 587 + bl * 114) / 1000
            hist[l]++
            somaR += r; somaB += bl; somaL += l
        }
        val n = px.size
        fun percentil(f: Float): Int {
            val alvo = (n * f).toInt()
            var acc = 0
            for (i in 0..255) { acc += hist[i]; if (acc >= alvo) return i }
            return 255
        }
        val p2 = percentil(0.02f)
        val p98 = percentil(0.98f)
        val media = somaL.toFloat() / n

        val faixa = max(40, p98 - p2)
        val k = (235f / faixa).coerceIn(1f, 1.5f)
        val contraste = ((k - 1f) / 0.8f).coerceIn(0f, 0.5f)
        val mediaDepois = k * (media - 128f) + 128f
        val luz = ((128f - mediaDepois) / 70f * 0.6f).coerceIn(-0.35f, 0.35f)
        val azulada = (somaB - somaR).toFloat() / n
        val calor = if (azulada > 8f) min(0.35f, azulada / 60f) else 0f

        return Ajustes(luz = luz, contraste = contraste, cor = 0.15f, calor = calor)
    }
}

/** Pedaço da foto guardado para poder desfazer um retoque. */
class Remendo(val x: Int, val y: Int, val w: Int, val h: Int, val pixels: IntArray) {
    fun restaurar(b: Bitmap) = b.setPixels(pixels, 0, w, x, y, w, h)
}

object Retoque {
    private const val AMOSTRAS = 32

    /**
     * Remove uma imperfeição (espinha, mancha, poeira) preenchendo o círculo com a
     * pele/fundo ao redor, com borda suave. Altera [b] e devolve o remendo para desfazer.
     */
    fun curar(b: Bitmap, cx: Int, cy: Int, raio: Int): Remendo {
        val anel = (raio * 1.35f).toInt() + 3
        val x0 = (cx - anel - 2).coerceAtLeast(0)
        val y0 = (cy - anel - 2).coerceAtLeast(0)
        val x1 = (cx + anel + 2).coerceAtMost(b.width - 1)
        val y1 = (cy + anel + 2).coerceAtMost(b.height - 1)
        val w = x1 - x0 + 1
        val h = y1 - y0 + 1
        val original = IntArray(w * h)
        b.getPixels(original, 0, w, x0, y0, w, h)
        val novo = original.copyOf()

        // Cor média (3x3) em pontos do anel ao redor da mancha.
        val ax = FloatArray(AMOSTRAS); val ay = FloatArray(AMOSTRAS)
        val ar = FloatArray(AMOSTRAS); val ag = FloatArray(AMOSTRAS); val ab = FloatArray(AMOSTRAS)
        for (i in 0 until AMOSTRAS) {
            val ang = 2.0 * Math.PI * i / AMOSTRAS
            val sx = (cx + Math.cos(ang) * anel).toFloat()
            val sy = (cy + Math.sin(ang) * anel).toFloat()
            ax[i] = sx; ay[i] = sy
            var r = 0f; var g = 0f; var bl = 0f; var cont = 0
            for (oy in -1..1) for (ox in -1..1) {
                val px = (sx.toInt() + ox - x0).coerceIn(0, w - 1)
                val py = (sy.toInt() + oy - y0).coerceIn(0, h - 1)
                val c = original[py * w + px]
                r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; bl += c and 0xFF; cont++
            }
            ar[i] = r / cont; ag[i] = g / cont; ab[i] = bl / cont
        }

        val bordaInterna = raio * 0.7f
        for (yy in 0 until h) {
            for (xx in 0 until w) {
                val gx = x0 + xx
                val gy = y0 + yy
                val dx = (gx - cx).toFloat()
                val dy = (gy - cy).toFloat()
                val d = sqrt(dx * dx + dy * dy)
                if (d > raio) continue

                // Média ponderada pela distância a cada ponto do anel (preenchimento suave).
                var sw = 0f; var r = 0f; var g = 0f; var bl = 0f
                for (i in 0 until AMOSTRAS) {
                    val ddx = ax[i] - gx; val ddy = ay[i] - gy
                    val peso = 1f / (ddx * ddx + ddy * ddy + 1f)
                    sw += peso; r += ar[i] * peso; g += ag[i] * peso; bl += ab[i] * peso
                }
                r /= sw; g /= sw; bl /= sw

                val idx = yy * w + xx
                val o = original[idx]
                val mistura = if (d <= bordaInterna) 1f else 1f - (d - bordaInterna) / (raio - bordaInterna)
                val nr = (r * mistura + ((o shr 16) and 0xFF) * (1 - mistura)).toInt().coerceIn(0, 255)
                val ng = (g * mistura + ((o shr 8) and 0xFF) * (1 - mistura)).toInt().coerceIn(0, 255)
                val nb = (bl * mistura + (o and 0xFF) * (1 - mistura)).toInt().coerceIn(0, 255)
                novo[idx] = (o and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        b.setPixels(novo, 0, w, x0, y0, w, h)
        return Remendo(x0, y0, w, h, original)
    }
}

/** Um toque de retoque, em posição relativa (0–1) à foto. */
data class PontoRetoque(val x: Float, val y: Float, val r: Float)
