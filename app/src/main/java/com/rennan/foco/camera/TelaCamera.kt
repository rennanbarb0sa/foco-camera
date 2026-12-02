package com.rennan.foco.camera

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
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
import androidx.compose.material.icons.outlined.GridOff
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
    val cena = remember { AnalisadorCena() }
    val sensores = rememberSensores()
    val visor = remember {
        PreviewView(ctx).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    var pronto by remember { mutableStateOf(false) }
    var modo by remember { mutableStateOf(Modo.DIA) }
    var frontal by remember { mutableStateOf(false) }
    var flash by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var grade by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var faixaZoom by remember { mutableStateOf(1f..1f) }
    var dicaModo by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var ultima by remember { mutableStateOf<Uri?>(null) }
    var miniatura by remember { mutableStateOf<ImageBitmap?>(null) }
    var pontoFoco by remember { mutableStateOf<Offset?>(null) }
    var clarao by remember { mutableStateOf(false) }

    var limites by remember { mutableStateOf(ISOS to VELOCIDADES_NS) }
    var isoIdx by remember { mutableIntStateOf(4) }
    var tempoIdx by remember { mutableIntStateOf(4) }

    val leitura by cena.leitura.collectAsState()

    suspend fun carregarMiniatura(uri: Uri?) {
        miniatura = uri?.let {
            withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.loadThumbnail(it, Size(160, 160), null).asImageBitmap() }.getOrNull()
            }
        }
    }

    // Liga o motor da câmera e busca a última foto.
    LaunchedEffect(Unit) {
        motor.iniciar()
        motor.preview.setSurfaceProvider(visor.surfaceProvider)
        pronto = true
        ultima = withContext(Dispatchers.IO) { Fotos.listar(ctx).firstOrNull() }
        carregarMiniatura(ultima)
    }
    DisposableEffect(Unit) { onDispose { motor.encerrar() } }

    // Religa só quando troca de lente ou de extensão (Noite/Retrato).
    LaunchedEffect(pronto, modo.extensao, frontal) {
        if (!pronto) return@LaunchedEffect
        motor.vincular(dono, modo, frontal, cena)
        faixaZoom = motor.faixaZoom()
        zoom = 1f
        limites = motor.limitesManuais()
        isoIdx = isoIdx.coerceIn(0, limites.first.lastIndex)
        tempoIdx = tempoIdx.coerceIn(0, limites.second.lastIndex)
    }
    // Aplica os ajustes do modo e mostra a dica por 3 s.
    LaunchedEffect(pronto, modo, frontal) {
        if (!pronto) return@LaunchedEffect
        motor.aplicarModo(modo)
        dicaModo = modo.dica
        delay(3000)
        dicaModo = null
    }
    LaunchedEffect(pronto, modo, isoIdx, tempoIdx) {
        if (pronto && modo == Modo.PRO) {
            motor.aplicarManual(limites.first[isoIdx], limites.second[tempoIdx])
        }
    }
    LaunchedEffect(zoom) { motor.zoom(zoom) }
    LaunchedEffect(flash) { motor.captura.flashMode = flash }
    LaunchedEffect(pontoFoco) {
        if (pontoFoco != null) { delay(1200); pontoFoco = null }
    }
    LaunchedEffect(clarao) { if (clarao) { delay(120); clarao = false } }

    // Gira a foto conforme o celular (retrato/paisagem).
    DisposableEffect(Unit) {
        val ouvinte = object : OrientationEventListener(ctx) {
            override fun onOrientationChanged(graus: Int) {
                if (graus == ORIENTATION_UNKNOWN) return
                motor.captura.targetRotation = when (graus) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
            }
        }
        ouvinte.enable()
        onDispose { ouvinte.disable() }
    }

    // Semáforo: verde = firme e nivelado; âmbar = tremendo um pouco; vermelho = tremendo muito.
    val corPonto = when {
        sensores.tremor > 0.5f -> VERMELHO
        sensores.tremor > 0.15f || (!sensores.deitado && abs(sensores.desvio) > 3f) -> AMBAR
        else -> VERDE
    }
    val sugestao = remember(leitura, modo) { sugerir(leitura, modo) }

    fun disparar() {
        if (ocupado) return
        ocupado = true
        escopo.launch {
            // Disparo inteligente: espera a mão firmar (até 1,2 s; 2,5 s no modo noite).
            val limite = if (modo == Modo.NOITE) 2500 else 1200
            var esperado = 0
            if (sensores.tremor > 0.12f) status = "Segure firme…"
            while (sensores.tremor > 0.12f && esperado < limite) {
                delay(50)
                esperado += 50
            }
            status = if (modo == Modo.NOITE || motor.extensaoAtiva) "Capturando…" else null
            clarao = true
            motor.fotografar { uri ->
                ocupado = false
                status = null
                if (uri != null) {
                    ultima = uri
                    escopo.launch { carregarMiniatura(uri) }
                } else {
                    status = "Não foi possível salvar"
                }
            }
        }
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
                        pontoFoco = p
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, z, _ ->
                        if (z != 1f) zoom = (zoom * z).coerceIn(faixaZoom)
                    }
                },
        )

        if (grade) {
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

        // Nível do horizonte.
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

        // Barra superior: flash · semáforo · grade.
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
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
                Box(Modifier.size(9.dp).clip(CircleShape).background(corPonto))
                IconButton(onClick = { grade = !grade }) {
                    Icon(
                        if (grade) Icons.Outlined.GridOn else Icons.Outlined.GridOff,
                        contentDescription = "Grade",
                        tint = Color.White,
                    )
                }
            }
            val texto = status ?: dicaModo ?: sugestao?.texto
            AnimatedVisibility(visible = texto != null, enter = fadeIn(), exit = fadeOut()) {
                Text(
                    texto.orEmpty(),
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(PILULA)
                        .clickable(enabled = status == null && dicaModo == null && sugestao?.modo != null) {
                            sugestao?.modo?.let { modo = it }
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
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

            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Modo.entries.forEach { m ->
                    Text(
                        m.nome,
                        color = Color.White.copy(alpha = if (m == modo) 1f else 0.65f),
                        fontWeight = if (m == modo) FontWeight.Medium else FontWeight.Normal,
                        fontSize = 13.sp,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.clickable { modo = m }.padding(4.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))

            Row(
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
                    Box(Modifier.size(58.dp).scale(escala).clip(CircleShape).background(Color.White))
                }

                IconButton(onClick = { frontal = !frontal }) {
                    Icon(Icons.Outlined.Cameraswitch, contentDescription = "Trocar câmera", tint = Color.White)
                }
            }
        }

        if (clarao) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
    }
}

@Composable
private fun BarraZoom(zoom: Float, faixa: ClosedFloatingPointRange<Float>, aoEscolher: (Float) -> Unit) {
    // 0,6 só aparece se o aparelho expõe a ultra-angular (S24 Ultra expõe).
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
private fun LinhaPro(
    rotulo: String, valor: Int, maximo: Int, aoMudar: (Int) -> Unit,
    cores: androidx.compose.material3.SliderColors,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            rotulo,
            color = Color.White,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(72.dp),
        )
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
