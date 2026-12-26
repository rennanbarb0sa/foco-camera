package com.rennan.foco.galeria

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

private const val ZOOM_MAXIMO = 8f
private const val ZOOM_DUPLO = 2.5f

/** Foto com pinça para ampliar (até 8x), arrastar para mover e toque duplo para 2,5x. */
@Composable
fun FotoZoom(uri: Uri, aoTocar: () -> Unit, aoAmpliar: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var escala by remember { mutableFloatStateOf(1f) }
    var desloc by remember { mutableStateOf(Offset.Zero) }
    var area by remember { mutableStateOf(IntSize.Zero) }

    val leve by produceState<ImageBitmap?>(null, uri) {
        val carregada = withContext(Dispatchers.IO) { Imagens.carregar(ctx, uri, 2560)?.asImageBitmap() }
        value = carregada
    }
    var detalhada by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    val ampliada = escala > 1.01f

    // Ao ampliar, carrega a versão com mais resolução para não ficar borrado.
    LaunchedEffect(escala > 1.5f) {
        if (escala > 1.5f && detalhada == null) {
            detalhada = withContext(Dispatchers.IO) { Imagens.carregar(ctx, uri, 4096)?.asImageBitmap() }
        }
    }
    LaunchedEffect(ampliada) { aoAmpliar(ampliada) }

    val img = detalhada ?: leve

    /** Tamanho da foto na tela em 1x (encaixada). */
    fun tamanhoEncaixado(): Size {
        val i = img ?: return Size.Zero
        if (area.width == 0 || area.height == 0) return Size.Zero
        val f = min(area.width / i.width.toFloat(), area.height / i.height.toFloat())
        return Size(i.width * f, i.height * f)
    }

    fun limitar(o: Offset, s: Float): Offset {
        val t = tamanhoEncaixado()
        val mx = max(0f, (t.width * s - area.width) / 2f)
        val my = max(0f, (t.height * s - area.height) / 2f)
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { area = it }
            .pointerInput(uri) {
                detectTapGestures(
                    onTap = { aoTocar() },
                    onDoubleTap = { p ->
                        if (escala > 1.01f) {
                            escala = 1f
                            desloc = Offset.Zero
                        } else {
                            val c = Offset(area.width / 2f, area.height / 2f)
                            escala = ZOOM_DUPLO
                            desloc = limitar((p - c) * (1f - ZOOM_DUPLO), ZOOM_DUPLO)
                        }
                    },
                )
            }
            .pointerInput(uri) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val evento = awaitPointerEvent()
                        val dedos = evento.changes.count { it.pressed }
                        // 1 dedo só move se já estiver ampliada; senão deixa o deslize trocar de foto.
                        if (dedos >= 2 || (dedos == 1 && escala > 1.01f)) {
                            val z = evento.calculateZoom()
                            val pan = evento.calculatePan()
                            val centro = evento.calculateCentroid(useCurrent = true)
                            val nova = (escala * z).coerceIn(1f, ZOOM_MAXIMO)
                            val zr = nova / escala
                            val c = Offset(area.width / 2f, area.height / 2f)
                            val rel = centro - c
                            desloc = if (nova <= 1.01f) Offset.Zero else limitar((desloc - rel) * zr + rel + pan, nova)
                            escala = nova
                            evento.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (evento.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        img?.let {
            Image(
                it,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = escala
                        scaleY = escala
                        translationX = desloc.x
                        translationY = desloc.y
                    },
            )
        }

        if (ampliada && img != null) {
            Text(
                "%.1fx".format(escala).replace('.', ','),
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.4f))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
            MiniMapa(
                proporcao = img.height / img.width.toFloat(),
                encaixado = tamanhoEncaixado(),
                area = area,
                escala = escala,
                desloc = desloc,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 100.dp),
            )
        }
    }
}

/** Miniatura mostrando qual parte da foto está na tela. */
@Composable
private fun MiniMapa(proporcao: Float, encaixado: Size, area: IntSize, escala: Float, desloc: Offset, modifier: Modifier) {
    val largura = 48.dp
    val altura = (48 * proporcao).coerceIn(24f, 96f).dp
    Canvas(
        modifier
            .size(largura, altura)
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.35f))
            .border(1.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(4.dp)),
    ) {
        if (encaixado.width <= 0f || encaixado.height <= 0f) return@Canvas
        val lw = encaixado.width * escala
        val lh = encaixado.height * escala
        val fw = min(1f, area.width / lw)
        val fh = min(1f, area.height / lh)
        val cx = 0.5f - desloc.x / lw
        val cy = 0.5f - desloc.y / lh
        drawRect(
            color = Color.White,
            topLeft = Offset((cx - fw / 2f) * size.width, (cy - fh / 2f) * size.height),
            size = Size(fw * size.width, fh * size.height),
            style = Stroke(width = 1.5.dp.toPx()),
        )
    }
}
