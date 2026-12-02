package com.rennan.foco.camera

import android.content.ContentValues
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.provider.MediaStore
import android.util.Range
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
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.rennan.foco.galeria.Fotos
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** Concentra tudo o que fala com a câmera (CameraX + Camera2). */
class MotorCamera(private val context: Context) {

    private var provedor: ProcessCameraProvider? = null
    private var extensoes: ExtensionsManager? = null
    private val executorAnalise = Executors.newSingleThreadExecutor()

    var camera: Camera? = null
        private set
    var extensaoAtiva = false
        private set

    val preview: Preview = Preview.Builder().build()

    // Qualidade máxima: prioriza qualidade sobre velocidade e JPEG 100.
    val captura: ImageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .setJpegQuality(100)
        .build()

    private val analise: ImageAnalysis = ImageAnalysis.Builder()
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .build()

    suspend fun iniciar() {
        val p = ProcessCameraProvider.getInstance(context).await()
        provedor = p
        extensoes = runCatching { ExtensionsManager.getInstanceAsync(context, p).await() }.getOrNull()
    }

    /** Liga a câmera. Usa a extensão do fabricante (Noite/Retrato) quando o aparelho oferece. */
    fun vincular(dono: LifecycleOwner, modo: Modo, frontal: Boolean, analisador: ImageAnalysis.Analyzer) {
        val p = provedor ?: return
        val base = if (frontal) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val ext = extensoes
        val modoExt = modo.extensao

        var seletor = base
        extensaoAtiva = false
        if (modoExt != null && ext != null && ext.isExtensionAvailable(base, modoExt)) {
            seletor = ext.getExtensionEnabledCameraSelector(base, modoExt)
            extensaoAtiva = true
        }

        val casos = mutableListOf<UseCase>(preview, captura)
        val analiseSuportada = !extensaoAtiva ||
            (ext != null && modoExt != null && ext.isImageAnalysisSupported(base, modoExt))
        if (analiseSuportada) {
            analise.setAnalyzer(executorAnalise, analisador)
            casos += analise
        }

        p.unbindAll()
        camera = runCatching {
            p.bindToLifecycle(dono, seletor, *casos.toTypedArray())
        }.getOrElse {
            // Se a combinação falhar, volta para o modo simples.
            extensaoAtiva = false
            p.unbindAll()
            p.bindToLifecycle(dono, base, preview, captura)
        }
    }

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
        if (extensaoAtiva) return // a extensão do fabricante cuida do resto

        val opcoes = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, modo.balanco)
        if (modo == Modo.NOITE) {
            // Sem extensão de noite: deixa a câmera usar exposições mais longas.
            opcoes.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(8, 30))
        }
        Camera2CameraControl.from(cam.cameraControl).setCaptureRequestOptions(opcoes.build())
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
        val acao = FocusMeteringAction.Builder(ponto)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(acao)
    }

    fun zoom(razao: Float) {
        camera?.cameraControl?.setZoomRatio(razao)
    }

    fun faixaZoom(): ClosedFloatingPointRange<Float> {
        val z = camera?.cameraInfo?.zoomState?.value ?: return 1f..1f
        return z.minZoomRatio..z.maxZoomRatio
    }

    /** Tira a foto e salva direto em Imagens/Foco. */
    fun fotografar(aoTerminar: (Uri?) -> Unit) {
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
                override fun onImageSaved(resultado: ImageCapture.OutputFileResults) =
                    aoTerminar(resultado.savedUri)

                override fun onError(erro: ImageCaptureException) = aoTerminar(null)
            },
        )
    }

    fun encerrar() {
        provedor?.unbindAll()
        executorAnalise.shutdown()
    }
}
