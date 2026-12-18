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
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
    val emVideo = modo == Modo.VIDEO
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
        val ok = motor.gravar(ctx, comAudio = temMic, rotacao = motor.captura.targetRotation) { ev ->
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
                    if (uri != Uri.EMPTY) {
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

    fun disparar(segundos: Int = opcoes.timer) {
        if (modo == Modo.VIDEO) {
            alternarGravacao()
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
                if (usarHdr) {
                    status = "HDR · segure firme"
                    val trio = motor.capturarTrioHdr()
                    if (trio != null) {
                        status = "Juntando HDR…"
                        uri = withContext(Dispatchers.Default) {
                            val final = Hdr.fundir(trio.escura, trio.media, trio.clara)
                            trio.escura.recycle()
                            trio.clara.recycle()
                            if (final !== trio.media) trio.media.recycle()
                            Fotos.salvarJpeg(ctx, final, "FOCO_HDR_", trio.dados).also { final.recycle() }
                        }
                    }
                }
                if (uri == null) {
                    status = if (modo == Modo.NOITE || motor.extensaoAtiva) "Capturando…" else null
                    uri = motor.fotografar()
                }

                if (uri != null) {
                    ultima = uri
                    carregarMiniatura(uri)
                    status = null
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
    LaunchedEffect(pronto, modo.extensao, frontal, gestosLigados, emVideo, if (emVideo) opcoes.videoQualidade else "") {
        if (!pronto) return@LaunchedEffect
        religando = true
        status = null
        try {
          if (emVideo) {
            qualidadesVideo = motor.qualidadesSuportadas(frontal)
            val q = qualidadesVideo.firstOrNull { it.name == opcoes.videoQualidade } ?: qualidadesVideo.first()
            motor.vincularVideo(dono, frontal, q)
            motor.aplicarModo(estiloVideo, emVideo = true)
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
    LaunchedEffect(estiloVideo) { if (emVideo && !travado) motor.aplicarModo(estiloVideo, emVideo = true) }
    LaunchedEffect(lanterna, emVideo) { motor.lanterna(lanterna && emVideo) }
    LaunchedEffect(gravando) { visor.keepScreenOn = gravando }
    LaunchedEffect(emVideo) {
        if (emVideo && !temMic) pedirMic.launch(Manifest.permission.RECORD_AUDIO)
        if (!emVideo) lanterna = false
    }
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
        AndroidView(factory = { visor }, modifier = Modifier.fillMaxSize())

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

        if (emVideo && opcoes.guiasRedes) GuiasRedes()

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
                if (emVideo) {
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
                if (emVideo) {
                    if (gravando) {
                        TempoGravacao(tempoGravacaoNs, pausado, nivelAudio, temMic)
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
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(corPonto))
                    if (usarHdr) {
                        Text("HDR", color = Color.White, fontSize = 10.sp, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                IconButton(enabled = !gravando, onClick = { mostrarOpcoes = true }) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Configurações", tint = Color.White)
                }
            }
            if (emVideo) {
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
                if (!gravando && infoVideo.isNotEmpty()) {
                    Text(infoVideo, color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.height(4.dp))
            }
            val texto = status ?: (if (alertaCalor && emVideo) "Celular quente · grave em 1080 ou faça uma pausa" else null)
                ?: aviso ?: dicaModo ?: (if (emVideo) null else avisoPessoas) ?: (if (emVideo) null else sugestao?.texto)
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
                fontSize = 11.sp,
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

        // Parte de baixo: Pro · zoom · modos · disparo.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (modo == Modo.PRO) {
                PainelPro(
                    isos = limites.first, isoIdx = isoIdx, aoIso = { isoIdx = it },
                    tempos = limites.second, tempoIdx = tempoIdx, aoTempo = { tempoIdx = it },
                )
                Spacer(Modifier.height(12.dp))
            }

            BarraZoom(zoom = zoom, faixa = faixaZoom, aoEscolher = { zoom = it })
            Spacer(Modifier.height(14.dp))

            if (!gravando) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Modo.entries.forEach { m ->
                    Text(
                        m.nome,
                        color = Color.White.copy(alpha = if (m == modo) 1f else 0.65f),
                        fontWeight = if (m == modo) FontWeight.Medium else FontWeight.Normal,
                        fontSize = 13.sp,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.clickable(enabled = !religando) { modo = m }.padding(4.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))

            if (gravando) Row(
                Modifier.fillMaxWidth().padding(horizontal = 34.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotaoRedondo(if (pausado) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, if (pausado) "Continuar" else "Pausar") {
                    if (pausado) motor.retomar() else motor.pausar()
                }
                Box(
                    Modifier.size(72.dp).border(3.dp, Color.White, CircleShape).clip(CircleShape).clickable { alternarGravacao() },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(26.dp).clip(RoundedCornerShape(5.dp)).background(VERMELHO))
                }
                if (motor.fotoNoVideo) {
                    BotaoRedondo(Icons.Outlined.PhotoCamera, "Foto durante o vídeo") {
                        escopo.launch { if (motor.fotografar() != null) aviso = "Foto salva" }
                    }
                } else {
                    Spacer(Modifier.size(44.dp))
                }
            } else Row(
                Modifier.fillMaxWidth().padding(horizontal = 34.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape)
                        .clickable { abrirGaleria(ultima) },
                ) {
                    miniatura?.let {
                        Image(it, contentDescription = "Última foto", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }

                val escala by animateFloatAsState(if (ocupado) 0.82f else 1f, label = "disparo")
                Box(
                    Modifier
                        .size(72.dp)
                        .border(3.dp, Color.White, CircleShape)
                        .clip(CircleShape)
                        .clickable { disparar() },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(58.dp).scale(escala).clip(CircleShape).background(if (emVideo) VERMELHO else Color.White))
                }

                IconButton(enabled = !religando, onClick = { frontal = !frontal }) {
                    Icon(Icons.Outlined.Cameraswitch, contentDescription = "Trocar câmera", tint = Color.White)
                }
            }
        }

        if (clarao) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
    }

    val versaoParaInstalar = novaVersao
    if (mostrarAtualizacao && versaoParaInstalar != null) {
        FolhaAtualizacao(versao = versaoParaInstalar, fechar = { mostrarAtualizacao = false })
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
private fun BarraZoom(zoom: Float, faixa: ClosedFloatingPointRange<Float>, aoEscolher: (Float) -> Unit) {
    val opcoes = listOf(0.6f, 1f, 3f, 5f).filter { it >= faixa.start - 0.05f && it <= faixa.endInclusive + 0.05f }
    if (opcoes.size < 2) return
    val ativa = opcoes.minBy { abs(it - zoom) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        opcoes.forEach { v ->
            val selecionada = v == ativa
            val rotulo = if (selecionada && abs(zoom - v) > 0.05f) "%.1fx".format(zoom) else
                if (v < 1f) "0,6" else "${v.toInt()}x"
            Text(
                rotulo.replace('.', ','),
                color = if (selecionada) Color(0xFF2C2C2A) else Color.White,
                fontSize = 11.sp,
                fontWeight = if (selecionada) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selecionada) Color.White.copy(alpha = 0.92f) else PILULA)
                    .clickable { aoEscolher(v.coerceIn(faixa)) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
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
        Text(rotulo, color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(72.dp))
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
        fontSize = 11.sp,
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
        Modifier.size(44.dp).clip(CircleShape).background(PILULA).clickable(onClick = aoTocar),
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
