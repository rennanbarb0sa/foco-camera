package com.rennan.foco.camera

import android.hardware.camera2.CaptureRequest
import androidx.camera.extensions.ExtensionMode

/**
 * Cada modo define compensação de exposição (EV), balanço de branco e,
 * quando o aparelho oferece, uma extensão do fabricante (Noite/Retrato da Samsung).
 */
enum class Modo(
    val nome: String,
    val ev: Float,
    val balanco: Int,
    val extensao: Int?,
    val dica: String,
) {
    NOITE("noite", 0f, CaptureRequest.CONTROL_AWB_MODE_AUTO, ExtensionMode.NIGHT,
        "Noite · segure firme durante a captura"),
    RETRATO("retrato", 0.3f, CaptureRequest.CONTROL_AWB_MODE_AUTO, ExtensionMode.BOKEH,
        "Retrato · fique a 1–2 m da pessoa"),
    DIA("dia", 0f, CaptureRequest.CONTROL_AWB_MODE_AUTO, null,
        "Dia · automático"),
    PRAIA("praia", -0.7f, CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT, null,
        "Praia · −0,7 para não estourar a areia"),
    SOL("sol", -0.3f, CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT, null,
        "Sol forte · −0,3 e cor de luz do dia"),
    PRO("pro", 0f, CaptureRequest.CONTROL_AWB_MODE_AUTO, null,
        "Pro · ISO e velocidade manuais"),
    VIDEO("vídeo", 0f, CaptureRequest.CONTROL_AWB_MODE_AUTO, null,
        "Vídeo · toque no botão vermelho para gravar"),
}

/** Estilos de luz disponíveis no vídeo (usam os mesmos ajustes dos modos de foto). */
val ESTILOS_VIDEO = listOf(Modo.DIA to "auto", Modo.PRAIA to "praia", Modo.SOL to "sol", Modo.NOITE to "noite")

/** Valores oferecidos no modo Pro. */
val ISOS = listOf(50, 64, 100, 200, 400, 800, 1600, 3200)
val VELOCIDADES_NS: List<Long> = listOf(
    1_000_000_000L / 4000, 1_000_000_000L / 2000, 1_000_000_000L / 1000,
    1_000_000_000L / 500, 1_000_000_000L / 250, 1_000_000_000L / 125,
    1_000_000_000L / 60, 1_000_000_000L / 30, 1_000_000_000L / 15,
    1_000_000_000L / 8, 1_000_000_000L / 4, 1_000_000_000L / 2, 1_000_000_000L,
)

fun rotuloVelocidade(ns: Long): String =
    if (ns >= 1_000_000_000L) "${ns / 1_000_000_000L} s"
    else "1/${Math.round(1_000_000_000.0 / ns)}"
