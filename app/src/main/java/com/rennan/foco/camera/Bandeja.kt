package com.rennan.foco.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.SlowMotionVideo
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

private val VEU = Color.Black.copy(alpha = 0.32f)
private val CINZA = Color(0xFF8E8E93)

/** Cápsula de zoom: .6 · 1× · 2 · 3 · 5 · 10 (só o que a câmera alcança). */
@Composable
fun CapsulaZoom(zoom: Float, faixa: ClosedFloatingPointRange<Float>, aoEscolher: (Float) -> Unit) {
    val opcoes = listOf(0.6f, 1f, 2f, 3f, 5f, 10f).filter { it >= faixa.start - 0.05f && it <= faixa.endInclusive + 0.05f }
    if (opcoes.size < 2) return
    val ativa = opcoes.minBy { abs(it - zoom) }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(VEU).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        opcoes.forEach { v ->
            val sel = v == ativa
            val rotulo = when {
                sel && abs(zoom - v) > 0.05f -> "%.1f×".format(zoom).replace('.', ',').replace(",0×", "×")
                sel -> (if (v < 1f) ",6" else "${v.toInt()}") + "×"
                v < 1f -> ".6"
                else -> "${v.toInt()}"
            }
            Box(
                Modifier
                    .size(width = 40.dp, height = 34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (sel) Color.Black.copy(alpha = 0.45f) else Color.Transparent)
                    .clickable { aoEscolher(v.coerceIn(faixa)) },
                contentAlignment = Alignment.Center,
            ) {
                Text(rotulo, color = Color.White, fontSize = if (sel) 13.sp else 12.sp, fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal)
            }
        }
    }
}

/**
 * Bandeja de modos: RETRATO · FOTO · VÍDEO · MAIS. Quando um modo do MAIS está ativo, ele aparece no lugar de "MAIS".
 * Dá para trocar tocando ou deslizando para o lado.
 */
@Composable
fun BandejaModos(modo: Modo, habilitada: Boolean, aoEscolher: (Modo) -> Unit, aoAbrirMais: () -> Unit) {
    val extraAtivo = modo !in MODOS_PRINCIPAIS
    val sequencia = MODOS_PRINCIPAIS + if (extraAtivo) listOf(modo) else emptyList()
    var arraste by remember { mutableFloatStateOf(0f) }
    Row(
        Modifier
            .fillMaxWidth()
            .pointerInput(modo, habilitada) {
                detectHorizontalDragGestures(
                    onDragStart = { arraste = 0f },
                    onHorizontalDrag = { _, d -> arraste += d },
                    onDragEnd = {
                        if (!habilitada || abs(arraste) < 60f) return@detectHorizontalDragGestures
                        val i = sequencia.indexOf(modo)
                        if (arraste < 0) {
                            if (i < sequencia.lastIndex) aoEscolher(sequencia[i + 1]) else aoAbrirMais()
                        } else if (i > 0) {
                            aoEscolher(sequencia[i - 1])
                        }
                    },
                )
            }
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MODOS_PRINCIPAIS.forEach { m ->
            ItemBandeja(if (m == Modo.DIA) "FOTO" else m.rotulo.uppercase(), m == modo) { if (habilitada) aoEscolher(m) }
        }
        ItemBandeja(if (extraAtivo) modo.rotulo.uppercase() else "MAIS", extraAtivo) { if (habilitada) aoAbrirMais() }
    }
}

@Composable
private fun ItemBandeja(texto: String, ativo: Boolean, aoTocar: () -> Unit) {
    Text(
        texto,
        color = Color.White.copy(alpha = if (ativo) 1f else 0.72f),
        fontSize = 14.sp,
        fontWeight = if (ativo) FontWeight.Medium else FontWeight.Normal,
        letterSpacing = 0.6.sp,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = aoTocar).padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

private fun iconeDo(m: Modo): ImageVector = when (m) {
    Modo.NOITE -> Icons.Outlined.Bedtime
    Modo.PRAIA -> Icons.Outlined.BeachAccess
    Modo.SOL -> Icons.Outlined.WbSunny
    Modo.PRO -> Icons.Outlined.Tune
    Modo.LENTA -> Icons.Outlined.SlowMotionVideo
    Modo.TIMELAPSE -> Icons.Outlined.Timelapse
    Modo.VIDEO_PRO -> Icons.Outlined.Videocam
    else -> Icons.Outlined.Adjust
}

/** Grade do MAIS com os modos extras de foto e de vídeo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaMais(modoAtual: Modo, aoEscolher: (Modo) -> Unit, fechar: () -> Unit) {
    ModalBottomSheet(onDismissRequest = fechar, containerColor = Color(0xFF1C1C1E)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("FOTO", color = CINZA, fontSize = 12.sp, letterSpacing = 0.6.sp)
            Spacer(Modifier.height(10.dp))
            GradeModos(MODOS_FOTO_MAIS, modoAtual, aoEscolher)
            Spacer(Modifier.height(20.dp))
            Text("VÍDEO", color = CINZA, fontSize = 12.sp, letterSpacing = 0.6.sp)
            Spacer(Modifier.height(10.dp))
            GradeModos(MODOS_VIDEO_MAIS, modoAtual, aoEscolher)
        }
    }
}

@Composable
private fun GradeModos(modos: List<Modo>, atual: Modo, aoEscolher: (Modo) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        modos.forEach { m ->
            val sel = m == atual
            Column(
                Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).clickable { aoEscolher(m) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(if (sel) Color.White else Color(0xFF2C2C2E)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(iconeDo(m), contentDescription = null, tint = if (sel) Color(0xFF2C2C2A) else Color.White, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text(m.rotulo, color = Color.White, fontSize = 12.sp, maxLines = 1)
            }
        }
        // Completa a linha para os ícones ficarem alinhados em colunas.
        repeat(4 - modos.size) { Spacer(Modifier.width(76.dp)) }
    }
}

/** Pílula simples de informação no topo. */
@Composable
fun PilulaInfo(texto: String) {
    Text(
        texto,
        color = Color.White,
        fontSize = 12.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

@Composable
private fun ChipPro(texto: String, sel: Boolean, aoTocar: () -> Unit) {
    Text(
        texto,
        color = if (sel) Color(0xFF2C2C2A) else Color.White,
        fontSize = 12.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (sel) Color.White.copy(alpha = 0.92f) else VEU)
            .clickable(onClick = aoTocar)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

/** Vídeo pro: exposição (auto ou ISO + velocidade), balanço de branco e foco manual. */
@Composable
fun PainelVideoPro(
    auto: Boolean, aoAuto: (Boolean) -> Unit,
    isos: List<Int>, isoIdx: Int, aoIso: (Int) -> Unit,
    tempos: List<Long>, tempoIdx: Int, aoTempo: (Int) -> Unit,
    balanco: Int, aoBalanco: (Int) -> Unit,
    focoAuto: Boolean, aoFocoAuto: (Boolean) -> Unit,
    foco: Float, focoMax: Float, aoFoco: (Float) -> Unit,
) {
    val cores = SliderDefaults.colors(
        thumbColor = Color.White,
        activeTrackColor = Color.White,
        inactiveTrackColor = Color.White.copy(alpha = 0.25f),
        activeTickColor = Color.Transparent,
        inactiveTickColor = Color.Transparent,
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChipPro(if (auto) "exposição auto" else "exposição manual", !auto) { aoAuto(!auto) }
            Spacer(Modifier.width(6.dp))
            if (focoMax > 0f) ChipPro(if (focoAuto) "foco auto" else "foco manual", !focoAuto) { aoFocoAuto(!focoAuto) }
        }
        if (!auto) {
            LinhaSlider("ISO ${isos[isoIdx.coerceIn(0, isos.lastIndex)]}", isoIdx, isos.lastIndex, aoIso, cores)
            LinhaSlider(rotuloVelocidade(tempos[tempoIdx.coerceIn(0, tempos.lastIndex)]), tempoIdx, tempos.lastIndex, aoTempo, cores)
        }
        if (!focoAuto && focoMax > 0f) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (foco < 0.05f) "∞" else "%.1f m".format(1f / foco).replace('.', ','), color = Color.White, fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace, modifier = Modifier.width(64.dp))
                Slider(value = foco, onValueChange = aoFoco, valueRange = 0f..focoMax, colors = cores, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(4.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(BALANCOS_VIDEO) { (modoAwb, rotulo) ->
                ChipPro(rotulo, modoAwb == balanco) { aoBalanco(modoAwb) }
            }
        }
    }
}

@Composable
private fun LinhaSlider(
    rotulo: String, valor: Int, maximo: Int, aoMudar: (Int) -> Unit,
    cores: androidx.compose.material3.SliderColors,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(rotulo, color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(64.dp))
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
