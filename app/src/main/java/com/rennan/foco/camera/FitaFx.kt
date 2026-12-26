package com.rennan.foco.camera

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.foco.editor.Estilo
import com.rennan.foco.editor.Reacender
import com.rennan.foco.ui.Tema

/**
 * Fita de efeitos acima da bandeja: cada estilo aparece como miniatura da sua última foto
 * com a cor do estilo, a régua de intensidade logo abaixo e a data laranja no Digicam.
 */
@Composable
fun FitaFx(
    miniatura: ImageBitmap?,
    estilo: Estilo,
    intensidade: Float,
    comData: Boolean,
    aoEstilo: (Estilo) -> Unit,
    aoIntensidade: (Float) -> Unit,
    aoData: (Boolean) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
            .padding(top = 18.dp, bottom = 6.dp),
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(Estilo.entries) { e ->
                val sel = e == estilo
                Column(
                    Modifier.width(58.dp).clickable { aoEstilo(e) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(54.dp)
                            .border(if (sel) 3.dp else 0.dp, if (sel) Color.White else Color.Transparent, CircleShape)
                            .padding(if (sel) 4.dp else 0.dp)
                            .clip(CircleShape)
                            .background(Tema.superficie2),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (miniatura != null) {
                            val m = Reacender.matrizPrevia(e)
                            Image(
                                miniatura,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                colorFilter = m?.let { ColorFilter.colorMatrix(ColorMatrix(it)) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(e.rotulo.take(2), color = Color.White, fontSize = Tema.rotulo)
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        e.rotulo.substringBefore(' '),
                        color = if (sel) Color.White else Tema.secundario,
                        fontSize = Tema.rotulo,
                        fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
        if (estilo != Estilo.NENHUM) {
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = intensidade,
                    onValueChange = aoIntensidade,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                    ),
                    modifier = Modifier.weight(1f),
                )
                Text("${(intensidade * 100).toInt()}", color = Color.White, fontSize = Tema.rotulo, modifier = Modifier.padding(start = 10.dp).width(26.dp))
                if (estilo == Estilo.DIGICAM) {
                    Text("Data", color = Color.White, fontSize = Tema.rotulo, modifier = Modifier.padding(start = 6.dp, end = 6.dp))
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
