package com.rennan.foco.editor

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.foco.Registro
import com.rennan.foco.galeria.Fotos
import com.rennan.foco.galeria.Imagens
import com.rennan.foco.galeria.Metadados

private val CINZA_R = Color(0xFF8E8E93)

/** Escolha do estilo + régua de intensidade + data (só Digicam). Usado no editor e na câmera. */
@Composable
fun SeletorReacender(
    estilo: Estilo,
    intensidade: Float,
    comData: Boolean,
    aoEstilo: (Estilo) -> Unit,
    aoIntensidade: (Float) -> Unit,
    aoData: (Boolean) -> Unit,
    miniatura: androidx.compose.ui.graphics.ImageBitmap? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        if (miniatura != null) {
            // Cada estilo como miniatura da própria foto, com a cor dele.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Estilo.entries.forEach { e ->
                    val sel = e == estilo
                    Column(
                        Modifier.width(66.dp).clip(RoundedCornerShape(14.dp)).clickable { aoEstilo(e) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        androidx.compose.foundation.Image(
                            miniatura,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            colorFilter = Reacender.matrizPrevia(e)?.let {
                                androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(it))
                            },
                            modifier = Modifier
                                .size(62.dp)
                                .border(if (sel) 3.dp else 0.dp, if (sel) Color.White else Color.Transparent, RoundedCornerShape(14.dp))
                                .padding(if (sel) 4.dp else 0.dp)
                                .clip(RoundedCornerShape(11.dp)),
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            e.rotulo.substringBefore(' '),
                            color = if (sel) Color.White else CINZA_R,
                            fontSize = 12.sp,
                            fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                        )
                    }
                }
            }
        } else Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Estilo.entries.forEach { e ->
                val sel = e == estilo
                Text(
                    e.rotulo,
                    color = if (sel) Color.Black else Color.White,
                    fontSize = 13.sp,
                    fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (sel) Color.White else Color(0xFF2C2C2E))
                        .border(1.dp, if (sel) Color.White else Color(0x33FFFFFF), RoundedCornerShape(50))
                        .clickable { aoEstilo(e) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
        if (estilo != Estilo.NENHUM) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Intensidade", color = Color.White, fontSize = 12.sp, modifier = Modifier.width(78.dp))
                Slider(
                    value = intensidade,
                    onValueChange = aoIntensidade,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                    ),
                    modifier = Modifier.weight(1f),
                )
                Text("${(intensidade * 100).toInt()}", color = CINZA_R, fontSize = 12.sp, modifier = Modifier.width(30.dp))
            }
            if (estilo == Estilo.DIGICAM) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Data laranja no canto", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = comData,
                        onCheckedChange = aoData,
                        colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFFFF9628)),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaReacender(
    estilo: Estilo,
    intensidade: Float,
    comData: Boolean,
    aoEstilo: (Estilo) -> Unit,
    aoIntensidade: (Float) -> Unit,
    aoData: (Boolean) -> Unit,
    fechar: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = fechar, containerColor = Color(0xFF1C1C1E)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("EFEITOS · REACENDER", color = CINZA_R, fontSize = 12.sp, letterSpacing = 0.6.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                "A cor aparece na tela; a luz no rosto é aplicada logo depois do clique.",
                color = CINZA_R,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(12.dp))
            SeletorReacender(estilo, intensidade, comData, aoEstilo, aoIntensidade, aoData)
        }
    }
}

/**
 * Aplica o estilo numa foto já salva e grava como nova foto (mesmos dados da original).
 * Se [substituir], apaga a original (usado na câmera: fica só a foto com efeito).
 */
fun reacenderArquivo(ctx: Context, uri: Uri, estilo: Estilo, intensidade: Float, comData: Boolean, substituir: Boolean): Uri? =
    runCatching {
        val cheia = Imagens.carregar(ctx, uri, 8192)?.let {
            if (it.isMutable && it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, true)
        } ?: return null
        val mapas = Reacender.mapas(cheia)
        Reacender.aplicar(cheia, estilo, intensidade, mapas, comData)
        val dados = Metadados.daFoto(ctx, uri)
        val novo = Fotos.salvarJpeg(ctx, cheia, dados = dados)
        cheia.recycle()
        if (novo != null && substituir) Fotos.apagar(ctx, uri)
        novo
    }.onFailure { Registro.anotar("Reacender falhou: ${it.message}") }.getOrNull()
