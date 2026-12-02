package com.rennan.foco.camera

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * HDR por fusão de exposições: o céu e a areia vêm da foto mais escura,
 * as sombras da mais clara e o resto da normal. As fotos são alinhadas antes
 * para compensar o leve movimento da mão entre as capturas.
 */
object Hdr {

    fun fundir(escura: Bitmap, media: Bitmap, clara: Bitmap): Bitmap {
        val w = media.width
        val h = media.height
        if (escura.width != w || escura.height != h || clara.width != w || clara.height != h) return media
        val saida = if (media.isMutable) media else media.copy(Bitmap.Config.ARGB_8888, true)

        val (dxE, dyE) = alinhar(media, escura)
        val (dxC, dyC) = alinhar(media, clara)

        // Mapa de luz da foto normal em baixa resolução, suavizado (evita manchas).
        val f = 8
        val mw = max(1, w / f)
        val mh = max(1, h / f)
        val mapa = luminancia(media, mw, mh)
        repeat(2) { suavizar(mapa, mw, mh) }

        val lE = IntArray(w)
        val lM = IntArray(w)
        val lC = IntArray(w)
        val out = IntArray(w)
        for (y in 0 until h) {
            media.getPixels(lM, 0, w, 0, y, w, 1)
            escura.getPixels(lE, 0, w, 0, (y + dyE).coerceIn(0, h - 1), w, 1)
            clara.getPixels(lC, 0, w, 0, (y + dyC).coerceIn(0, h - 1), w, 1)
            val fy = (y.toFloat() / f - 0.5f).coerceIn(0f, (mh - 1).toFloat())
            for (x in 0 until w) {
                val fx = (x.toFloat() / f - 0.5f).coerceIn(0f, (mw - 1).toFloat())
                val l = amostrar(mapa, mw, mh, fx, fy)
                val pE = suave(0.55f, 0.92f, l)
                val pC = 1f - suave(0.06f, 0.40f, l)
                val pM = 1f - 0.8f * max(pE, pC)
                val soma = pE + pM + pC

                val e = lE[(x + dxE).coerceIn(0, w - 1)]
                val m = lM[x]
                val c = lC[(x + dxC).coerceIn(0, w - 1)]
                val r = (((e shr 16) and 0xFF) * pE + ((m shr 16) and 0xFF) * pM + ((c shr 16) and 0xFF) * pC) / soma
                val g = (((e shr 8) and 0xFF) * pE + ((m shr 8) and 0xFF) * pM + ((c shr 8) and 0xFF) * pC) / soma
                val b = ((e and 0xFF) * pE + (m and 0xFF) * pM + (c and 0xFF) * pC) / soma
                out[x] = (0xFF shl 24) or
                    (r.toInt().coerceIn(0, 255) shl 16) or
                    (g.toInt().coerceIn(0, 255) shl 8) or
                    b.toInt().coerceIn(0, 255)
            }
            saida.setPixels(out, 0, w, 0, y, w, 1)
        }
        return saida
    }

    private fun suave(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    private fun luminancia(b: Bitmap, w: Int, h: Int): FloatArray {
        val p = Bitmap.createScaledBitmap(b, w, h, true)
        val px = IntArray(w * h)
        p.getPixels(px, 0, w, 0, 0, w, h)
        if (p !== b) p.recycle()
        return FloatArray(w * h) { i ->
            val c = px[i]
            (((c shr 16) and 0xFF) * 0.299f + ((c shr 8) and 0xFF) * 0.587f + (c and 0xFF) * 0.114f) / 255f
        }
    }

    private fun suavizar(m: FloatArray, w: Int, h: Int) {
        val t = m.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            var n = 0
            for (oy in -1..1) for (ox in -1..1) {
                val xx = x + ox
                val yy = y + oy
                if (xx in 0 until w && yy in 0 until h) { s += t[yy * w + xx]; n++ }
            }
            m[y * w + x] = s / n
        }
    }

    private fun amostrar(m: FloatArray, w: Int, h: Int, fx: Float, fy: Float): Float {
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val x1 = min(x0 + 1, w - 1)
        val y1 = min(y0 + 1, h - 1)
        val tx = fx - x0
        val ty = fy - y0
        val a = m[y0 * w + x0] * (1 - tx) + m[y0 * w + x1] * tx
        val b = m[y1 * w + x0] * (1 - tx) + m[y1 * w + x1] * tx
        return a * (1 - ty) + b * ty
    }

    // ---- Alinhamento (bitmaps de limiar mediano: funcionam mesmo com exposições diferentes) ----

    private class Mtb(val bits: BooleanArray, val valido: BooleanArray, val w: Int, val h: Int)

    private fun mtb(b: Bitmap, fator: Int): Mtb {
        val w = max(1, b.width / fator)
        val h = max(1, b.height / fator)
        val l = luminancia(b, w, h)
        val hist = IntArray(256)
        for (v in l) hist[(v * 255).toInt().coerceIn(0, 255)]++
        var acc = 0
        var mediana = 128
        for (i in 0..255) { acc += hist[i]; if (acc >= l.size / 2) { mediana = i; break } }
        val bits = BooleanArray(l.size)
        val valido = BooleanArray(l.size)
        for (i in l.indices) {
            val v = (l[i] * 255).toInt()
            bits[i] = v > mediana
            valido[i] = abs(v - mediana) > 4
        }
        return Mtb(bits, valido, w, h)
    }

    private fun buscar(a: Mtb, b: Mtb, cx: Int, cy: Int, raio: Int): Pair<Int, Int> {
        var melhor = Long.MAX_VALUE
        var mx = cx
        var my = cy
        for (dy in cy - raio..cy + raio) for (dx in cx - raio..cx + raio) {
            var erro = 0L
            var n = 0L
            for (y in max(0, -dy) until min(a.h, a.h - dy)) {
                val ia = y * a.w
                val ib = (y + dy) * a.w
                for (x in max(0, -dx) until min(a.w, a.w - dx)) {
                    val i = ia + x
                    val j = ib + x + dx
                    if (a.valido[i] && b.valido[j]) {
                        n++
                        if (a.bits[i] != b.bits[j]) erro++
                    }
                }
            }
            val nota = if (n == 0L) Long.MAX_VALUE else erro * 100_000 / n
            if (nota < melhor) { melhor = nota; mx = dx; my = dy }
        }
        return mx to my
    }

    /** Desloca [alvo] para casar com [ref]. Busca grossa (1/16) e depois fina (1/4). */
    private fun alinhar(ref: Bitmap, alvo: Bitmap): Pair<Int, Int> = runCatching {
        val (gx, gy) = buscar(mtb(ref, 16), mtb(alvo, 16), 0, 0, 6)
        val (fx, fy) = buscar(mtb(ref, 4), mtb(alvo, 4), gx * 4, gy * 4, 3)
        (fx * 4) to (fy * 4)
    }.getOrDefault(0 to 0)
}
