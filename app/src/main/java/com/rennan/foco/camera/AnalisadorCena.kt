package com.rennan.foco.camera

import android.content.Context
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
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

/** Centro do maior rosto, em coordenadas do quadro de análise (para medir luz e foco nele). */
data class RostoAlvo(val x: Float, val y: Float, val largura: Float, val altura: Float)

data class Pessoas(
    val rostos: Int = 0,
    val sorrindo: Boolean = false,   // todos sorrindo por 2 leituras seguidas
    val piscou: Boolean = false,     // alguém de olhos fechados
    val palma: Boolean = false,      // mão aberta para a câmera
    val rosto: RostoAlvo? = null,
)

data class Sugestao(val texto: String, val modo: Modo?)

/** Lê a luz do visor e, quando ligado, procura rostos e mão aberta. Tudo no aparelho. */
class AnalisadorCena(private val ctx: Context) : ImageAnalysis.Analyzer {
    private val _leitura = MutableStateFlow(Leitura())
    val leitura: StateFlow<Leitura> = _leitura
    private val _pessoas = MutableStateFlow(Pessoas())
    val pessoas: StateFlow<Pessoas> = _pessoas

    @Volatile var rostosAtivos = true
    @Volatile var palmaAtiva = false
    @Volatile var sorrisoAtivo = false
    private var semRostoSeguidas = 0

    private var ultimaLuz = 0L
    private var ultimasPessoas = 0L
    private var sorrisoSeguido = 0

    private val detectorRosto by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(0.12f)
                .build(),
        )
    }
    private var reconhecedor: GestureRecognizer? = null
    private var gestosIndisponiveis = false

    override fun analyze(imagem: ImageProxy) {
        try {
            val agora = System.currentTimeMillis()
            if (agora - ultimaLuz >= 400) {
                ultimaLuz = agora
                lerLuz(imagem)
            }
            // Economia de bateria: com gestos ligados lê 2x por segundo; sem gestos, 1x por segundo;
            // sem ninguém no quadro há um tempo, só a cada 2 segundos.
            val gestos = palmaAtiva || sorrisoAtivo
            val intervalo = when {
                gestos -> 500L
                semRostoSeguidas >= 6 -> 2000L
                else -> 1000L
            }
            if ((rostosAtivos || palmaAtiva) && agora - ultimasPessoas >= intervalo) {
                ultimasPessoas = agora
                runCatching { lerPessoas(imagem) }
            }
        } finally {
            imagem.close()
        }
    }

    private fun lerLuz(imagem: ImageProxy) {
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
        val a = 0.4f
        val ant = _leitura.value
        _leitura.value = Leitura(
            media = ant.media * (1 - a) + media * a,
            estourado = ant.estourado * (1 - a) + (altos.toFloat() / n) * a,
            escuro = ant.escuro * (1 - a) + (baixos.toFloat() / n) * a,
            contraste = ant.contraste * (1 - a) + desvio * a,
        )
    }

    private fun lerPessoas(imagem: ImageProxy) {
        val graus = imagem.imageInfo.rotationDegrees
        val w = imagem.width
        val h = imagem.height
        val bruto = imagem.toBitmap()
        val bmp = MotorCamera.girar(bruto, graus)
        var res = Pessoas()

        if (rostosAtivos) {
            val rostos = Tasks.await(detectorRosto.process(InputImage.fromBitmap(bmp, 0)))
            semRostoSeguidas = if (rostos.isEmpty()) semRostoSeguidas + 1 else 0
            if (rostos.isNotEmpty()) {
                val todosSorrindo = rostos.all { (it.smilingProbability ?: 0f) > 0.7f }
                sorrisoSeguido = if (todosSorrindo) sorrisoSeguido + 1 else 0
                val piscou = rostos.any {
                    (it.leftEyeOpenProbability ?: 1f) < 0.25f && (it.rightEyeOpenProbability ?: 1f) < 0.25f
                }
                val maior = rostos.maxBy { it.boundingBox.width() * it.boundingBox.height() }
                val (bx, by) = paraQuadro(maior.boundingBox.exactCenterX(), maior.boundingBox.exactCenterY(), graus, w, h)
                res = res.copy(
                    rostos = rostos.size,
                    sorrindo = sorrisoSeguido >= 2,
                    piscou = piscou,
                    rosto = RostoAlvo(bx, by, w.toFloat(), h.toFloat()),
                )
            } else {
                sorrisoSeguido = 0
            }
        }

        if (palmaAtiva) {
            reconhecedorGestos()?.let { r ->
                val resultado = r.recognize(BitmapImageBuilder(bmp).build())
                val palma = resultado.gestures().any { lista ->
                    val g = lista.firstOrNull()
                    g != null && g.categoryName() == "Open_Palm" && g.score() > 0.6f
                }
                res = res.copy(palma = palma)
            }
        }

        _pessoas.value = res
        if (bmp !== bruto) bmp.recycle()
        bruto.recycle()
    }

    private fun reconhecedorGestos(): GestureRecognizer? {
        if (gestosIndisponiveis) return null
        reconhecedor?.let { return it }
        return runCatching {
            GestureRecognizer.createFromOptions(
                ctx,
                GestureRecognizer.GestureRecognizerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath("gesture_recognizer.task").build())
                    .setRunningMode(RunningMode.IMAGE)
                    .setNumHands(2)
                    .build(),
            )
        }.onFailure { gestosIndisponiveis = true }.getOrNull().also { reconhecedor = it }
    }

    /** Converte um ponto da imagem já girada de volta para o quadro original da câmera. */
    private fun paraQuadro(x: Float, y: Float, graus: Int, w: Int, h: Int): Pair<Float, Float> = when (graus) {
        90 -> y to (h - 1 - x)
        180 -> (w - 1 - x) to (h - 1 - y)
        270 -> (w - 1 - y) to x
        else -> x to y
    }

    fun encerrar() {
        runCatching { detectorRosto.close() }
        runCatching { reconhecedor?.close() }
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
