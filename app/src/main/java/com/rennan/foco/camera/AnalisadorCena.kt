package com.rennan.foco.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.max
import kotlin.math.sqrt

/** Resumo da luz da cena, atualizado ~2x por segundo. */
data class Leitura(
    val media: Float = 128f,      // brilho médio (0–255)
    val estourado: Float = 0f,    // fração de áreas quase brancas
    val escuro: Float = 0f,       // fração de áreas quase pretas
    val contraste: Float = 50f,   // desvio padrão do brilho
)

data class Sugestao(val texto: String, val modo: Modo?)

/** Lê o canal de brilho (Y) do visor, sem IA pesada, para dar dicas na hora. */
class AnalisadorCena : ImageAnalysis.Analyzer {
    private val _leitura = MutableStateFlow(Leitura())
    val leitura: StateFlow<Leitura> = _leitura
    private var ultimo = 0L

    override fun analyze(imagem: ImageProxy) {
        try {
            val agora = System.currentTimeMillis()
            if (agora - ultimo < 400) return
            ultimo = agora

            val plano = imagem.planes[0]
            val buffer = plano.buffer
            val passoLinha = plano.rowStride
            val passoPixel = plano.pixelStride
            var soma = 0L
            var soma2 = 0L
            var n = 0
            var altos = 0
            var baixos = 0
            var y = 0
            while (y < imagem.height) {
                var x = 0
                while (x < imagem.width) {
                    val v = buffer.get(y * passoLinha + x * passoPixel).toInt() and 0xFF
                    soma += v
                    soma2 += v * v
                    n++
                    if (v >= 245) altos++
                    if (v <= 18) baixos++
                    x += 8
                }
                y += 8
            }
            if (n == 0) return
            val media = soma.toFloat() / n
            val desvio = sqrt(max(0f, soma2.toFloat() / n - media * media))

            // Suaviza para as dicas não ficarem piscando.
            val a = 0.4f
            val ant = _leitura.value
            _leitura.value = Leitura(
                media = ant.media * (1 - a) + media * a,
                estourado = ant.estourado * (1 - a) + (altos.toFloat() / n) * a,
                escuro = ant.escuro * (1 - a) + (baixos.toFloat() / n) * a,
                contraste = ant.contraste * (1 - a) + desvio * a,
            )
        } finally {
            imagem.close()
        }
    }
}

/** Transforma a leitura em uma dica curta. Tocar na dica troca o modo. */
fun sugerir(l: Leitura, modo: Modo): Sugestao? = when {
    l.media < 45f && l.escuro > 0.45f && modo != Modo.NOITE && modo != Modo.PRO ->
        Sugestao("Pouca luz · toque para usar noite", Modo.NOITE)

    l.estourado > 0.12f && (modo == Modo.DIA || modo == Modo.RETRATO) ->
        Sugestao("Muita luz · toque para usar sol", Modo.SOL)

    l.contraste < 14f && l.media in 60f..200f ->
        Sugestao("Imagem lavada · limpe a lente", null)

    else -> null
}
