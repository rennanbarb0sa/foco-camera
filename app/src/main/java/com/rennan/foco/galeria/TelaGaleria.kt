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
    var fotos by remember { mutableStateOf<List<Uri>?>(null) }
    LaunchedEffect(todas) { fotos = withContext(Dispatchers.IO) { Registro.medir("Galeria (${if (todas) "todas" else "Foco"})") { Fotos.listar(ctx, todas) } } }

    val pedirPermissao = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) todas = true
        else Toast.makeText(ctx, "Sem permissão, só as fotos do Foco aparecem", Toast.LENGTH_SHORT).show()
    }
    fun escolher(verTodas: Boolean) {
        if (!verTodas) todas = false
        else if (temPermissaoFotos(ctx)) todas = true
        else pedirPermissao.launch(permissoesFotos())
    }

    var apagando by remember { mutableStateOf<Uri?>(null) }
    val confirmarNoSistema = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val uri = apagando
        if (r.resultCode == Activity.RESULT_OK && uri != null) {
            val restantes = fotos.orEmpty() - uri
            if (restantes.isEmpty() && !todas) voltar() else fotos = restantes
        }
        apagando = null
    }

    val lista = fotos
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            lista == null -> Unit
            lista.isEmpty() -> Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (todas) "Nenhuma foto no celular" else "Suas fotos aparecem aqui", color = Color.White)
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = voltar) { Text("Voltar para a câmera") }
            }
            else -> key(todas) {
                ConteudoGaleria(
                    lista = lista,
                    foco = foco,
                    voltar = voltar,
                    editar = editar,
                    todas = todas,
                    escolher = ::escolher,
                    removida = { uri ->
                        val restantes = lista - uri
                        if (restantes.isEmpty() && !todas) voltar() else fotos = restantes
                    },
                    pedirConfirmacaoSistema = { uri, pedido ->
                        apagando = uri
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

@Composable
private fun ConteudoGaleria(
    lista: List<Uri>,
    foco: Uri?,
    voltar: () -> Unit,
    editar: (Uri, Boolean) -> Unit,
    todas: Boolean,
    escolher: (Boolean) -> Unit,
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
                fontSize = 12.sp,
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

