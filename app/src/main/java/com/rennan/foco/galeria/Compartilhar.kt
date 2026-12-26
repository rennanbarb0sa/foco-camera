package com.rennan.foco.galeria

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap

private data class Destino(val nome: String, val pacotes: List<String>)

/** Só estes destinos aparecem, na ordem pedida. */
private val DESTINOS = listOf(
    Destino("Quick Share", listOf("com.samsung.android.app.sharelive", "com.google.android.gms")),
    Destino("WhatsApp", listOf("com.whatsapp", "com.whatsapp.w4b")),
    Destino("Instagram", listOf("com.instagram.android")),
    Destino("Facebook", listOf("com.facebook.katana", "com.facebook.lite")),
    Destino("TikTok", listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")),
)

private fun instalado(ctx: Context, pacote: String): Boolean = try {
    ctx.packageManager.getPackageInfo(pacote, 0)
    true
} catch (e: PackageManager.NameNotFoundException) {
    false
}

/**
 * Envia o arquivo ORIGINAL (JPEG 100, resolução cheia) direto para o app escolhido.
 * O Foco não comprime nada; o que cada rede faz depois, no servidor dela, foge do nosso controle.
 */
private fun enviar(ctx: Context, uris: List<Uri>, pacote: String) {
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = ctx.contentResolver.getType(uris[0]) ?: "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uris[0])
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            val tipos = uris.map { ctx.contentResolver.getType(it) ?: "image/jpeg" }.toSet()
            type = tipos.singleOrNull() ?: if (tipos.all { it.startsWith("image/") }) "image/*" else "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
    }.apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        setPackage(pacote)
    }
    try {
        ctx.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(ctx, "Não foi possível abrir o app", Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaCompartilhar(uri: Uri, fechar: () -> Unit) = FolhaCompartilhar(listOf(uri), fechar)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaCompartilhar(uris: List<Uri>, fechar: () -> Unit) {
    val ctx = LocalContext.current
    val disponiveis = remember {
        DESTINOS.mapNotNull { d -> d.pacotes.firstOrNull { instalado(ctx, it) }?.let { d to it } }
    }

    ModalBottomSheet(onDismissRequest = fechar, containerColor = Color(0xFF1C1C1E)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text(if (uris.size > 1) "Enviar ${uris.size} itens em qualidade máxima" else "Enviar em qualidade máxima", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(
                "Arquivo original, sem compressão do Foco",
                color = Color(0xFF8E8E93),
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(20.dp))

            if (disponiveis.isEmpty()) {
                Text("Nenhum dos apps de destino está instalado.", color = Color(0xFF8E8E93))
            } else {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    disponiveis.forEach { (destino, pacote) ->
                        ItemDestino(destino.nome, pacote) {
                            enviar(ctx, uris, pacote)
                            fechar()
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                "No WhatsApp, toque em HD antes de enviar. Para 100% da qualidade, envie como Documento.",
                color = Color(0xFF8E8E93),
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun ItemDestino(nome: String, pacote: String, aoTocar: () -> Unit) {
    val ctx = LocalContext.current
    // Ícone oficial do app instalado (o próprio Android fornece). Para o Quick Share do Google usamos um ícone neutro.
    val icone: ImageBitmap? = remember(pacote) {
        if (pacote == "com.google.android.gms") null
        else runCatching { ctx.packageManager.getApplicationIcon(pacote).toBitmap(144, 144).asImageBitmap() }.getOrNull()
    }
    Column(
        Modifier.width(64.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = aoTocar).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF2C2C2E)),
            contentAlignment = Alignment.Center,
        ) {
            if (icone != null) {
                Image(icone, contentDescription = null, modifier = Modifier.size(52.dp))
            } else {
                Icon(Icons.Outlined.Share, contentDescription = null, tint = Color.White)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(nome, color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1)
    }
}
