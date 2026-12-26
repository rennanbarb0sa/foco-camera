package com.rennan.foco.editor

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.rennan.foco.galeria.Fotos
import com.rennan.foco.galeria.Imagens
import com.rennan.foco.galeria.Metadados
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

private enum class Controle(val nome: String) { LUZ("Luz"), CONTRASTE("Contraste"), COR("Cor"), CALOR("Calor") }

private fun Ajustes.valor(c: Controle) = when (c) {
    Controle.LUZ -> luz; Controle.CONTRASTE -> contraste; Controle.COR -> cor; Controle.CALOR -> calor
}

private fun Ajustes.com(c: Controle, v: Float) = when (c) {
    Controle.LUZ -> copy(luz = v); Controle.CONTRASTE -> copy(contraste = v)
    Controle.COR -> copy(cor = v); Controle.CALOR -> copy(calor = v)
}

private val CINZA = Color(0xFF8E8E93)

@Composable
fun TelaEditor(uri: Uri, automatico: Boolean, fechar: (Uri?) -> Unit) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val trava = remember { Mutex() }

    var foto by remember { mutableStateOf<Bitmap?>(null) }
    var versao by remember { mutableIntStateOf(0) }
    var ajustes by remember { mutableStateOf(Ajustes()) }
    var aba by remember { mutableIntStateOf(0) } // 0 = ajustes, 1 = retoque, 2 = reacender
    var estilo by remember { mutableStateOf(Estilo.NENHUM) }
    var intensidade by remember { mutableFloatStateOf(0.6f) }
    var comData by remember { mutableStateOf(true) }
    var mapas by remember { mutableStateOf<Mapas?>(null) }
    var previa by remember { mutableStateOf<Bitmap?>(null) }
    var calculando by remember { mutableStateOf(false) }
    var controle by remember { mutableStateOf(Controle.LUZ) }
    var tamanhoPincel by remember { mutableFloatStateOf(0.03f) }
    val desfazer = remember { mutableStateListOf<Remendo>() }
    // Retoques guardados em posição relativa, para refazer na foto em resolução cheia ao salvar.
    val retoques = remember { mutableStateListOf<PontoRetoque>() }
    var comparando by remember { mutableStateOf(false) }
    var salvando by remember { mutableStateOf(false) }
    var area by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(uri) {
        val b = withContext(Dispatchers.IO) {
            Imagens.carregar(ctx, uri, 2048)?.let {
                if (it.isMutable && it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, true)
            }
        }
        foto = b
        if (b != null && automatico) ajustes = withContext(Dispatchers.Default) { Melhorias.automatico(b) }
    }

    // Prévia do Reacender: refeita (com pequena espera) quando o estilo, a régua ou os retoques mudam.
    LaunchedEffect(foto, estilo, intensidade, comData, versao) {
        val b = foto ?: return@LaunchedEffect
        if (estilo == Estilo.NENHUM) { previa = null; return@LaunchedEffect }
        delay(120)
        calculando = true
        val nova = withContext(Dispatchers.Default) {
            trava.withLock {
                val m = mapas ?: Reacender.mapas(b).also { mapas = it }
                val esc = min(1f, 1280f / maxOf(b.width, b.height))
                val c = Bitmap.createScaledBitmap(b, (b.width * esc).roundToInt(), (b.height * esc).roundToInt(), true)
                    .let { if (it === b) b.copy(Bitmap.Config.ARGB_8888, true) else it }
                Reacender.aplicar(c, estilo, intensidade, m, comData)
                c
            }
        }
        previa = nova
        calculando = false
    }

    // Miniatura pequena da foto para mostrar cada estilo (só a cor; a luz no rosto aparece na prévia grande).
    val miniaturaEstilos = remember(foto) {
        foto?.let { b ->
            val lado = 200f / maxOf(b.width, b.height)
            Bitmap.createScaledBitmap(b, (b.width * lado).roundToInt().coerceAtLeast(1), (b.height * lado).roundToInt().coerceAtLeast(1), true).asImageBitmap()
        }
    }

    val atual = foto
    val mostrada = if (!comparando && previa != null) previa else atual
    val imagem = remember(mostrada, versao) { mostrada?.asImageBitmap() }
    val filtro = remember(ajustes, comparando) {
        if (comparando) null else ColorFilter.colorMatrix(ColorMatrix(Melhorias.matriz(ajustes)))
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        // Topo: fechar · comparar · melhorar · salvar
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { fechar(null) }) { Icon(Icons.Outlined.Close, "Descartar", tint = Color.White) }
            Row {
                // Segure para ver a original.
                Box(
                    Modifier.padding(12.dp).pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            comparando = true
                            tryAwaitRelease()
                            comparando = false
                        })
                    },
                ) { Icon(Icons.Outlined.Compare, "Comparar", tint = Color.White) }
                IconButton(onClick = {
                    val b = foto ?: return@IconButton
                    escopo.launch { ajustes = withContext(Dispatchers.Default) { Melhorias.automatico(b) } }
                }) { Icon(Icons.Outlined.AutoAwesome, "Melhorar com um toque", tint = Color.White) }
            }
            IconButton(
                enabled = atual != null && !salvando,
                onClick = {
                    if (foto == null) return@IconButton
                    salvando = true
                    val pontos = retoques.toList()
                    val aj = ajustes
                    val est = estilo
                    val inten = intensidade
                    val dataLaranja = comData
                    val mp = mapas
                    escopo.launch {
                        // Salva a partir da foto ORIGINAL em resolução cheia (até 50 MP), não da prévia.
                        val novo = withContext(Dispatchers.IO) {
                            trava.withLock {
                                runCatching {
                                    val cheia = Imagens.carregar(ctx, uri, 8192)?.let {
                                        if (it.isMutable && it.config == Bitmap.Config.ARGB_8888) it
                                        else it.copy(Bitmap.Config.ARGB_8888, true)
                                    } ?: return@runCatching null
                                    val menor = min(cheia.width, cheia.height)
                                    pontos.forEach { p ->
                                        Retoque.curar(
                                            cheia,
                                            (p.x * cheia.width).roundToInt(),
                                            (p.y * cheia.height).roundToInt(),
                                            (p.r * menor).roundToInt().coerceAtLeast(4),
                                        )
                                    }
                                    if (est != Estilo.NENHUM) {
                                        Reacender.aplicar(cheia, est, inten, mp ?: Reacender.mapas(cheia), dataLaranja)
                                    }
                                    Melhorias.aplicarNoLugar(cheia, aj)
                                    // Mantém data, câmera e local da original na cópia editada.
                                    val dados = Metadados.daFoto(ctx, uri)
                                    Fotos.salvarJpeg(ctx, cheia, dados = dados).also { cheia.recycle() }
                                }.getOrNull()
                            }
                        }
                        salvando = false
                        if (novo == null) Toast.makeText(ctx, "Não foi possível salvar", Toast.LENGTH_SHORT).show()
                        fechar(novo)
                    }
                },
            ) {
                if (salvando) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Check, "Salvar cópia", tint = Color.White)
            }
        }

        // Foto
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { area = it }
                .pointerInput(Unit) {
                    detectTapGestures { p ->
                        val b = foto ?: return@detectTapGestures
                        if (aba != 1 || area.width == 0) return@detectTapGestures
                        val escala = min(area.width / b.width.toFloat(), area.height / b.height.toFloat())
                        val ox = (area.width - b.width * escala) / 2f
                        val oy = (area.height - b.height * escala) / 2f
                        val bx = ((p.x - ox) / escala).roundToInt()
                        val by = ((p.y - oy) / escala).roundToInt()
                        if (bx !in 0 until b.width || by !in 0 until b.height) return@detectTapGestures
                        val raio = (tamanhoPincel * min(b.width, b.height)).roundToInt().coerceAtLeast(4)
                        escopo.launch {
                            val remendo = withContext(Dispatchers.Default) {
                                trava.withLock { Retoque.curar(b, bx, by, raio) }
                            }
                            desfazer.add(remendo)
                            retoques.add(
                                PontoRetoque(
                                    bx / b.width.toFloat(),
                                    by / b.height.toFloat(),
                                    raio / min(b.width, b.height).toFloat(),
                                ),
                            )
                            if (desfazer.size > 30) desfazer.removeAt(0)
                            versao++
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (imagem == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                if (calculando && aba == 2) {
                    CircularProgressIndicator(
                        Modifier.align(Alignment.TopEnd).zIndex(1f).padding(12.dp).size(18.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                }
                Image(
                    imagem,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = filtro,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Ferramentas
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            if (aba == 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Controle.entries.forEach { c ->
                        val v = (ajustes.valor(c) * 100).roundToInt()
                        Column(
                            Modifier.clip(RoundedCornerShape(10.dp)).clickable { controle = c }.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                c.nome,
                                color = if (c == controle) Color.White else CINZA,
                                fontSize = 13.sp,
                                fontWeight = if (c == controle) FontWeight.Medium else FontWeight.Normal,
                            )
                            Text(if (v > 0) "+$v" else "$v", color = CINZA, fontSize = 12.sp)
                        }
                    }
                }
                Slider(
                    value = ajustes.valor(controle),
                    onValueChange = { ajustes = ajustes.com(controle, it) },
                    valueRange = -1f..1f,
                    colors = coresSlider(),
                )
                Text(
                    "Redefinir",
                    color = CINZA,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.End).clickable { ajustes = Ajustes() }.padding(4.dp),
                )
            } else if (aba == 2) {
                SeletorReacender(
                    estilo, intensidade, comData,
                    aoEstilo = { estilo = it },
                    aoIntensidade = { intensidade = it },
                    aoData = { comData = it },
                    miniatura = miniaturaEstilos,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Toque nas imperfeições para remover", color = CINZA, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    IconButton(
                        enabled = desfazer.isNotEmpty(),
                        onClick = {
                            val b = foto ?: return@IconButton
                            val ultimo = desfazer.removeAt(desfazer.lastIndex)
                            if (retoques.isNotEmpty()) retoques.removeAt(retoques.lastIndex)
                            escopo.launch {
                                trava.withLock { ultimo.restaurar(b) }
                                versao++
                            }
                        },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Undo, "Desfazer",
                            tint = if (desfazer.isNotEmpty()) Color.White else CINZA,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tamanho", color = Color.White, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                    Slider(
                        value = tamanhoPincel,
                        onValueChange = { tamanhoPincel = it },
                        valueRange = 0.01f..0.08f,
                        colors = coresSlider(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            // Abas como controle segmentado no rodapé.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF1C1C1E))
                    .padding(3.dp),
            ) {
                listOf("Ajustes", "Retoque", "Reacender").forEachIndexed { i, nome ->
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (aba == i) Color(0xFF2C2C2E) else Color.Transparent)
                            .clickable { aba = i }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            nome,
                            color = if (aba == i) Color.White else CINZA,
                            fontWeight = if (aba == i) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun coresSlider() = SliderDefaults.colors(
    thumbColor = Color.White,
    activeTrackColor = Color.White,
    inactiveTrackColor = Color.White.copy(alpha = 0.25f),
)
