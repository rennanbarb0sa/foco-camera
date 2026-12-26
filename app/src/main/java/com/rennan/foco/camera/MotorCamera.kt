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
import androidx.camera.camera2.interop.Camera2Interop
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
import androidx.camera.core.DynamicRange
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import android.annotation.SuppressLint
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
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

    // Últimos valores de exposição lidos do sensor (usados para travar a exposição no vídeo).
    @Volatile private var exposicaoAtualNs: Long = 0L
    @Volatile private var isoAtual: Int = 0

    val preview: Preview = criarPreview()

    @OptIn(ExperimentalCamera2Interop::class)
    private fun criarPreview(): Preview {
        val construtor = Preview.Builder()
        Camera2Interop.Extender(construtor).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, resultado: TotalCaptureResult) {
                resultado.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.let { exposicaoAtualNs = it }
                resultado.get(CaptureResult.SENSOR_SENSITIVITY)?.let { isoAtual = it }
            }
        })
        return construtor.build()
    }

    // ---- Vídeo ----
    var video: VideoCapture<Recorder>? = null
        private set
    var fotoNoVideo = false
        private set
    private var gravacao: Recording? = null
    val gravando get() = gravacao != null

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
    fun aplicarModo(modo: Modo, emVideo: Boolean = false, travar: Boolean = false) {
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
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, travar)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, travar)
        if (modo == Modo.NOITE && !emVideo) {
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

    // ---------------------------------------------------------------- VÍDEO

    /** Qualidades de vídeo que a câmera realmente aceita (resolução + quadros por segundo). */
    @androidx.annotation.OptIn(markerClass = [androidx.camera.core.ExperimentalCameraInfo::class])
    fun qualidadesSuportadas(frontal: Boolean): List<QualidadeVideo> {
        val p = provedor ?: return listOf(QualidadeVideo.FHD_30)
        val seletor = if (frontal) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val info = runCatching { p.getCameraInfo(seletor) }.getOrNull() ?: return listOf(QualidadeVideo.FHD_30)
        val qualidades = runCatching { Recorder.getVideoCapabilities(info).getSupportedQualities(DynamicRange.SDR) }
            .getOrDefault(emptyList())
        val faixas = info.supportedFrameRateRanges
        return QualidadeVideo.entries.filter { q ->
            q.qualidade in qualidades && faixas.any { it.lower <= q.fps && it.upper >= q.fps }
        }.ifEmpty { listOf(QualidadeVideo.FHD_30) }
    }

    /**
     * Liga a câmera para vídeo. Tenta, nesta ordem: vídeo + foto durante o vídeo com estabilização;
     * só vídeo; e por fim sem fixar os quadros por segundo.
     */
    @androidx.annotation.OptIn(markerClass = [androidx.camera.core.ExperimentalCameraInfo::class])
    fun vincularVideo(dono: LifecycleOwner, frontal: Boolean, q: QualidadeVideo) {
        val p = provedor ?: return
        val seletor = if (frontal) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        ultimoErro = null
        extensaoAtiva = false
        analiseLigada = false
        analise.clearAnalyzer()
        camera?.cameraInfo?.cameraState?.removeObservers(dono)
        p.unbindAll()

        val info = runCatching { p.getCameraInfo(seletor) }.getOrNull()
        val estabiliza = info != null &&
            runCatching { Recorder.getVideoCapabilities(info).isStabilizationSupported }.getOrDefault(false)

        fun criar(fixarFps: Boolean, estab: Boolean): VideoCapture<Recorder> {
            val gravador = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(q.qualidade, FallbackStrategy.lowerQualityOrHigherThan(q.qualidade)))
                .build()
            val b = VideoCapture.Builder(gravador)
            if (fixarFps) b.setTargetFrameRate(Range(q.fps, q.fps))
            if (estab) b.setVideoStabilizationEnabled(true)
            return b.build()
        }

        val tentativas = listOf(
            Triple(true, estabiliza, true),
            Triple(true, estabiliza, false),
            Triple(true, false, false),
            Triple(false, false, false),
        )
        camera = null
        for ((fps, estab, comFoto) in tentativas) {
            val vc = criar(fps, estab)
            val casos = if (comFoto) arrayOf<UseCase>(preview, vc, captura) else arrayOf<UseCase>(preview, vc)
            val cam = runCatching { p.bindToLifecycle(dono, seletor, *casos) }.getOrElse { erro ->
                Registro.anotar("Vídeo ${q.rotulo} (fps=$fps, estab=$estab, foto=$comFoto) recusado: ${erro.message}")
                p.unbindAll()
                null
            }
            if (cam != null) {
                camera = cam
                video = vc
                fotoNoVideo = comFoto
                break
            }
        }
        camera?.cameraInfo?.cameraState?.observe(dono) { estado ->
            estado.error?.let {
                ultimoErro = it.code
                Registro.anotar("Câmera (vídeo) ${estado.type} com erro ${it.code}")
            }
        }
    }

    /** Começa a gravar em Filmes/Foco. [aoEvento] recebe tempo, volume do áudio e o fim da gravação. */
    @SuppressLint("MissingPermission")
    fun gravar(ctx: Context, comAudio: Boolean, rotacao: Int, aoEvento: (VideoRecordEvent) -> Unit): Boolean {
        val vc = video ?: return false
        if (gravacao != null) return false
        vc.targetRotation = rotacao
        val nome = "VID_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val valores = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nome)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Fotos.PASTA_VIDEO)
        }
        val saida = MediaStoreOutputOptions.Builder(ctx.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(valores)
            .build()
        return runCatching {
            var pendente = vc.output.prepareRecording(ctx, saida)
            if (comAudio) pendente = pendente.withAudioEnabled()
            gravacao = pendente.start(ContextCompat.getMainExecutor(ctx)) { evento ->
                if (evento is VideoRecordEvent.Finalize) gravacao = null
                aoEvento(evento)
            }
            true
        }.getOrElse {
            Registro.anotar("Falha ao começar a gravar: ${it.message}")
            gravacao = null
            false
        }
    }

    fun pausar() { gravacao?.pause() }
    fun retomar() { gravacao?.resume() }
    fun parar() { gravacao?.stop() }

    /**
     * Trava exposição, foco e cor durante o vídeo (para a imagem não "respirar").
     * Com [cinema], fixa a velocidade em 1/(2×fps) — a regra dos 180° — e calcula o ISO para manter o brilho.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    fun travarVideo(estilo: Modo, cinema: Boolean, fps: Int, visor: PreviewView) {
        val cam = camera ?: return
        val centro = visor.meteringPointFactory.createPoint(visor.width / 2f, visor.height / 2f)
        cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(centro).disableAutoCancel().build())
        val alvo = 1_000_000_000L / (2L * fps)
        if (cinema && exposicaoAtualNs > 0 && isoAtual > 0) {
            val (isos, _) = limitesManuais()
            val c2 = Camera2CameraInfo.from(cam.cameraInfo)
            val faixaIso = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            val iso = (isoAtual.toDouble() * exposicaoAtualNs / alvo).roundToInt()
                .coerceIn(faixaIso?.lower ?: isos.first(), faixaIso?.upper ?: isos.last())
            val opcoes = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, alvo)
                .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, estilo.balanco)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
                .build()
            Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(opcoes)
            Registro.anotar("Vídeo travado em 180°: ${rotuloVelocidade(alvo)} ISO $iso")
        } else {
            aplicarModo(estilo, emVideo = true, travar = true)
        }
    }

    fun destravarVideo(estilo: Modo) {
        camera?.cameraControl?.cancelFocusAndMetering()
        aplicarModo(estilo, emVideo = true, travar = false)
    }

    /**
     * Vídeo pro: [iso]/[tempoNs] nulos = exposição automática; [focoDioptria] nulo = foco automático
     * (0 = infinito; maior = mais perto).
     */
    @OptIn(ExperimentalCamera2Interop::class)
    fun aplicarVideoPro(iso: Int?, tempoNs: Long?, balanco: Int, focoDioptria: Float?) {
        val cam = camera ?: return
        val b = CaptureRequestOptions.Builder()
        if (iso != null && tempoNs != null) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, tempoNs)
        } else {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        }
        b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, balanco)
        if (focoDioptria != null) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focoDioptria)
        } else {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
        }
        Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(b.build())
    }

    /** Foco mais próximo que a lente alcança, em dioptrias (0 = lente de foco fixo). */
    @OptIn(ExperimentalCamera2Interop::class)
    fun focoMaisProximo(): Float {
        val info = camera?.cameraInfo ?: return 0f
        return runCatching {
            Camera2CameraInfo.from(info).getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)
        }.getOrNull() ?: 0f
    }

    /** Uma foto na memória, já de pé (usada no timelapse). */
    suspend fun fotoParaTimelapse(): Bitmap = capturarBitmap().first

    fun lanterna(ligada: Boolean) {
        camera?.cameraControl?.enableTorch(ligada)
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
        val nome = "IMG_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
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
