package com.rennan.foco.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BackHand
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CropPortrait
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Grid3x3
import androidx.compose.material.icons.outlined.HdrOn
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.foco.BuildConfig

private val CINZA = Color(0xFF8E8E93)
private val FUNDO = Color(0xFF1C1C1E)
private val CHIP = Color(0xFF2C2C2E)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaOpcoes(
    opcoes: Opcoes,
    resolucaoReal: String?,
    mudar: (Opcoes) -> Unit,
    enviarRelatorio: () -> Unit,
    procurarAtualizacao: () -> Unit,
    fechar: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = fechar, containerColor = FUNDO) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            Titulo("Disparo")
            LinhaChave(Icons.Outlined.BackHand, "Palma da mão", "Mostre a mão aberta: conta 3 s e dispara", opcoes.palma) {
                mudar(opcoes.copy(palma = it))
            }
            LinhaChave(Icons.Outlined.SentimentSatisfied, "Sorriso", "Dispara quando todos sorrirem", opcoes.sorriso) {
                mudar(opcoes.copy(sorriso = it))
            }
            LinhaChave(Icons.Outlined.Draw, "S Pen e controle", "Botão de volume, S Pen e controle Bluetooth", opcoes.teclas) {
                mudar(opcoes.copy(teclas = it))
            }
            LinhaEscolha(Icons.Outlined.Timer, "Timer", listOf("off" to 0, "3 s" to 3, "10 s" to 10), opcoes.timer) {
                mudar(opcoes.copy(timer = it))
            }

            Spacer(Modifier.height(16.dp))
            Titulo("Qualidade")
            LinhaInfo(
                Icons.Outlined.HighQuality,
                "Resolução: ${resolucaoReal ?: "12 MP"}",
                "Máximo que a Samsung libera para outros apps de câmera",
            )
            LinhaChave(Icons.Outlined.HdrOn, "HDR automático", "Praia, sol e dia com luz forte", opcoes.hdr) {
                mudar(opcoes.copy(hdr = it))
            }
            LinhaChave(Icons.Outlined.Grid3x3, "Grade", "Linhas de enquadramento", opcoes.grade) {
                mudar(opcoes.copy(grade = it))
            }

            Spacer(Modifier.height(16.dp))
            Titulo("Vídeo")
            LinhaChave(
                Icons.Outlined.Movie, "Cinema 180° ao travar",
                "Velocidade no dobro do fps (1/50 em 24, 1/60 em 30): movimento de cinema",
                opcoes.cinema180,
            ) { mudar(opcoes.copy(cinema180 = it)) }
            LinhaChave(
                Icons.Outlined.CropPortrait, "Guias do Reels e TikTok",
                "Mostra a área que os botões desses apps cobrem",
                opcoes.guiasRedes,
            ) { mudar(opcoes.copy(guiasRedes = it)) }

            Spacer(Modifier.height(16.dp))
            Titulo("Ajuda")
            Row(
                Modifier.fillMaxWidth().clickable { enviarRelatorio() }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.BugReport, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Enviar relatório", color = Color.White, fontSize = 15.sp)
                    Text("Manda o registro de erros pelo WhatsApp ou e-mail", color = CINZA, fontSize = 12.sp)
                }
            }
            Row(
                Modifier.fillMaxWidth().clickable { procurarAtualizacao() }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Procurar atualização", color = Color.White, fontSize = 15.sp)
                    Text("Baixa e instala a versão nova pelo próprio app", color = CINZA, fontSize = 12.sp)
                }
            }
            Text(
                "Foco ${BuildConfig.VERSION_NAME}",
                color = CINZA,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Titulo(texto: String) {
    Text(texto, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun LinhaChave(icone: ImageVector, nome: String, detalhe: String, ligado: Boolean, aoMudar: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { aoMudar(!ligado) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icone, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(nome, color = Color.White, fontSize = 15.sp)
            Text(detalhe, color = CINZA, fontSize = 12.sp)
        }
        Switch(
            checked = ligado,
            onCheckedChange = aoMudar,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF97C459),
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFF5F5E5A),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun LinhaEscolha(
    icone: ImageVector,
    nome: String,
    escolhas: List<Pair<String, Int>>,
    atual: Int,
    detalhe: String? = null,
    aoEscolher: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icone, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(nome, color = Color.White, fontSize = 15.sp)
            if (detalhe != null) Text(detalhe, color = CINZA, fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            escolhas.forEach { (rotulo, valor) ->
                val sel = valor == atual
                Text(
                    rotulo,
                    color = if (sel) Color(0xFF2C2C2A) else Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (sel) Color.White else CHIP)
                        .clickable { aoEscolher(valor) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun LinhaInfo(icone: ImageVector, nome: String, detalhe: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icone, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(nome, color = Color.White, fontSize = 15.sp)
            Text(detalhe, color = CINZA, fontSize = 12.sp)
        }
    }
}
