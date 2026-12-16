package com.rennan.foco.camera

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.UseCase
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.rennan.foco.Registro
import com.rennan.foco.galeria.Fotos
import com.rennan.foco.galeria.Metadados
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/** Concentra tudo o que fala com a câmera (CameraX + Camera2). */
class MotorCamera(private val context: Context) {

    private var provedor: ProcessCameraProvider? = null
    private var extensoes: ExtensionsManager? = null
    private val executorAnalise = Executors.newSingleThreadExecutor()
    private val executorCaptura = Executors.newSingleThreadExecutor()

    var camera: Camera? = null
        private set
    var extensaoAtiva = false
        private set
    var analiseLigada = false
        private set

    val preview: Preview = Preview.Builder().build()

    // Qualidade máxima: prioriza qualidade sobre velocidade e JPEG 100.
    val captura: ImageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .setJpegQuality(100)
        .build()

    val analise: ImageAnalysis = ImageAnalysis.Builder()
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .build()

    /** Último código de erro informado pela câmera (CameraState), para o relatório. */
    @Volatile
    var ultimoErro: Int? = null
        private set

    suspend fun iniciar() {
        val p = ProcessCameraProvider.getInstance(context).await()
        provedor = p
        extensoes = runCatching { ExtensionsManager.getInstanceAsync(context, p).await() }.getOrNull()
    }

    /**
     * Liga a câmera. Usa a extensão do fabricante (Noite/Retrato) quando permitido e disponível.
     * [usarExtensao] e [usarAnalise] permitem religar num modo mais simples se a imagem não aparecer.
     */
    fun vincular(
        dono: LifecycleOwner,
        modo: Modo,
        frontal: Boolean,
        analisador: ImageAnalysis.Analyzer,
        usarExtensao: Boolean = true,
        usarAnalise: Boolean = true,
    ) {
        val p = provedor ?: return
        val base = if (frontal) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val ext = extensoes
        val modoExt = modo.extensao
        ultimoErro = null

        var seletor = base
        extensaoAtiva = false
        if (usarExtensao && modoExt != null && ext != null &&
            runCatching { ext.isExtensionAvailable(base, modoExt) }.getOrDefault(false)
        ) {
            seletor = ext.getExtensionEnabledCameraSelector(base, modoExt)
            extensaoAtiva = true
        }

        val casos = mutableListOf<UseCase>(preview, captura)
        analiseLigada = usarAnalise && (
            !extensaoAtiva ||
                (ext != null && modoExt != null && runCatching { ext.isImageAnalysisSupported(base, modoExt) }.getOrDefault(false))
            )
        if (analiseLigada) {
            analise.setAnalyzer(executorAnalise, analisador)
            casos += analise
        } else {
            analise.clearAnalyzer()
        }

        camera?.cameraInfo?.cameraState?.removeObservers(dono)
        p.unbindAll()
        camera = runCatching {
            p.bindToLifecycle(dono, seletor, *casos.toTypedArray())
        }.getOrElse { erro ->
            Registro.anotar("Falha ao ligar (${modo.nome}, extensão=$extensaoAtiva): ${erro.message}")
            extensaoAtiva = false
            analiseLigada = false
            analise.clearAnalyzer()
            p.unbindAll()
            runCatching { p.bindToLifecycle(dono, base, preview, captura) }.getOrNull()
        }
        camera?.cameraInfo?.cameraState?.observe(dono) { estado ->
            estado.error?.let {
                ultimoErro = it.code
                Registro.anotar("Câmera ${estado.type} com erro ${it.code} (${modo.nome}, extensão=$extensaoAtiva)")
            }
        }
    }

    /** true se o modo da Samsung existe e deixa a análise (rosto/mão) rodar junto. */
    fun extensaoPermiteAnalise(modo: Modo, frontal: Boolean): Boolean {
        val ext = extensoes ?: return false
        val modoExt = modo.extensao ?: return false
        val base = if (frontal) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        return runCatching {
            ext.isExtensionAvailable(base, modoExt) && ext.isImageAnalysisSupported(base, modoExt)
        }.getOrDefault(false)
    }

    /** Resolução real que o sensor está entregando. */
    fun resolucaoFoto(): Size? = captura.resolutionInfo?.resolution

    /** Aplica EV e balanço de branco do modo. */
    @OptIn(ExperimentalCamera2Interop::class)
    fun aplicarModo(modo: Modo) {
        val cam = camera ?: return
        val exp = cam.cameraInfo.exposureState
        if (exp.isExposureCompensationSupported) {
            val passo = exp.exposureCompensationStep.toFloat()
            if (passo > 0f) {
                val indice = (modo.ev / passo).roundToInt()
                    .coerceIn(exp.exposureCompensationRange.lower, exp.exposureCompensationRange.upper)
                cam.cameraControl.setExposureCompensationIndex(indice)
            }
        }
        if (extensaoAtiva) return

        val opcoes = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, modo.balanco)
        if (modo == Modo.NOITE) {
            // Só usa uma faixa de quadros que o próprio sensor diz aceitar (senão a imagem some).
            faixaNoite(cam)?.let { opcoes.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
        }
        Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(opcoes.build())
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun faixaNoite(cam: Camera): Range<Int>? {
        val faixas = runCatching {
            Camera2CameraInfo.from(cam.cameraInfo)
                .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        }.getOrNull() ?: return null
        return faixas.filter { it.upper <= 30 && it.lower < 15 }.minByOrNull { it.lower }
    }

    /** Modo Pro: ISO e tempo de exposição manuais. */
    @OptIn(ExperimentalCamera2Interop::class)
    fun aplicarManual(iso: Int, tempoNs: Long) {
        val cam = camera ?: return
        val opcoes = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, tempoNs)
            .build()
        Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(opcoes)
    }

    /** Valores de ISO e velocidade que o sensor realmente aceita. */
    @OptIn(ExperimentalCamera2Interop::class)
    fun limitesManuais(): Pair<List<Int>, List<Long>> {
        val info = camera?.cameraInfo ?: return ISOS to VELOCIDADES_NS
        val c2 = Camera2CameraInfo.from(info)
        val faixaIso = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val faixaTempo = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val isos = ISOS.filter { faixaIso == null || it in faixaIso.lower..faixaIso.upper }
        val tempos = VELOCIDADES_NS.filter { faixaTempo == null || it in faixaTempo.lower..faixaTempo.upper }
        return isos.ifEmpty { ISOS } to tempos.ifEmpty { VELOCIDADES_NS }
    }

    fun focar(visor: PreviewView, x: Float, y: Float) {
        val cam = camera ?: return
        val ponto = visor.meteringPointFactory.createPoint(x, y)
        cam.cameraControl.startFocusAndMetering(
            FocusMeteringAction.Builder(ponto).setAutoCancelDuration(4, TimeUnit.SECONDS).build(),
        )
    }

    /** Rosto em primeiro lugar: foco, luz e cor medidos no rosto. */
    fun focarRosto(r: RostoAlvo) {
        val cam = camera ?: return
        if (!analiseLigada) return
        val fabrica = SurfaceOrientedMeteringPointFactory(r.largura, r.altura, analise)
        val ponto = fabrica.createPoint(r.x, r.y, 0.12f)
        cam.cameraControl.startFocusAndMetering(
            FocusMeteringAction.Builder(
                ponto,
                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB,
            ).setAutoCancelDuration(3, TimeUnit.SECONDS).build(),
        )
    }

    fun zoom(razao: Float) {
        camera?.cameraControl?.setZoomRatio(razao)
    }

    fun faixaZoom(): ClosedFloatingPointRange<Float> {
        val z = camera?.cameraInfo?.zoomState?.value ?: return 1f..1f
        return z.minZoomRatio..z.maxZoomRatio
    }

    /** Tira a foto e salva direto em Imagens/Foco (arquivo original da câmera). */
    suspend fun fotografar(): Uri? = suspendCancellableCoroutine { cont ->
        val nome = "FOCO_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val valores = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nome)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Fotos.PASTA)
        }
        val saida = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            valores,
        ).build()
        captura.takePicture(
            saida,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(resultado: ImageCapture.OutputFileResults) {
                    if (cont.isActive) cont.resume(resultado.savedUri)
                }

                override fun onError(erro: ImageCaptureException) {
                    Registro.anotar("Falha ao fotografar: código ${erro.imageCaptureError} ${erro.message}")
                    if (cont.isActive) cont.resume(null)
                }
            },
        )
    }

    /** Captura para a memória (usada no HDR). */
    private suspend fun capturarBitmap(): Pair<Bitmap, Metadados?> = suspendCancellableCoroutine { cont ->
        captura.takePicture(
            executorCaptura,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(imagem: ImageProxy) {
                    try {
                        // Lê os dados da foto (data, ISO, câmera...) direto do JPEG antes de converter.
                        val dados = runCatching {
                            val buf = imagem.planes[0].buffer.duplicate().apply { rewind() }
                            val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                            Metadados.deStream(bytes.inputStream())
                        }.getOrNull()
                        val bruto = imagem.toBitmap()
                        val b = girar(bruto, imagem.imageInfo.rotationDegrees)
                        if (b !== bruto) bruto.recycle()
                        if (cont.isActive) cont.resume(b to dados)
                    } catch (e: Throwable) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } finally {
                        imagem.close()
                    }
                }

                override fun onError(erro: ImageCaptureException) {
                    if (cont.isActive) cont.resumeWithException(erro)
                }
            },
        )
    }

    /**
     * HDR: três fotos (≈ −1,7 / 0 / +1,7 EV) que depois são fundidas.
     * Devolve as três ou null se a câmera não permitir variar a exposição.
     */
    suspend fun capturarTrioHdr(): TrioHdr? {
        val cam = camera ?: return null
        val exp = cam.cameraInfo.exposureState
        if (!exp.isExposureCompensationSupported) return null
        val passo = exp.exposureCompensationStep.toFloat()
        if (passo <= 0f) return null
        val atual = exp.exposureCompensationIndex
        val delta = (1.7f / passo).roundToInt().coerceAtLeast(1)
        val faixa = exp.exposureCompensationRange
        val indices = listOf(atual - delta, atual, atual + delta).map { it.coerceIn(faixa.lower, faixa.upper) }
        val fotos = mutableListOf<Bitmap>()
        var dados: Metadados? = null
        try {
            for (i in indices) {
                runCatching { cam.cameraControl.setExposureCompensationIndex(i).await() }
                delay(120)
                val (b, d) = capturarBitmap()
                fotos += b
                if (fotos.size == 2) dados = d
            }
        } catch (e: Throwable) {
            Registro.anotar("Falha no HDR: ${e.message}")
            fotos.forEach { it.recycle() }
            return null
        } finally {
            runCatching { cam.cameraControl.setExposureCompensationIndex(atual) }
        }
        return TrioHdr(fotos[0], fotos[1], fotos[2], dados)
    }

    fun encerrar() {
        provedor?.unbindAll()
        executorAnalise.shutdown()
        executorCaptura.shutdown()
    }

    companion object {
        fun girar(b: Bitmap, graus: Int): Bitmap {
            if (graus % 360 == 0) return b
            val m = Matrix().apply { postRotate(graus.toFloat()) }
            return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        }
    }
}

/** As três exposições do HDR e os dados da foto normal (do meio). */
class TrioHdr(val escura: Bitmap, val media: Bitmap, val clara: Bitmap, val dados: Metadados?)
