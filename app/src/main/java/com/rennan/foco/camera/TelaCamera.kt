package com.rennan.foco.camera

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraState
import androidx.camera.core.ImageCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.FlashAuto
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.rennan.foco.editor.Estilo
import com.rennan.foco.ui.Tema
import com.rennan.foco.editor.Reacender
import com.rennan.foco.editor.reacenderArquivo
import com.rennan.foco.Tarefas
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rennan.foco.Atualizador
import com.rennan.foco.FolhaAtualizacao
import com.rennan.foco.Registro
import com.rennan.foco.VersaoNova
import com.rennan.foco.galeria.Fotos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private val VERDE = Color(0xFF97C459)
private val AMBAR = Color(0xFFEF9F27)
private val VERMELHO = Color(0xFFE24B4A)
private val PILULA = Color.Black.copy(alpha = 0.32f)

@Composable
fun TelaCamera(abrirGaleria: (Uri?) -> Unit) {
    val ctx = LocalContext.current
    var permitido by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitido = it }
    LaunchedEffect(Unit) { if (!permitido) pedir.launch(Manifest.permission.CAMERA) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (permitido) {
            Visor(abrirGaleria)
        } else {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("O Foco precisa da câmera", color = Color.White)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { pedir.launch(Manifest.permission.CAMERA) }) { Text("Permitir câmera") }
            }
        }
    }
}

@Composable
private fun Visor(abrirGaleria: (Uri?) -> Unit) {
    val ctx = LocalContext.current
    val dono = LocalLifecycleOwner.current
    val escopo = rememberCoroutineScope()
    val densidade = LocalDensity.current

    val motor = remember { MotorCamera(ctx) }
    val cena = remember { AnalisadorCena(ctx) }
    val sensores = rememberSensores()
    val visor = remember {
        PreviewView(ctx).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    var opcoes by remember { mutableStateOf(Opcoes.carregar(ctx)) }
    var mostrarOpcoes by remember { mutableStateOf(false) }
    var fx by remember { mutableStateOf(Estilo.NENHUM) }
    var fxIntensidade by remember { mutableFloatStateOf(0.6f) }
    var fxData by remember { mutableStateOf(true) }
    var mostrarFx by remember { mutableStateOf(false) }
    var pronto by remember { mutableStateOf(false) }
    var modo by remember { mutableStateOf(Modo.DIA) }
    var frontal by remember { mutableStateOf(false) }
    var flash by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var faixaZoom by remember { mutableStateOf(1f..1f) }
    var dicaModo by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var contagem by remember { mutableStateOf<Int?>(null) }
    var ultima by remember { mutableStateOf<Uri?>(null) }
    var miniatura by remember { mutableStateOf<ImageBitmap?>(null) }
    var pontoFoco by remember { mutableStateOf<Offset?>(null) }
    var clarao by remember { mutableStateOf(false) }
    var resolucaoReal by remember { mutableStateOf<String?>(null) }
    var religando by remember { mutableStateOf(false) }

    // ---- Vídeo
    val emVideo = modo.gravaVideo
    val emGravacao = modo.ehGravacao
    var mostrarMais by remember { mutableStateOf(false) }
    // Timelapse
    var gravandoTl by remember { mutableStateOf(false) }
    var quadrosTl by remember { mutableIntStateOf(0) }
    var inicioTl by remember { mutableLongStateOf(0L) }
    var agoraTl by remember { mutableLongStateOf(0L) }
    // Vídeo pro
    var proAuto by remember { mutableStateOf(true) }
    var proIsoIdx by remember { mutableIntStateOf(3) }
    var proTempoIdx by remember { mutableIntStateOf(5) }
    var proBalanco by remember { mutableIntStateOf(BALANCOS_VIDEO.first().first) }
    var proFocoAuto by remember { mutableStateOf(true) }
    var proFoco by remember { mutableFloatStateOf(0f) }
    var focoMax by remember { mutableFloatStateOf(0f) }
    var estiloVideo by remember { mutableStateOf(Modo.DIA) }
    var qualidadesVideo by remember { mutableStateOf(listOf(QualidadeVideo.FHD_30)) }
    var gravando by remember { mutableStateOf(false) }
    var pausado by remember { mutableStateOf(false) }
    var tempoGravacaoNs by remember { mutableLongStateOf(0L) }
    var nivelAudio by remember { mutableFloatStateOf(0f) }
    var travado by remember { mutableStateOf(false) }
    var lanterna by remember { mutableStateOf(false) }
    var infoVideo by remember { mutableStateOf("") }
    var alertaCalor by remember { mutableStateOf(false) }
    var temMic by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val pedirMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { temMic = it }
    // Quanto girar a contagem e os avisos para ficarem de pé com o celular deitado.
    var giroAlvo by remember { mutableFloatStateOf(0f) }
    val giro by animateFloatAsState(giroAlvo, label = "giro")
    var novaVersao by remember { mutableStateOf<VersaoNova?>(null) }
    var mostrarAtualizacao by remember { mutableStateOf(false) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var processando by remember { mutableIntStateOf(0) }
    // Modo seguro: se o app fechou com erro da última vez, abre sem extensões da Samsung e sem análise.
    val modoSeguro = remember { Registro.travouNaUltimaVez(ctx) }
    val tempos = remember { LongArray(3) } // 0 foco manual · 1 foco no rosto · 2 disparo automático

    var limites by remember { mutableStateOf(ISOS to VELOCIDADES_NS) }
    var isoIdx by remember { mutableIntStateOf(4) }
    var tempoIdx by remember { mutableIntStateOf(4) }

    val leitura by cena.leitura.collectAsState()
    val pessoas by cena.pessoas.collectAsState()

    fun mudar(nova: Opcoes) {
        opcoes = nova
        nova.salvar(ctx)
    }

    suspend fun carregarMiniatura(uri: Uri?) {
        miniatura = uri?.let {
            withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.loadThumbnail(it, Size(160, 160), null).asImageBitmap() }.getOrNull()
            }
        }
    }

    // HDR automático: só quando a cena tem luz forte e sombra ao mesmo tempo.
    val usarHdr = opcoes.hdr && !frontal &&
        (modo == Modo.DIA || modo == Modo.PRAIA || modo == Modo.SOL) &&
        (leitura.estourado > 0.02f || leitura.escuro > 0.12f)

    fun alternarGravacao() {
        if (gravando) {
            motor.parar()
            return
        }
        if (religando || !pronto) return
        val modoGravado = modo
        val ok = motor.gravar(ctx, comAudio = temMic && modoGravado != Modo.LENTA, rotacao = motor.captura.targetRotation) { ev ->
            when (ev) {
                is VideoRecordEvent.Start -> {
                    gravando = true
                    pausado = false
                    tempoGravacaoNs = 0L
                }
                is VideoRecordEvent.Pause -> pausado = true
                is VideoRecordEvent.Resume -> pausado = false
                is VideoRecordEvent.Status -> {
                    tempoGravacaoNs = ev.recordingStats.recordedDurationNanos
                    nivelAudio = ev.recordingStats.audioStats.audioAmplitude.toFloat()
                }
                is VideoRecordEvent.Finalize -> {
                    gravando = false
                    pausado = false
                    nivelAudio = 0f
                    if (ev.hasError()) Registro.anotar("Vídeo terminou com aviso ${ev.error}: ${ev.cause?.message}")
                    val uri = ev.outputResults.outputUri
                    if (uri != Uri.EMPTY && modoGravado == Modo.LENTA) {
                        // Estica o vídeo de 60 fps para tocar 2× mais devagar.
                        status = "Preparando a câmera lenta…"
                        escopo.launch {
                            val lenta = withContext(Dispatchers.IO) { CameraLenta.converter(ctx, uri, 2) }
                            status = null
                            if (lenta != null) {
                                withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.delete(uri, null, null) } }
                                ultima = lenta
                                carregarMiniatura(lenta)
                            } else {
                                ultima = uri
                                carregarMiniatura(uri)
                                aviso = "Não deu para converter · o vídeo normal foi salvo"
                            }
                        }
                    } else if (uri != Uri.EMPTY) {
                        ultima = uri
                        escopo.launch { carregarMiniatura(uri) }
                    } else {
                        aviso = "O vídeo não foi salvo"
                    }
                }
                else -> Unit
            }
        }
        if (!ok) aviso = "Não foi possível começar a gravar"
    }

    fun alternarTimelapse() {
        if (gravandoTl) {
            gravandoTl = false // o laço abaixo termina e fecha o vídeo
            return
        }
        if (religando || !pronto) return
        gravandoTl = true
        quadrosTl = 0
        inicioTl = System.currentTimeMillis()
        escopo.launch {
            var gravador: GravadorTimelapse? = null
            try {
                while (gravandoTl) {
                    val t0 = System.currentTimeMillis()
                    val foto = runCatching { motor.fotoParaTimelapse() }.getOrNull()
                    if (foto != null) {
                        withContext(Dispatchers.Default) {
                            if (gravador == null) gravador = GravadorTimelapse.criar(ctx, foto)
                            gravador?.adicionar(foto)
                            foto.recycle()
                        }
                        quadrosTl = gravador?.quadros ?: 0
                    }
                    val resto = opcoes.timelapseMs - (System.currentTimeMillis() - t0)
                    var espera = 0L
                    while (gravandoTl && espera < resto) {
                        delay(100)
                        espera += 100
                        agoraTl = System.currentTimeMillis()
                    }
                }
            } finally {
                val uri = withContext(Dispatchers.Default) { gravador?.finalizar() }
                gravandoTl = false
                if (uri != null) {
                    ultima = uri
                    carregarMiniatura(uri)
                } else if (gravador != null) {
                    aviso = "O timelapse não foi salvo"
                }
            }
        }
    }

    fun disparar(segundos: Int = opcoes.timer) {
        if (modo.gravaVideo) {
            alternarGravacao()
            return
        }
        if (modo == Modo.TIMELAPSE) {
            alternarTimelapse()
            return
        }
        if (ocupado || !pronto) return
        ocupado = true
        escopo.launch {
            try {
                for (s in segundos downTo 1) {
                    contagem = s
                    delay(1000)
                }
                contagem = null

                // Disparo inteligente: espera a mão firmar.
                val limite = if (modo == Modo.NOITE) 2500 else 1200
                var esperado = 0
                if (sensores.tremor > 0.12f) status = "Segure firme…"
                while (sensores.tremor > 0.12f && esperado < limite) {
                    delay(50)
                    esperado += 50
                }

                clarao = true
                var uri: Uri? = null
                var trioHdr: TrioHdr? = null
                if (usarHdr) {
                    status = "HDR · segure firme"
                    trioHdr = motor.capturarTrioHdr()
                }
                if (trioHdr == null) {
                    status = if (modo == Modo.NOITE || motor.extensaoAtiva) "Capturando…" else null
                    uri = motor.fotografar()
                }
                status = null

                val estiloFx = fx
                val intensidadeFx = fxIntensidade
                val dataFx = fxData
                val trio = trioHdr
                if (trio != null || (uri != null && estiloFx != Estilo.NENHUM)) {
                    // A câmera fica livre na hora; HDR e efeito terminam em segundo plano
                    // (anel girando na miniatura). Se algo falhar, a foto original continua salva.
                    val base = uri
                    if (base != null) {
                        ultima = base
                        carregarMiniatura(base)
                    }
                    processando++
                    Tarefas.executar("foto") {
                        var r: Uri? = base
                        try {
                            if (trio != null) {
                                r = Registro.medir("HDR") {
                                    val final = Hdr.fundir(trio.escura, trio.media, trio.clara)
                                    trio.escura.recycle()
                                    trio.clara.recycle()
                                    if (final !== trio.media) trio.media.recycle()
                                    Fotos.salvarJpeg(ctx, final, "IMG_", trio.dados).also { final.recycle() }
                                }
                            }
                            val atual = r
                            if (atual != null && estiloFx != Estilo.NENHUM) {
                                r = Registro.medir("FX ${estiloFx.rotulo}") {
                                    reacenderArquivo(ctx, atual, estiloFx, intensidadeFx, dataFx, substituir = true)
                                } ?: atual
                            }
                        } finally {
                            val pronto = r
                            withContext(Dispatchers.Main) {
                                processando--
                                if (pronto != null) {
                                    ultima = pronto
                                    carregarMiniatura(pronto)
                                } else {
                                    aviso = "Não foi possível salvar"
                                }
                            }
                        }
                    }
                } else if (uri != null) {
                    ultima = uri
                    carregarMiniatura(uri)
                } else {
                    status = "Não foi possível salvar"
                    delay(1500)
                    status = null
                }
            } finally {
                ocupado = false
                contagem = null
            }
        }
    }
    val dispararAtual by rememberUpdatedState(newValue = { s: Int? -> if (s == null) disparar() else disparar(s) })

    // Liga o motor da câmera e busca a última foto.
    LaunchedEffect(Unit) {
        motor.iniciar()
        motor.preview.setSurfaceProvider(visor.surfaceProvider)
        pronto = true
        ultima = withContext(Dispatchers.IO) { Fotos.listar(ctx).firstOrNull() }
        carregarMiniatura(ultima)
    }
    DisposableEffect(Unit) {
        onDispose {
            motor.encerrar()
            cena.encerrar()
        }
    }

    // Religa quando troca de lente ou de extensão (Noite/Retrato), com vigia:
    // se a imagem não aparecer em 2,5 s, religa num modo mais simples em vez de ficar preto.
    val gestosLigados = (opcoes.palma || opcoes.sorriso) && !modoSeguro
    LaunchedEffect(pronto, modo.extensao, frontal, gestosLigados, emVideo, if (emVideo) modo.name + opcoes.videoQualidade else "") {
        if (!pronto) return@LaunchedEffect
        religando = true
        status = null
        try {
          if (emVideo) {
            qualidadesVideo = motor.qualidadesSuportadas(frontal)
            val q = if (modo == Modo.LENTA) {
                qualidadesVideo.firstOrNull { it == QualidadeVideo.FHD_60 }
                    ?: qualidadesVideo.first().also { aviso = "Este aparelho não grava em 60 fps · a câmera lenta fica menos suave" }
            } else {
                qualidadesVideo.firstOrNull { it.name == opcoes.videoQualidade } ?: qualidadesVideo.first()
            }
            motor.vincularVideo(dono, frontal, q)
            if (modo == Modo.VIDEO_PRO) {
                focoMax = motor.focoMaisProximo()
                limites = motor.limitesManuais()
            } else {
                motor.aplicarModo(estiloVideo, emVideo = true)
            }
            travado = false
            if (!esperarImagem(visor, motor, 3000)) {
                status = "Câmera sem imagem (código ${motor.ultimoErro ?: 0}) · troque de modo"
            }
            faixaZoom = motor.faixaZoom()
            zoom = 1f
          } else {
            // Com palma/sorriso ligados, só usa o modo da Samsung se ele permitir a análise ao mesmo tempo;
            // senão usa o modo do próprio Foco, para os gestos funcionarem em todos os modos.
            val extensaoBloqueiaGestos = gestosLigados && modo.extensao != null &&
                !motor.extensaoPermiteAnalise(modo, frontal)
            if (extensaoBloqueiaGestos) {
                aviso = "Gestos ligados · usando ${modo.nome} do Foco"
                Registro.anotar("Extensão ${modo.nome} sem análise: usando o modo do Foco por causa dos gestos")
            }
            val tentativas = buildList {
                if (!modoSeguro) {
                    if (!extensaoBloqueiaGestos) add(true to true) // extensão da Samsung + análise
                    add(false to true)                             // sem extensão
                }
                add(false to false)                                // o mais simples possível
            }
            var ok = false
            for ((i, t) in tentativas.withIndex()) {
                motor.vincular(dono, modo, frontal, cena, usarExtensao = t.first, usarAnalise = t.second)
                motor.captura.flashMode = flash
                motor.aplicarModo(modo)
                ok = esperarImagem(visor, motor, 2500)
                if (ok) {
                    if (i > 0) {
                        Registro.anotar("Recuperado na tentativa ${i + 1} (${modo.nome})")
                        aviso = if (!t.first && modo.extensao != null && !extensaoBloqueiaGestos) {
                            "${modo.nome.replaceFirstChar { it.uppercase() }} da Samsung indisponível · usando o do Foco"
                        } else {
                            "Câmera religada"
                        }
                    }
                    break
                }
                Registro.anotar("Sem imagem: modo=${modo.nome} extensão=${t.first} análise=${t.second} erro=${motor.ultimoErro}")
            }
            if (!ok) status = "Câmera sem imagem (código ${motor.ultimoErro ?: 0}) · troque de modo"
            faixaZoom = motor.faixaZoom()
            zoom = 1f
            limites = motor.limitesManuais()
            isoIdx = isoIdx.coerceIn(0, limites.first.lastIndex)
            tempoIdx = tempoIdx.coerceIn(0, limites.second.lastIndex)
            resolucaoReal = motor.resolucaoFoto()?.let { "%.0f MP".format(it.width * it.height / 1_000_000f) }
          }
        } finally {
            religando = false
        }
    }
    LaunchedEffect(pronto, modo, frontal) {
        if (!pronto) return@LaunchedEffect
        if (modo != Modo.VIDEO) motor.aplicarModo(modo)
        dicaModo = modo.dica
        delay(3000)
        dicaModo = null
    }
    LaunchedEffect(Unit) {
        if (modoSeguro) {
            cena.rostosAtivos = false
            aviso = "Modo seguro · o app fechou com erro da última vez"
        }
    }
    // Procura versão nova do Foco uma vez ao abrir (não atrapalha a câmera).
    LaunchedEffect(Unit) {
        delay(2000)
        novaVersao = Atualizador.verificar()
    }
    LaunchedEffect(aviso) { if (aviso != null) { delay(3500); aviso = null } }
    LaunchedEffect(pronto, modo, isoIdx, tempoIdx) {
        if (pronto && modo == Modo.PRO) motor.aplicarManual(limites.first[isoIdx], limites.second[tempoIdx])
    }
    LaunchedEffect(zoom) { motor.zoom(zoom) }
    LaunchedEffect(flash) { motor.captura.flashMode = flash }
    LaunchedEffect(estiloVideo) { if (emVideo && modo != Modo.VIDEO_PRO && !travado) motor.aplicarModo(estiloVideo, emVideo = true) }
    LaunchedEffect(lanterna, emGravacao) { motor.lanterna(lanterna && emGravacao) }
    LaunchedEffect(gravando, gravandoTl) { visor.keepScreenOn = gravando || gravandoTl }
    // Vídeo pro: aplica os ajustes manuais sempre que mudam.
    LaunchedEffect(modo, religando, proAuto, proIsoIdx, proTempoIdx, proBalanco, proFocoAuto, proFoco) {
        if (modo != Modo.VIDEO_PRO || religando) return@LaunchedEffect
        val q = qualidadesVideo.firstOrNull { it.name == opcoes.videoQualidade } ?: qualidadesVideo.first()
        val temposVideo = limites.second.filter { it <= 1_000_000_000L / q.fps }.ifEmpty { limites.second }
        motor.aplicarVideoPro(
            iso = if (proAuto) null else limites.first[proIsoIdx.coerceIn(0, limites.first.lastIndex)],
            tempoNs = if (proAuto) null else temposVideo[proTempoIdx.coerceIn(0, temposVideo.lastIndex)],
            balanco = proBalanco,
            focoDioptria = if (proFocoAuto) null else proFoco,
        )
    }
    LaunchedEffect(emVideo) {
        if (emVideo && !temMic) pedirMic.launch(Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(emGravacao) { if (!emGravacao) lanterna = false }
    // Tempo livre, bateria, microfone e calor (atualiza a cada 10 s no modo vídeo).
    LaunchedEffect(emVideo, opcoes.videoQualidade) {
        while (emVideo) {
            val q = QualidadeVideo.entries.firstOrNull { it.name == opcoes.videoQualidade } ?: QualidadeVideo.FHD_30
            infoVideo = infoGravacao(ctx, q, temMic)
            alertaCalor = calorAlto(ctx)
            delay(10_000)
        }
    }
    LaunchedEffect(pontoFoco) { if (pontoFoco != null) { delay(1200); pontoFoco = null } }
    LaunchedEffect(clarao) { if (clarao) { delay(120); clarao = false } }
    LaunchedEffect(opcoes.palma, opcoes.sorriso) {
        cena.palmaAtiva = opcoes.palma && !modoSeguro
        cena.sorrisoAtivo = opcoes.sorriso && !modoSeguro
    }

    // S Pen, volume e controles Bluetooth.
    DisposableEffect(opcoes.teclas) {
        Teclas.ativo = opcoes.teclas
        onDispose { Teclas.ativo = false }
    }
    LaunchedEffect(Unit) { Teclas.disparos.collect { dispararAtual(null) } }

    // Rosto em primeiro lugar: mede foco, luz e cor no maior rosto.
    LaunchedEffect(pessoas.rosto) {
        val r = pessoas.rosto ?: return@LaunchedEffect
        val agora = System.currentTimeMillis()
        if (modo != Modo.PRO && agora - tempos[0] > 4000 && agora - tempos[1] > 1500) {
            tempos[1] = agora
            motor.focarRosto(r)
        }
    }
    // Disparo por gestos.
    LaunchedEffect(pessoas.palma) {
        val agora = System.currentTimeMillis()
        if (!emVideo && opcoes.palma && pessoas.palma && !ocupado && agora - tempos[2] > 4000) {
            tempos[2] = agora
            dispararAtual(3)
        }
    }
    LaunchedEffect(pessoas.sorrindo) {
        val agora = System.currentTimeMillis()
        if (!emVideo && opcoes.sorriso && pessoas.sorrindo && !ocupado && agora - tempos[2] > 4000) {
            tempos[2] = agora
            dispararAtual(0)
        }
    }

    // Gira a foto conforme o celular (retrato/paisagem).
    DisposableEffect(Unit) {
        val ouvinte = object : OrientationEventListener(ctx) {
            override fun onOrientationChanged(graus: Int) {
                if (graus == ORIENTATION_UNKNOWN) return
                val rotacao = when (graus) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                // Foto e análise (rosto/mão) acompanham o giro: assim o rosto chega "de pé" ao detector.
                motor.captura.targetRotation = rotacao
                motor.analise.targetRotation = rotacao
                giroAlvo = when (rotacao) {
                    Surface.ROTATION_270 -> -90f
                    Surface.ROTATION_180 -> 180f
                    Surface.ROTATION_90 -> 90f
                    else -> 0f
                }
            }
        }
        ouvinte.enable()
        onDispose { ouvinte.disable() }
    }

    val corPonto = when {
        sensores.tremor > 0.5f -> VERMELHO
        sensores.tremor > 0.15f || (!sensores.deitado && abs(sensores.desvio) > 3f) -> AMBAR
        else -> VERDE
    }
    val sugestao = remember(leitura, modo) { sugerir(leitura, modo) }
    val avisoPessoas = when {
        pessoas.palma && opcoes.palma -> "Mão detectada"
        pessoas.piscou -> "Alguém piscou"
        else -> null
    }

    Box(Modifier.fillMaxSize()) {
        // Cor do efeito ao vivo no visor (a luz no rosto entra depois do clique).
        val matrizFx = if (emGravacao) null else Reacender.matrizPrevia(fx)
        AndroidView(
            factory = { visor },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                renderEffect = if (matrizFx != null && android.os.Build.VERSION.SDK_INT >= 31) {
                    android.graphics.RenderEffect.createColorFilterEffect(
                        android.graphics.ColorMatrixColorFilter(matrizFx),
                    ).asComposeRenderEffect()
                } else null
            },
        )

        // Toque para focar, pinça para zoom.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { p ->
                        motor.focar(visor, p.x, p.y)
                        tempos[0] = System.currentTimeMillis()
                        pontoFoco = p
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, z, _ ->
                        if (z != 1f) zoom = (zoom * z).coerceIn(faixaZoom)
                    }
                },
        )

        if (emGravacao && opcoes.guiasRedes) GuiasRedes()

        if (opcoes.grade) {
            Canvas(Modifier.fillMaxSize()) {
                val cor = Color.White.copy(alpha = 0.35f)
                for (i in 1..2) {
                    val x = size.width * i / 3f
                    val y = size.height * i / 3f
                    drawLine(cor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    drawLine(cor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                }
            }
        }

        if (!sensores.deitado) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .width(56.dp)
                    .height(1.5.dp)
                    .rotate(sensores.desvio)
                    .background(if (abs(sensores.desvio) < 1f) VERDE else Color.White.copy(alpha = 0.9f)),
            )
        }

        pontoFoco?.let { p ->
            val meio = with(densidade) { 32.dp.toPx() }
            Box(
                Modifier
                    .offset { IntOffset((p.x - meio).roundToInt(), (p.y - meio).roundToInt()) }
                    .size(64.dp)
                    .border(1.dp, Color.White, CircleShape),
            )
        }

        contagem?.let {
            Text(
                "$it",
                color = Color.White,
                fontSize = 96.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.Center).padding(bottom = 80.dp).rotate(giro),
            )
        }

        // Barra superior: flash · semáforo (+HDR) · configurações.
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (emGravacao) {
                    IconButton(onClick = { lanterna = !lanterna }) {
                        Icon(
                            if (lanterna) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff,
                            contentDescription = "Lanterna",
                            tint = Color.White,
                        )
                    }
                } else IconButton(onClick = {
                    flash = when (flash) {
                        ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                        ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                        else -> ImageCapture.FLASH_MODE_OFF
                    }
                }) {
                    val icone = when (flash) {
                        ImageCapture.FLASH_MODE_AUTO -> Icons.Outlined.FlashAuto
                        ImageCapture.FLASH_MODE_ON -> Icons.Outlined.FlashOn
                        else -> Icons.Outlined.FlashOff
                    }
                    Icon(icone, contentDescription = "Flash", tint = Color.White)
                }
                if (emGravacao) {
                    if (gravando) {
                        TempoGravacao(tempoGravacaoNs, pausado, nivelAudio, temMic && modo != Modo.LENTA)
                    } else if (gravandoTl) {
                        val seg = ((agoraTl - inicioTl).coerceAtLeast(0) / 1000)
                        val video = quadrosTl / GravadorTimelapse.FPS.toFloat()
                        PilulaInfo("● %02d:%02d · vídeo %.1f s".format(seg / 60, seg % 60, video).replace('.', ','))
                    } else if (modo == Modo.LENTA) {
                        PilulaInfo("Lenta 2× · 60 fps")
                    } else if (modo == Modo.TIMELAPSE) {
                        PilulaInfo("Timelapse · 30 fps")
                    } else {
                        val q = qualidadesVideo.firstOrNull { it.name == opcoes.videoQualidade } ?: qualidadesVideo.first()
                        Text(
                            q.rotulo,
                            color = Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(PILULA)
                                .clickable(enabled = !religando) {
                                    val i = qualidadesVideo.indexOf(q)
                                    mudar(opcoes.copy(videoQualidade = qualidadesVideo[(i + 1) % qualidadesVideo.size].name))
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                } else {
                    // Um só indicador no topo: luz da cena + o que está ligado (HDR · efeito · timer).
                    val partes = buildList {
                        if (usarHdr) add("HDR")
                        if (fx != Estilo.NENHUM) add(fx.rotulo)
                        if (opcoes.timer > 0) add("${opcoes.timer} s")
                    }
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(PILULA)
                            .clickable { mostrarFx = !mostrarFx }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(corPonto))
                        if (partes.isNotEmpty()) {
                            Text(
                                partes.joinToString("  ·  "),
                                color = Color.White,
                                fontSize = Tema.rotulo,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
                IconButton(enabled = !gravando, onClick = { mostrarOpcoes = true }) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Configurações", tint = Color.White)
                }
            }
            if (modo == Modo.TIMELAPSE && !gravandoTl) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(500L to "0,5 s", 1000L to "1 s", 2000L to "2 s", 5000L to "5 s").forEach { (ms, rot) ->
                        Chip("1 foto a cada $rot".takeIf { ms == opcoes.timelapseMs } ?: rot, selecionado = ms == opcoes.timelapseMs) {
                            mudar(opcoes.copy(timelapseMs = ms))
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            if (emVideo && modo != Modo.VIDEO_PRO) {
                // Estilo de luz + trava de exposição/foco/cor.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!gravando) {
                        ESTILOS_VIDEO.forEach { (m, rotulo) ->
                            Chip(rotulo, selecionado = m == estiloVideo) { estiloVideo = m; travado = false }
                        }
                    }
                    Chip(if (travado) "travado" else "travar", selecionado = travado) {
                        if (travado) {
                            motor.destravarVideo(estiloVideo)
                            travado = false
                        } else {
                            val q = qualidadesVideo.firstOrNull { it.name == opcoes.videoQualidade } ?: qualidadesVideo.first()
                            motor.travarVideo(estiloVideo, opcoes.cinema180, q.fps, visor)
                            travado = true
                            aviso = if (opcoes.cinema180) {
                                "Cinema 180° · ${rotuloVelocidade(1_000_000_000L / (2L * q.fps))} · foco e cor travados"
                            } else {
                                "Exposição, foco e cor travados"
                            }
                        }
                    }
                }
            }
            if (emVideo && !gravando && infoVideo.isNotEmpty()) {
                Text(infoVideo, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(4.dp))
            }
            val texto = status ?: (if (alertaCalor && emGravacao) "Celular quente · grave em 1080 ou faça uma pausa" else null)
                ?: aviso ?: dicaModo ?: (if (emGravacao) null else avisoPessoas) ?: (if (emGravacao) null else sugestao?.texto)
            AnimatedVisibility(visible = texto != null, enter = fadeIn(), exit = fadeOut()) {
                Text(
                    texto.orEmpty(),
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .rotate(giro)
                        .clip(RoundedCornerShape(50))
                        .background(PILULA)
                        .clickable(enabled = status == null && aviso == null && dicaModo == null && avisoPessoas == null && sugestao?.modo != null) {
                            sugestao?.modo?.let { modo = it }
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }

        novaVersao?.let { v ->
            Text(
                "Foco ${v.nome} disponível · toque",
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 92.dp)
                    .clip(RoundedCornerShape(50))
                    .background(PILULA)
                    .clickable { mostrarAtualizacao = true }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }

        // Parte de baixo: painéis Pro · cápsula de zoom · disparo · bandeja de modos.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (modo == Modo.PRO) {
                PainelPro(
                    isos = limites.first, isoIdx = isoIdx, aoIso = { isoIdx = it },
                    tempos = limites.second, tempoIdx = tempoIdx, aoTempo = { tempoIdx = it },
                )
                Spacer(Modifier.height(10.dp))
            }
            if (modo == Modo.VIDEO_PRO) {
                val q = qualidadesVideo.firstOrNull { it.name == opcoes.videoQualidade } ?: qualidadesVideo.first()
                val temposVideo = limites.second.filter { it <= 1_000_000_000L / q.fps }.ifEmpty { limites.second }
                PainelVideoPro(
                    auto = proAuto, aoAuto = { proAuto = it },
                    isos = limites.first, isoIdx = proIsoIdx, aoIso = { proIsoIdx = it },
                    tempos = temposVideo, tempoIdx = proTempoIdx.coerceIn(0, temposVideo.lastIndex), aoTempo = { proTempoIdx = it },
                    balanco = proBalanco, aoBalanco = { proBalanco = it },
                    focoAuto = proFocoAuto, aoFocoAuto = { proFocoAuto = it },
                    foco = proFoco, focoMax = focoMax, aoFoco = { proFoco = it },
                )
                Spacer(Modifier.height(10.dp))
            }

            CapsulaZoom(zoom = zoom, faixa = faixaZoom, aoEscolher = { zoom = it })
            Spacer(Modifier.height(18.dp))

            val gravandoAlgo = gravando || gravandoTl
            if (mostrarFx && !emGravacao && !gravandoAlgo) {
                FitaFx(
                    miniatura = miniatura,
                    estilo = fx,
                    intensidade = fxIntensidade,
                    comData = fxData,
                    aoEstilo = { fx = it },
                    aoIntensidade = { fxIntensidade = it },
                    aoData = { fxData = it },
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 30.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Esquerda: miniatura (ou pausar, gravando vídeo).
                if (gravando) {
                    BotaoRedondo(if (pausado) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, if (pausado) "Continuar" else "Pausar") {
                        if (pausado) motor.retomar() else motor.pausar()
                    }
                } else if (gravandoTl) {
                    Spacer(Modifier.size(48.dp))
                } else {
                    // Mesma largura do lado direito (FX + trocar), para o disparo ficar no centro.
                    Row(Modifier.width(if (emGravacao) 48.dp else 102.dp)) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                            .clickable { abrirGaleria(ultima) },
                    ) {
                        miniatura?.let {
                            Image(it, contentDescription = "Última foto", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        if (processando > 0) {
                            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                            CircularProgressIndicator(
                                Modifier.fillMaxSize().padding(4.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                    }
                }

                // Centro: disparo grande.
                val escala by animateFloatAsState(if (ocupado) 0.85f else 1f, label = "disparo")
                Box(
                    Modifier.size(80.dp).clip(CircleShape).clickable { disparar() },
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        gravandoAlgo -> {
                            Box(Modifier.fillMaxSize().border(3.dp, Color.White, CircleShape))
                            Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(VERMELHO))
                        }
                        emGravacao -> {
                            Box(Modifier.fillMaxSize().border(3.dp, Color.White, CircleShape))
                            Box(Modifier.size(66.dp).scale(escala).clip(CircleShape).background(VERMELHO))
                        }
                        else -> Box(Modifier.size(76.dp).scale(escala).clip(CircleShape).background(Color(0xFFFAFAF8)))
                    }
                }

                // Direita: girar câmera (ou foto durante o vídeo).
                if (gravando && motor.fotoNoVideo) {
                    BotaoRedondo(Icons.Outlined.PhotoCamera, "Foto durante o vídeo") {
                        escopo.launch { if (motor.fotografar() != null) aviso = "Foto salva" }
                    }
                } else if (gravandoAlgo) {
                    Spacer(Modifier.size(48.dp))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!emGravacao) {
                            // FX ao lado do disparador: abre e fecha a fita de efeitos.
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(if (mostrarFx) Color.White else Tema.superficie2)
                                    .clickable { mostrarFx = !mostrarFx },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "FX",
                                    color = when {
                                        mostrarFx -> Color.Black
                                        fx != Estilo.NENHUM -> Tema.destaque
                                        else -> Color.White
                                    },
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                        }
                        BotaoRedondo(Icons.Outlined.Autorenew, "Trocar câmera") { if (!religando) frontal = !frontal }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            if (!gravandoAlgo) {
                BandejaModos(
                    modo = modo,
                    habilitada = !religando,
                    aoEscolher = { modo = it },
                    aoAbrirMais = { mostrarMais = true },
                )
            } else {
                Spacer(Modifier.height(34.dp))
            }
        }

        if (clarao) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
    }

    val versaoParaInstalar = novaVersao
    if (mostrarAtualizacao && versaoParaInstalar != null) {
        FolhaAtualizacao(versao = versaoParaInstalar, fechar = { mostrarAtualizacao = false })
    }

    if (mostrarMais) {
        FolhaMais(modoAtual = modo, aoEscolher = { modo = it; mostrarMais = false }, fechar = { mostrarMais = false })
    }

    if (mostrarOpcoes) {
        FolhaOpcoes(
            opcoes = opcoes,
            resolucaoReal = resolucaoReal,
            mudar = { mudar(it) },
            enviarRelatorio = { Registro.enviar(ctx) },
            procurarAtualizacao = {
                escopo.launch {
                    val v = Atualizador.verificar()
                    if (v != null) {
                        novaVersao = v
                        mostrarOpcoes = false
                        mostrarAtualizacao = true
                    } else {
                        Toast.makeText(ctx, "Você já está na versão mais recente", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            fechar = { mostrarOpcoes = false },
        )
    }
}

@Composable
private fun PainelPro(
    isos: List<Int>, isoIdx: Int, aoIso: (Int) -> Unit,
    tempos: List<Long>, tempoIdx: Int, aoTempo: (Int) -> Unit,
) {
    val cores = SliderDefaults.colors(
        thumbColor = Color.White,
        activeTrackColor = Color.White,
        inactiveTrackColor = Color.White.copy(alpha = 0.25f),
        activeTickColor = Color.Transparent,
        inactiveTickColor = Color.Transparent,
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 36.dp)) {
        LinhaPro("ISO ${isos[isoIdx]}", isoIdx, isos.lastIndex, aoIso, cores)
        LinhaPro(rotuloVelocidade(tempos[tempoIdx]), tempoIdx, tempos.lastIndex, aoTempo, cores)
    }
}

@Composable
private fun LinhaPro(rotulo: String, valor: Int, maximo: Int, aoMudar: (Int) -> Unit, cores: SliderColors) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(rotulo, color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(72.dp))
        Slider(
            value = valor.toFloat(),
            onValueChange = { aoMudar(it.roundToInt()) },
            valueRange = 0f..maximo.coerceAtLeast(1).toFloat(),
            steps = (maximo - 1).coerceAtLeast(0),
            colors = cores,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Espera o visor realmente mostrar imagem com a câmera aberta (até [limiteMs]). */
private suspend fun esperarImagem(visor: PreviewView, motor: MotorCamera, limiteMs: Long): Boolean {
    delay(400) // dá tempo de o estado antigo ("transmitindo") ser trocado após religar
    fun pronta() = visor.previewStreamState.value == PreviewView.StreamState.STREAMING &&
        motor.camera?.cameraInfo?.cameraState?.value?.type == CameraState.Type.OPEN
    var esperado = 400L
    while (esperado < limiteMs) {
        if (pronta()) return true
        delay(100)
        esperado += 100
    }
    return pronta()
}

// ---------------------------------------------------------------- Vídeo: peças da tela

@Composable
private fun Chip(texto: String, selecionado: Boolean, aoTocar: () -> Unit) {
    Text(
        texto,
        color = if (selecionado) Color(0xFF2C2C2A) else Color.White,
        fontSize = 12.sp,
        fontWeight = if (selecionado) FontWeight.Medium else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selecionado) Color.White.copy(alpha = 0.92f) else PILULA)
            .clickable(onClick = aoTocar)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun BotaoRedondo(icone: androidx.compose.ui.graphics.vector.ImageVector, descricao: String, aoTocar: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(PILULA).clickable(onClick = aoTocar),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icone, contentDescription = descricao, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

/** Tempo de gravação com ponto vermelho e medidor do áudio. */
@Composable
private fun TempoGravacao(ns: Long, pausado: Boolean, nivel: Float, comAudio: Boolean) {
    val s = ns / 1_000_000_000L
    val texto = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (pausado) AMBAR else VERMELHO))
            Spacer(Modifier.width(6.dp))
            Text(if (pausado) "$texto · pausado" else texto, color = Color.White, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        }
        if (comAudio) {
            // Medidor do áudio: verde ok, âmbar alto, vermelho estourando.
            val n = nivel.coerceIn(0f, 1f)
            Box(Modifier.padding(top = 4.dp).width(90.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.25f))) {
                Box(
                    Modifier.fillMaxHeight().fillMaxWidth(n).background(
                        when {
                            n > 0.9f -> VERMELHO
                            n > 0.7f -> AMBAR
                            else -> VERDE
                        },
                    ),
                )
            }
        }
    }
}

/** Moldura 9:16 com a área segura do Reels/TikTok (fora dela os botões do app cobrem o vídeo). */
@Composable
private fun GuiasRedes() {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = minOf(size.height, w * 16f / 9f)
        val top = (size.height - h) / 2f
        val sombra = Color.Black.copy(alpha = 0.28f)
        // Faixas que os apps cobrem: topo, rodapé (legenda/música) e lateral direita (curtir/comentar).
        drawRect(sombra, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(w, h * 0.12f))
        drawRect(sombra, topLeft = Offset(0f, top + h * 0.78f), size = androidx.compose.ui.geometry.Size(w, h * 0.22f))
        drawRect(sombra, topLeft = Offset(w * 0.85f, top + h * 0.40f), size = androidx.compose.ui.geometry.Size(w * 0.15f, h * 0.38f))
        drawRect(
            Color.White.copy(alpha = 0.6f),
            topLeft = Offset(w * 0.05f, top + h * 0.12f),
            size = androidx.compose.ui.geometry.Size(w * 0.80f, h * 0.66f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f),
        )
    }
}

/** "≈ 1h 20 livres · 80% · mic externo" */
private fun infoGravacao(ctx: android.content.Context, q: QualidadeVideo, comAudio: Boolean): String {
    val livres = runCatching { android.os.StatFs(android.os.Environment.getExternalStorageDirectory().path).availableBytes }.getOrDefault(0L)
    val minutos = (livres / (q.mbps * 125_000L).coerceAtLeast(1)) / 60
    val tempo = if (minutos >= 60) "≈ ${minutos / 60}h ${minutos % 60}min livres" else "≈ $minutos min livres"
    val bateria = runCatching {
        (ctx.getSystemService(android.content.Context.BATTERY_SERVICE) as android.os.BatteryManager)
            .getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }.getOrDefault(-1)
    val mic = if (!comAudio) "sem som" else {
        val externo = runCatching {
            (ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager)
                .getDevices(android.media.AudioManager.GET_DEVICES_INPUTS)
                .any {
                    it.type == android.media.AudioDeviceInfo.TYPE_USB_DEVICE ||
                        it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                        it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
                }
        }.getOrDefault(false)
        if (externo) "mic externo" else "mic do celular"
    }
    return listOfNotNull(tempo, if (bateria >= 0) "$bateria%" else null, mic).joinToString(" · ")
}

private fun calorAlto(ctx: android.content.Context): Boolean = runCatching {
    (ctx.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).currentThermalStatus >=
        android.os.PowerManager.THERMAL_STATUS_SEVERE
}.getOrDefault(false)
