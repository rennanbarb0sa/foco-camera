package com.rennan.foco.galeria

import com.rennan.foco.Registro
import android.net.Uri
import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.runtime.key
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Permissão para ver todas as fotos do celular (muda conforme a versão do Android). */
private fun permissoesFotos(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun temPermissaoFotos(ctx: android.content.Context): Boolean = permissoesFotos().any {
    ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
}

@Composable
fun TelaGaleria(foco: Uri?, voltar: () -> Unit, editar: (Uri, Boolean) -> Unit) {
    val ctx = LocalContext.current
    var todas by remember { mutableStateOf(false) }
    var itens by remember { mutableStateOf<List<ItemMidia>?>(null) }
    // Abre na foto tocada (como antes); o botão de grade mostra todas separadas por dia.
    var grade by remember { mutableStateOf(foco == null) }
    var abrirEm by remember { mutableStateOf(foco) }
    LaunchedEffect(todas) {
        itens = withContext(Dispatchers.IO) {
            Registro.medir("Galeria (${if (todas) "todas" else "Foco"})") { Fotos.listarItens(ctx, todas) }
        }
    }

    val pedirPermissao = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) todas = true
        else Toast.makeText(ctx, "Sem permissão, só as fotos do Foco aparecem", Toast.LENGTH_SHORT).show()
    }
    fun escolher(verTodas: Boolean) {
        if (!verTodas) todas = false
        else if (temPermissaoFotos(ctx)) todas = true
        else pedirPermissao.launch(permissoesFotos())
    }

    fun tirar(removidas: Collection<Uri>) {
        val restantes = itens.orEmpty().filter { it.uri !in removidas }
        if (restantes.isEmpty() && !todas) voltar() else itens = restantes
    }

    var apagando by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val confirmarNoSistema = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK && apagando.isNotEmpty()) tirar(apagando)
        apagando = emptyList()
    }

    /** Apaga direto as fotos do Foco; as de outros apps vão juntas num só pedido do Android (lixeira). */
    fun apagarVarias(uris: List<Uri>) {
        val diretas = uris.filter { Fotos.apagar(ctx, it) }
        if (diretas.isNotEmpty()) tirar(diretas)
        val outras = uris - diretas.toSet()
        if (outras.isEmpty()) return
        val pedido = if (android.os.Build.VERSION.SDK_INT >= 30) {
            runCatching { android.provider.MediaStore.createTrashRequest(ctx.contentResolver, outras, true) }.getOrNull()
        } else null
        if (pedido != null) {
            apagando = outras
            confirmarNoSistema.launch(IntentSenderRequest.Builder(pedido.intentSender).build())
        } else {
            Toast.makeText(ctx, "Não foi possível apagar ${outras.size} item(ns)", Toast.LENGTH_SHORT).show()
        }
    }

    val listaItens = itens
    val lista = listaItens?.map { it.uri }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            lista == null || listaItens == null -> Unit
            lista.isEmpty() -> Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (todas) "Nenhuma foto no celular" else "Suas fotos aparecem aqui", color = Color.White)
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = voltar) { Text("Voltar para a câmera") }
            }
            grade -> GradeGaleria(
                itens = listaItens,
                todas = todas,
                escolher = ::escolher,
                voltar = voltar,
                abrir = { abrirEm = it; grade = false },
                apagar = ::apagarVarias,
            )
            else -> key(todas, abrirEm) {
                ConteudoGaleria(
                    lista = lista,
                    foco = abrirEm,
                    voltar = voltar,
                    editar = editar,
                    todas = todas,
                    escolher = ::escolher,
                    abrirGrade = { grade = true },
                    removida = { uri -> tirar(listOf(uri)) },
                    pedirConfirmacaoSistema = { uri, pedido ->
                        apagando = listOf(uri)
                        confirmarNoSistema.launch(IntentSenderRequest.Builder(pedido.intentSender).build())
                    },
                )
            }
        }
        if (lista != null && lista.isEmpty()) {
            SeletorFotos(
                todas = todas,
                aoEscolher = ::escolher,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp),
            )
        }
    }
}

private val CACHE_MINI = android.util.LruCache<Uri, ImageBitmap>(240)

/** Miniatura rápida do próprio Android (fotos e vídeos), guardada em memória enquanto rola. */
@Composable
private fun Miniatura(uri: Uri, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var bmp by remember(uri) { mutableStateOf(CACHE_MINI.get(uri)) }
    LaunchedEffect(uri) {
        if (bmp == null) {
            bmp = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.loadThumbnail(uri, android.util.Size(360, 360), null).asImageBitmap()
                }.getOrNull()?.also { CACHE_MINI.put(uri, it) }
            }
        }
    }
    Box(modifier.background(Color(0xFF1C1C1E))) {
        bmp?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

private fun rotuloDia(data: Long): String {
    val hoje = java.util.Calendar.getInstance()
    val c = java.util.Calendar.getInstance().apply { timeInMillis = data }
    fun mesmoDia(a: java.util.Calendar, b: java.util.Calendar) =
        a.get(java.util.Calendar.YEAR) == b.get(java.util.Calendar.YEAR) &&
            a.get(java.util.Calendar.DAY_OF_YEAR) == b.get(java.util.Calendar.DAY_OF_YEAR)
    val ontem = (hoje.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
    val br = java.util.Locale("pt", "BR")
    return when {
        mesmoDia(c, hoje) -> "Hoje"
        mesmoDia(c, ontem) -> "Ontem"
        c.get(java.util.Calendar.YEAR) == hoje.get(java.util.Calendar.YEAR) ->
            java.text.SimpleDateFormat("d 'de' MMMM", br).format(java.util.Date(data))
        else -> java.text.SimpleDateFormat("d 'de' MMMM 'de' yyyy", br).format(java.util.Date(data))
    }
}

/** Grade de 3 colunas separada por dia. Toque abre; toque longo seleciona várias para enviar ou apagar. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun GradeGaleria(
    itens: List<ItemMidia>,
    todas: Boolean,
    escolher: (Boolean) -> Unit,
    voltar: () -> Unit,
    abrir: (Uri) -> Unit,
    apagar: (List<Uri>) -> Unit,
) {
    val selecionadas = remember { mutableStateListOf<Uri>() }
    var enviando by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf(false) }
    val grupos = remember(itens) { itens.groupBy { rotuloDia(it.data) }.toList() }
    val selecionando = selecionadas.isNotEmpty()

    androidx.activity.compose.BackHandler(enabled = selecionando) { selecionadas.clear() }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecionando) {
                IconButton(onClick = { selecionadas.clear() }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cancelar seleção", tint = Color.White)
                }
                Text(
                    if (selecionadas.size == 1) "1 selecionada" else "${selecionadas.size} selecionadas",
                    color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                PilulaAcao("Enviar", Color(0xFF2C2C2E), Color.White) { enviando = true }
                Spacer(Modifier.width(8.dp))
                PilulaAcao("Apagar", Color(0xFF50201F), Color(0xFFFF8C8C)) { confirmar = true }
            } else {
                IconButton(onClick = voltar) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Voltar", tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                SeletorFotos(todas = todas, aoEscolher = escolher)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(48.dp))
            }
        }
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(3),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
        ) {
            grupos.forEach { (dia, doDia) ->
                item(key = "dia-$dia", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text(
                        dia, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp),
                    )
                }
                items(doDia.size, key = { doDia[it].uri.toString() }) { i ->
                    val uri = doDia[i].uri
                    val sel = uri in selecionadas
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .combinedClickable(
                                onClick = {
                                    if (selecionando) { if (sel) selecionadas.remove(uri) else selecionadas.add(uri) }
                                    else abrir(uri)
                                },
                                onLongClick = { if (!sel) selecionadas.add(uri) },
                                onClickLabel = "Abrir",
                                onLongClickLabel = "Selecionar",
                            ),
                    ) {
                        Miniatura(uri, Modifier.fillMaxSize())
                        if (uri.ehVideo()) {
                            Icon(
                                Icons.Outlined.PlayArrow, contentDescription = "Vídeo", tint = Color.White,
                                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                                    .clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).padding(2.dp).size(16.dp),
                            )
                        }
                        if (selecionando) {
                            if (sel) Box(Modifier.fillMaxSize().border(3.dp, AZUL, RoundedCornerShape(0.dp)))
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape)
                                    .background(if (sel) AZUL else Color.Black.copy(alpha = 0.25f))
                                    .border(2.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (sel) Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.navigationBarsPadding().height(24.dp))
            }
        }
    }

    if (enviando) FolhaCompartilhar(uris = selecionadas.toList(), fechar = { enviando = false })
    if (confirmar) {
        val n = selecionadas.size
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text(if (n == 1) "Apagar 1 item?" else "Apagar $n itens?") },
            text = { Text("Saem do celular. Fotos de outros apps vão para a lixeira da Galeria.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmar = false
                    apagar(selecionadas.toList())
                    selecionadas.clear()
                }) { Text("Apagar", color = Color(0xFFF09595)) }
            },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } },
        )
    }
}

private val AZUL = Color(0xFF409CFF)

@Composable
private fun PilulaAcao(texto: String, fundo: Color, cor: Color, aoTocar: () -> Unit) {
    Text(
        texto, color = cor, fontSize = 14.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(fundo).clickable(onClick = aoTocar)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun ConteudoGaleria(
    lista: List<Uri>,
    foco: Uri?,
    voltar: () -> Unit,
    editar: (Uri, Boolean) -> Unit,
    todas: Boolean,
    escolher: (Boolean) -> Unit,
    abrirGrade: () -> Unit,
    removida: (Uri) -> Unit,
    pedirConfirmacaoSistema: (Uri, android.app.PendingIntent) -> Unit,
) {
    val ctx = LocalContext.current
    val pager = rememberPagerState(initialPage = lista.indexOf(foco).coerceAtLeast(0)) { lista.size }
    var favoritos by remember { mutableStateOf(Favoritos.todos(ctx)) }
    var interfaceVisivel by remember { mutableStateOf(true) }
    var compartilhando by remember { mutableStateOf(false) }
    var confirmarApagar by remember { mutableStateOf(false) }
    var ampliada by remember { mutableStateOf(false) }
    val atual = lista[pager.currentPage.coerceIn(0, lista.lastIndex)]

    Box(Modifier.fillMaxSize()) {
        // Com a foto ampliada, arrastar move a imagem em vez de trocar de foto.
        HorizontalPager(state = pager, userScrollEnabled = !ampliada, modifier = Modifier.fillMaxSize()) { pagina ->
            val item = lista[pagina]
            if (item.ehVideo()) {
                VideoTela(item, ativo = pagina == pager.currentPage, aoTocar = { interfaceVisivel = !interfaceVisivel })
            } else {
                FotoZoom(
                    item,
                    aoTocar = { interfaceVisivel = !interfaceVisivel },
                    aoAmpliar = { if (pagina == pager.currentPage) ampliada = it },
                )
            }
        }

        AnimatedVisibility(
            visible = interfaceVisivel && !ampliada,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(8.dp),
        ) {
            Box(Modifier.fillMaxWidth()) {
                IconButton(onClick = voltar, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Voltar", tint = Color.White)
                }
                SeletorFotos(todas = todas, aoEscolher = escolher, modifier = Modifier.align(Alignment.Center))
                IconButton(onClick = abrirGrade, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Outlined.GridView, contentDescription = "Ver todas em grade", tint = Color.White)
                }
            }
        }

        // Barra de ações em pílula (igual à referência): favoritar · editar · melhorar · enviar · apagar.
        AnimatedVisibility(
            visible = interfaceVisivel,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth(0.88f)
                    .background(Color(0xF02C2C2C), RoundedCornerShape(50))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val favorita = atual.toString() in favoritos
                BotaoAcao(
                    if (favorita) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    "Favoritar",
                ) { favoritos = Favoritos.alternar(ctx, atual) }
                if (!atual.ehVideo()) {
                    BotaoAcao(Icons.Outlined.Edit, "Editar") { editar(atual, false) }
                    BotaoAcao(Icons.Outlined.AutoAwesome, "Melhorar com um toque") { editar(atual, true) }
                }
                BotaoAcao(Icons.Outlined.Share, "Enviar") { compartilhando = true }
                BotaoAcao(Icons.Outlined.Delete, "Apagar") { confirmarApagar = true }
            }
        }
    }

    if (compartilhando) {
        FolhaCompartilhar(uri = atual, fechar = { compartilhando = false })
    }

    if (confirmarApagar) {
        AlertDialog(
            onDismissRequest = { confirmarApagar = false },
            title = { Text(if (atual.ehVideo()) "Apagar este vídeo?" else "Apagar esta foto?") },
            text = { Text("Ela sai do celular. Fotos de outros apps vão para a lixeira da Galeria.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmarApagar = false
                    if (Fotos.apagar(ctx, atual)) {
                        removida(atual)
                    } else {
                        // Foto de outro app: o Android pede a confirmação dele.
                        val pedido = Fotos.pedidoParaApagar(ctx, atual)
                        if (pedido != null) pedirConfirmacaoSistema(atual, pedido)
                        else Toast.makeText(ctx, "Não foi possível apagar", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Apagar", color = Color(0xFFF09595)) }
            },
            dismissButton = { TextButton(onClick = { confirmarApagar = false }) { Text("Cancelar") } },
        )
    }
}

/** Alterna entre só as fotos do Foco e todas as fotos do celular. */
@Composable
private fun SeletorFotos(todas: Boolean, aoEscolher: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(3.dp),
    ) {
        listOf(false to "Foco", true to "Todas").forEach { (valor, rotulo) ->
            val sel = valor == todas
            Text(
                rotulo,
                color = if (sel) Color(0xFF2C2C2A) else Color.White,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (sel) Color.White else Color.Transparent)
                    .clickable { aoEscolher(valor) }
                    .padding(horizontal = 14.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun BotaoAcao(icone: ImageVector, descricao: String, aoTocar: () -> Unit) {
    IconButton(onClick = aoTocar, modifier = Modifier.size(52.dp)) {
        Icon(icone, contentDescription = descricao, tint = Color.White, modifier = Modifier.size(30.dp))
    }
}

