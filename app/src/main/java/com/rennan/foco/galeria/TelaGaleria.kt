package com.rennan.foco.galeria

import android.net.Uri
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

@Composable
fun TelaGaleria(foco: Uri?, voltar: () -> Unit, editar: (Uri, Boolean) -> Unit) {
    val ctx = LocalContext.current
    var fotos by remember { mutableStateOf<List<Uri>?>(null) }
    LaunchedEffect(Unit) { fotos = withContext(Dispatchers.IO) { Fotos.listar(ctx) } }

    val lista = fotos
    if (lista == null) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }
    if (lista.isEmpty()) {
        Column(
            Modifier.fillMaxSize().background(Color.Black),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Suas fotos aparecem aqui", color = Color.White)
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = voltar) { Text("Voltar para a câmera") }
        }
        return
    }

    val pager = rememberPagerState(initialPage = lista.indexOf(foco).coerceAtLeast(0)) { lista.size }
    var favoritos by remember { mutableStateOf(Favoritos.todos(ctx)) }
    var interfaceVisivel by remember { mutableStateOf(true) }
    var compartilhando by remember { mutableStateOf(false) }
    var confirmarApagar by remember { mutableStateOf(false) }
    val atual = lista[pager.currentPage.coerceIn(0, lista.lastIndex)]

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { pagina ->
            FotoInteira(lista[pagina], aoTocar = { interfaceVisivel = !interfaceVisivel })
        }

        AnimatedVisibility(
            visible = interfaceVisivel,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp),
        ) {
            IconButton(onClick = voltar) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Voltar", tint = Color.White)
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
                BotaoAcao(Icons.Outlined.Edit, "Editar") { editar(atual, false) }
                BotaoAcao(Icons.Outlined.AutoAwesome, "Melhorar com um toque") { editar(atual, true) }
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
            title = { Text("Apagar esta foto?") },
            text = { Text("Ela sai do celular e não pode ser recuperada pelo Foco.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmarApagar = false
                    if (Fotos.apagar(ctx, atual)) {
                        val restantes = lista - atual
                        if (restantes.isEmpty()) voltar() else fotos = restantes
                    } else {
                        Toast.makeText(ctx, "Não foi possível apagar", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Apagar", color = Color(0xFFF09595)) }
            },
            dismissButton = { TextButton(onClick = { confirmarApagar = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun BotaoAcao(icone: ImageVector, descricao: String, aoTocar: () -> Unit) {
    IconButton(onClick = aoTocar, modifier = Modifier.size(52.dp)) {
        Icon(icone, contentDescription = descricao, tint = Color.White, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun FotoInteira(uri: Uri, aoTocar: () -> Unit) {
    val ctx = LocalContext.current
    val imagem by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { Imagens.carregar(ctx, uri, 2560)?.asImageBitmap() }
    }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { aoTocar() } },
        contentAlignment = Alignment.Center,
    ) {
        imagem?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}
