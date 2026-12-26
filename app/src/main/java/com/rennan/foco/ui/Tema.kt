package com.rennan.foco.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Tema único do Foco: as mesmas cores, tamanhos de texto e espaços em todas as telas.
 * Telas novas usam só daqui; as antigas vão migrando aos poucos.
 */
object Tema {
    val fundo = Color(0xFF000000)
    val superficie = Color(0xFF1C1C1E)
    val superficie2 = Color(0xFF2C2C2E)
    val texto = Color(0xFFFFFFFF)
    val secundario = Color(0xFF8E8E93)
    val destaque = Color(0xFF409CFF)
    val perigo = Color(0xFFFF8C8C)
    val pilula = Color(0x8C000000)

    val rotulo = 12.sp
    val corpo = 14.sp
    val titulo = 17.sp

    val margem = 20.dp
    val toqueMinimo = 48.dp
}
