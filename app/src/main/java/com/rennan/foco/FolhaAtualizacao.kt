package com.rennan.foco

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val CINZA = Color(0xFF8E8E93)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaAtualizacao(versao: VersaoNova, fechar: () -> Unit) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    var baixando by remember { mutableStateOf(false) }
    var progresso by remember { mutableFloatStateOf(0f) }
    var mensagem by remember { mutableStateOf<String?>(null) }

    fun atualizar() {
        if (baixando) return
        if (!Atualizador.podeInstalar(ctx)) {
            mensagem = "Permita que o Foco instale apps e toque em Atualizar de novo."
            Atualizador.pedirPermissao(ctx)
            return
        }
        baixando = true
        mensagem = null
        escopo.launch {
            val apk = Atualizador.baixar(ctx, versao) { progresso = it }
            baixando = false
            if (apk != null) {
                Atualizador.instalar(ctx, apk)
            } else {
                mensagem = "Não foi possível baixar ou o arquivo chegou incompleto. Tente de novo."
            }
        }
    }

    ModalBottomSheet(onDismissRequest = fechar, containerColor = Color(0xFF1C1C1E)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Foco ${versao.nome}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            val mb = if (versao.tamanho > 0) " · ${versao.tamanho / 1_048_576} MB" else ""
            Text("Você está na ${BuildConfig.VERSION_NAME}$mb", color = CINZA, fontSize = 13.sp)
            if (Atualizador.usaDadosMoveis(ctx)) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Você está nos dados móveis. Se puder, use o Wi-Fi.",
                    color = Color(0xFFEF9F27),
                    fontSize = 12.sp,
                )
            }

            if (versao.notas.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Text(versao.notas.take(800), color = Color(0xFFD3D1C7), fontSize = 13.sp, lineHeight = 20.sp)
            }

            Spacer(Modifier.height(20.dp))
            if (baixando) {
                LinearProgressIndicator(
                    progress = { progresso },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.2f),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text("Baixando… ${(progresso * 100).toInt()}%", color = CINZA, fontSize = 12.sp)
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .clickable { atualizar() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Atualizar", color = Color(0xFF2C2C2A), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Text(
                    "Agora não",
                    color = CINZA,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clickable(onClick = fechar)
                        .padding(12.dp),
                )
            }
            mensagem?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = Color(0xFFEF9F27), fontSize = 12.sp)
            }
        }
    }
}
